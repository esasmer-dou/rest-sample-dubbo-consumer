package com.reactor.sample.dubbo.consumer.handler;

import com.reactor.rust.dubbo.sample.dto.CatalogItem;
import com.reactor.rust.dubbo.sample.dto.CustomerSummary;
import com.reactor.rust.http.RawResponse;
import com.reactor.rust.json.DslJsonService;
import com.reactor.rust.json.ManagedJsonBodyProducer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CustomerSummaryRouteTest {
    private static final String OPT_IN = "sample.consumer.customer-summary-native-json";

    @Test
    void disabledRouteKeepsJavaWriterAndCapturesSelectionBeforeAsyncReply() {
        withOptIn("false", () -> {
            var handler = new CustomerHandler(null, null, null);
            var reply = new CompletableFuture<CustomerSummary>();
            var response = handler.customerByIdResponse(42, reply);
            assertFalse(response.isDone());
            System.setProperty(OPT_IN, "true");
            CustomerSummary customer = customer("x".repeat(9000));
            reply.complete(customer);
            var entity = response.join();
            assertEquals(200, entity.getStatus().getCode());
            RawResponse body = assertInstanceOf(RawResponse.class, entity.getBody());
            assertEquals(customer, DslJsonService.parse(body.getBody(), CustomerSummary.class));
            assertErrorContracts(handler);
        });
    }

    @Test
    void unknownOptInValueFailsStartupRatherThanSilentlyDisabling() {
        withOptIn("native", () -> {
            var error = assertThrows(IllegalArgumentException.class,
                    () -> new CustomerHandler(null, null, null));
            assertTrue(error.getMessage().contains(OPT_IN));
        });
    }

    @Test
    @EnabledIfSystemProperty(named = "rust.json.plan.nativeTests", matches = "true")
    void enabledRouteSelectsNativeOnceAndCapacityRetryDoesNotReplayBusinessWork() {
        withOptIn("true", () -> {
            var handler = new CustomerHandler(null, null, null);
            var reply = new CompletableFuture<CustomerSummary>();
            var calls = new AtomicInteger();
            var response = handler.customerByIdResponse(42, reply.thenApply(value -> {
                calls.incrementAndGet();
                return value;
            }));
            assertFalse(response.isDone());
            System.setProperty(OPT_IN, "false");
            CustomerSummary customer = customer("\u0130pek \ud83d\ude80\n\"\\");
            reply.complete(customer);
            var entity = response.join();
            assertEquals(200, entity.getStatus().getCode());
            try (ManagedJsonBodyProducer body = assertInstanceOf(ManagedJsonBodyProducer.class, entity.getBody())) {
                int required = body.write(ByteBuffer.allocateDirect(1), 0);
                assertTrue(required < 0);
                var output = ByteBuffer.allocateDirect(-required);
                assertEquals(-required, body.write(output, 0));
                byte[] bytes = new byte[-required];
                output.get(0, bytes);
                assertEquals(customer, DslJsonService.parse(bytes, CustomerSummary.class));
            }
            assertEquals(1, calls.get());
            assertErrorContracts(handler);

            // Opt-in selects only CustomerSummary; nested/floating-point catalog JSON stays Java-owned.
            var catalog = JsonResponseSupport.catalogItems(List.of(
                    new CatalogItem("sku-1", "Service", "service", 12.5, "TRY", true)));
            String json = new String(catalog.getBody(), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"items\""));
            assertTrue(json.contains("12.5"));
        });
    }

    @Test
    @EnabledIfSystemProperty(named = "rust.json.plan.nativeTests", matches = "true")
    void enabledRouteRejectsOversizeAndMalformedUnicodeWithoutJavaFallbackOrReplay() {
        withOptIn("true", () -> {
            var handler = new CustomerHandler(null, null, null);
            assertPackingFailure(handler, customer("x".repeat(9000)), "16 KiB");
            assertPackingFailure(handler, customer("\ud800"), "Unpaired surrogate");
            var valid = handler.customerByIdResponse(42,
                    CompletableFuture.completedFuture(customer("valid"))).join();
            assertInstanceOf(ManagedJsonBodyProducer.class, valid.getBody()).close();
        });
    }

    private static void assertPackingFailure(CustomerHandler handler, CustomerSummary customer, String message) {
        var calls = new AtomicInteger();
        var reply = CompletableFuture.completedFuture(customer).thenApply(value -> {
            calls.incrementAndGet();
            return value;
        });
        var result = handler.customerByIdResponse(42, reply);
        var error = assertThrows(CompletionException.class, result::join);
        var cause = assertInstanceOf(IllegalArgumentException.class, error.getCause());
        assertTrue(cause.getMessage().contains(message), cause.getMessage());
        assertEquals(1, calls.get());
    }

    private static void assertErrorContracts(CustomerHandler handler) {
        var missing = handler.customerByIdResponse(42, CompletableFuture.completedFuture(null)).join();
        assertEquals(404, missing.getStatus().getCode());
        String missingJson = new String(assertInstanceOf(RawResponse.class, missing.getBody()).getBody(),
                StandardCharsets.UTF_8);
        assertTrue(missingJson.contains("customer_not_found"));
        var unavailable = handler.customerByIdResponse(42,
                CompletableFuture.failedFuture(new IllegalStateException("provider unavailable"))).join();
        assertEquals(503, unavailable.getStatus().getCode());
        String unavailableJson = new String(assertInstanceOf(RawResponse.class, unavailable.getBody()).getBody(),
                StandardCharsets.UTF_8);
        assertTrue(unavailableJson.contains("dubbo_customer_get_unavailable"));
    }

    private static CustomerSummary customer(String name) {
        return new CustomerSummary(42, "C-42", name, null, "", "active", "now");
    }

    private static void withOptIn(String value, Runnable action) {
        String previous = System.getProperty(OPT_IN);
        try {
            System.setProperty(OPT_IN, value);
            action.run();
        } finally {
            if (previous == null) System.clearProperty(OPT_IN); else System.setProperty(OPT_IN, previous);
        }
    }
}
