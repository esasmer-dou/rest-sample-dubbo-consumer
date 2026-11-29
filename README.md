# rest-sample-dubbo-consumer

[English](README.md) | [Türkçe](README.tr.md)

[![Java 21](https://img.shields.io/badge/Java-21-orange.svg)](#requirements)
[![Platform 4.10.1](https://img.shields.io/badge/rust--java--rest-4.10.1-blue.svg)](https://github.com/esasmer-dou/rust-java-rest)
[![Release 0.9.1](https://img.shields.io/badge/release-0.9.1-green.svg)](CHANGELOG.md)

Reference **Rust-Java REST** HTTP gateway that consumes a Dubbo 2 provider over the Rust JNI data plane (`rust-java-rest:4.10.1` + `java-rust-dubbo:0.10.0`).

```text
HTTP Client ─► Rust Hyper Edge ─► JNI ─► CatalogHandler / CustomerHandler ─► Rust Dubbo JNI ─► Dubbo Provider (:20880)
```

---

## Requirements

- **Java 21** (OpenJ9/Semeru or HotSpot) · **Maven 3.9+**
- A running provider ([rest-sample-dubbo-provider](https://github.com/esasmer-dou/rest-sample-dubbo-provider)) on `127.0.0.1:20880`
- GitHub Packages read credentials in `~/.m2/settings.xml` (if pulling published artifacts)

---

## Quick Start

### 1. Build & Run (Static Provider — Default)

Static addressing is the fastest, lowest-memory path (ideal for local dev and Kubernetes Service DNS):

```bash
mvn clean package
mvn exec:java
```

Or run with an explicit provider address:

```bash
java -Dreactor.dubbo.providers=127.0.0.1:20880 -jar target/rest-sample-dubbo-consumer-0.9.1.jar
```

### 2. Verify with `curl`

```bash
# Health & readiness
curl -s http://127.0.0.1:8080/app/health
curl -s http://127.0.0.1:8080/app/ready

# Catalog endpoints (static/nested Dubbo RPC)
curl -s http://127.0.0.1:8080/api/v1/catalog/nested
curl -s http://127.0.0.1:8080/api/v1/catalog/items

# Customer CRUD endpoints (backed by PostgreSQL on provider)
curl -s http://127.0.0.1:8080/api/v1/customers/db
curl -s http://127.0.0.1:8080/api/v1/customers/db/1
curl -s "http://127.0.0.1:8080/api/v1/customers/db/by-segment?segment=ENTERPRISE"

# Create customer
curl -s -X POST http://127.0.0.1:8080/api/v1/customers/typed \
  -H "Content-Type: application/json" \
  -d '{"customerNo":"CUST-9001","fullName":"Ada Lovelace","email":"ada@example.com","segment":"ENTERPRISE"}'
```

> Want the entire 4-service stack (PostgreSQL + Redis + Provider + Consumer + Cache Writer/Reader) in one command? Use the shared Docker Compose stack in [rest-sample-cache-reader](https://github.com/esasmer-dou/rest-sample-cache-reader).

---

## Endpoints

| Group | Method & Path | Description |
|---|---|---|
| **Health** | `GET /app/health`, `/app/ready` | Liveness and Dubbo dependency readiness |
| **Diagnostics** | `GET /app/native-metrics`, `/app/native-diagnostics` | Rust HTTP & Dubbo native metrics |
| **Catalog** | `GET /api/v1/catalog/{nested,title,count,info,items,attributes}` | Read-only catalog RPC endpoints |
| **Customers** | `GET /api/v1/customers/db`, `/db/{id}`, `/db/stats`, `/db/by-segment` | PostgreSQL-backed Dubbo queries |
| **Mutations** | `POST /api/v1/customers[/typed]`, `PATCH /{id}/{segment,status}`, `DELETE /{id}` | Per-key admitted customer writes |

---

## Optional Maven Profiles

| Profile | Purpose |
|---|---|
| *(default)* | Full consumer with static provider discovery (zero ZooKeeper dependencies) |
| `-Pnative-static-consumer` | Minimal catalog-only consumer with static native route |
| `-Pdirect-json-consumer` | Zero-DTO direct JSON forwarding using `java-rust-dubbo-spring-boot` (`0.9.2`) |
| `-Pzookeeper-discovery` | Adds ZooKeeper discovery (`sample.dubbo.discovery=zookeeper`) |

---

## Tuning Guide

Configuration starts minimal in [rust-spring.properties](src/main/resources/rust-spring.properties) (`reactor.runtime.profile=micro-rest` / `micro-dubbo`). Override with `-Dreactor.config.file=...` or environment variables:

```properties
# Example: production micro-pod override (src/main/resources/config/production.properties)
reactor.runtime.profile=micro-dubbo
reactor.dubbo.providers=dubbo-provider.default.svc.cluster.local:20880
reactor.dubbo.max-inflight=64
reactor.dubbo.native-connections-per-endpoint=2
reactor.dubbo.native-async-workers=2
reactor.dubbo.native-async-transport=blocking   # switch to tokio-demux for >200 concurrent RPCs

# Per-route admission budgets protect downstream provider & DB pools
reactor.rust.route-budget.rpc-catalog-read.route-admission.max-concurrent=16
reactor.rust.route-budget.rpc-customer-raw-read.route-admission.max-concurrent=8
reactor.rust.route-budget.rpc-customer-typed-create.route-admission.max-concurrent=4

# Serialize concurrent mutations on the same customer ID
sample.command.customer-key-admission.enabled=true
sample.command.customer-key-admission.max-concurrent-per-key=1
```

Ready-made overlays:
- [production.properties](src/main/resources/config/production.properties) — production budgets and timeouts
- [query-only.properties](src/main/resources/config/query-only.properties) — read-only surface
- [advanced-tuning.properties](src/main/resources/config/advanced-tuning.properties) — fine-grained transport & buffer settings

---

## Further Reading

- [Direct JSON Consumer Guide](docs/DIRECT_JSON.md) · [Functional Operations](docs/functional-operations.md) · [Changelog](CHANGELOG.md)
