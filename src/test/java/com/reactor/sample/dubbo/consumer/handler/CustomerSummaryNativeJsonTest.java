package com.reactor.sample.dubbo.consumer.handler;

import com.reactor.rust.dubbo.sample.dto.CustomerSummary;
import com.reactor.rust.json.DslJsonService;
import com.reactor.rust.json.JsonBufferWriter;
import com.reactor.rust.json.ManagedJsonBodyProducer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class CustomerSummaryNativeJsonTest {
    @Test
    void defaultSevenFieldDtoKeepsGeneratedJavaSerializerWithoutNativeStartup() {
        CustomerSummary value = new CustomerSummary(42, "C-42", "\u0130pek", null, "", "active", "now");
        assertEquals(value, DslJsonService.parse(JsonResponseSupport.customerSummary(value).getBody(), CustomerSummary.class));
    }

    @Test
    @EnabledIfSystemProperty(named = "rust.json.plan.nativeTests", matches = "true")
    void selectedSevenFieldDtoMatchesGeneratedSerializerAndDirectWriterAfterRetry() {
        JsonResponseSupport.initializeNativeCustomerSummary();
        for (long id : new long[]{Long.MIN_VALUE, 0, Long.MAX_VALUE}) {
            CustomerSummary value = new CustomerSummary(id, "C-1", "\u0130pek \u015eahin\ud83d\ude80\n\"\\",
                    null, "", "active", "2026-11-01T12:00:00Z");
            byte[] dto = DslJsonService.serialize(value);
            ByteBuffer direct = ByteBuffer.allocate(1024);
            int directSize = JsonBufferWriter.wrap(direct, 0).beginObject().fieldLong("id", value.id())
                    .comma().fieldString("customerNo", value.customerNo())
                    .comma().fieldString("fullName", value.fullName())
                    .comma().fieldString("segment", value.segment())
                    .comma().fieldString("email", value.email())
                    .comma().fieldString("status", value.status())
                    .comma().fieldString("updatedAt", value.updatedAt()).endObject().result();
            byte[] golden = new byte[directSize];
            direct.get(0, golden);
            try (ManagedJsonBodyProducer owned = JsonResponseSupport.nativeCustomerSummary(value)) {
                int needed = owned.write(ByteBuffer.allocateDirect(1), 0);
                assertEquals(-directSize, needed);
                ByteBuffer output = ByteBuffer.allocateDirect(-needed);
                assertEquals(directSize, owned.write(output, 0));
                byte[] nativeBytes = new byte[directSize];
                output.get(0, nativeBytes);
                assertArrayEquals(golden, nativeBytes);
                // Generated DSL-JSON may choose different property ordering, so compare parsed values.
                assertEquals(DslJsonService.parse(dto, CustomerSummary.class),
                        DslJsonService.parse(nativeBytes, CustomerSummary.class));
                assertEquals(value, DslJsonService.parse(nativeBytes, CustomerSummary.class));
                assertTrue(new String(nativeBytes, StandardCharsets.UTF_8).contains("\u0130pek"));
            }
        }
    }

}
