# rest-sample-dubbo-consumer

[English](README.md) | [Türkçe](README.tr.md)

[![Java 21](https://img.shields.io/badge/Java-21-orange.svg)](#gereksinimler)
[![Platform 4.10.1](https://img.shields.io/badge/rust--java--rest-4.10.1-blue.svg)](https://github.com/esasmer-dou/rust-java-rest)
[![Sürüm 0.9.1](https://img.shields.io/badge/release-0.9.1-green.svg)](CHANGELOG.md)

Rust JNI veri düzlemi üzerinden bir Dubbo 2 provider'ı tüketen referans **Rust-Java REST** HTTP uygulaması (`rust-java-rest:4.10.1` + `java-rust-dubbo:0.10.0`).

```text
HTTP İstemci ─► Rust Hyper Edge ─► JNI ─► CatalogHandler / CustomerHandler ─► Rust Dubbo JNI ─► Dubbo Provider (:20880)
```

---

## Gereksinimler

- **Java 21** (OpenJ9/Semeru veya HotSpot) · **Maven 3.9+**
- `127.0.0.1:20880` üzerinde çalışan bir provider ([rest-sample-dubbo-provider](https://github.com/esasmer-dou/rest-sample-dubbo-provider))
- Yayınlı paketler için `~/.m2/settings.xml` içinde GitHub Packages okuma yetkisi

---

## Hızlı Başlangıç

### 1. Derleyin ve Çalıştırın (Statik Provider — Varsayılan)

Statik adresleme en hızlı ve en düşük bellekli yoldur (yerel geliştirme ve Kubernetes Service DNS için idealdir):

```bash
mvn clean package
mvn exec:java
```

Farklı bir provider adresiyle başlatmak için:

```bash
java -Dreactor.dubbo.providers=127.0.0.1:20880 -jar target/rest-sample-dubbo-consumer-0.9.1.jar
```

### 2. `curl` ile Doğrulayın

```bash
# Sağlık ve hazırlık
curl -s http://127.0.0.1:8080/app/health
curl -s http://127.0.0.1:8080/app/ready

# Katalog uç noktaları
curl -s http://127.0.0.1:8080/api/v1/catalog/nested
curl -s http://127.0.0.1:8080/api/v1/catalog/items

# Müşteri CRUD uç noktaları (provider tarafında PostgreSQL)
curl -s http://127.0.0.1:8080/api/v1/customers/db
curl -s http://127.0.0.1:8080/api/v1/customers/db/1
curl -s "http://127.0.0.1:8080/api/v1/customers/db/by-segment?segment=ENTERPRISE"

# Yeni müşteri oluşturma
curl -s -X POST http://127.0.0.1:8080/api/v1/customers/typed \
  -H "Content-Type: application/json" \
  -d '{"customerNo":"CUST-9001","fullName":"Ada Lovelace","email":"ada@example.com","segment":"ENTERPRISE"}'
```

> Tüm 4 servislik yığını (PostgreSQL + Redis + Provider + Consumer + Cache Writer/Reader) tek komutla ayağa kaldırmak için [rest-sample-cache-reader](https://github.com/esasmer-dou/rest-sample-cache-reader/blob/master/README.tr.md) içindeki Docker Compose yığınını kullanın.

---

## Uç Noktalar

| Grup | Metot ve Yol | Açıklama |
|---|---|---|
| **Sağlık** | `GET /app/health`, `/app/ready` | Canlılık ve Dubbo bağımlılık hazırlığı |
| **Tanılama** | `GET /app/native-metrics`, `/app/native-diagnostics` | Rust HTTP ve Dubbo native metrikleri |
| **Katalog** | `GET /api/v1/catalog/{nested,title,count,info,items,attributes}` | Salt okunur katalog RPC çağrıları |
| **Müşteri Okuma** | `GET /api/v1/customers/db`, `/db/{id}`, `/db/stats`, `/db/by-segment` | PostgreSQL destekli Dubbo sorguları |
| **Müşteri Yazma** | `POST /api/v1/customers[/typed]`, `PATCH /{id}/{segment,status}`, `DELETE /{id}` | Anahtar bazlı eşzamanlılık kontrollü yazmalar |

---

## İsteğe Bağlı Maven Profilleri

| Profil | Amaç |
|---|---|
| *(varsayılan)* | Statik provider keşifli tam consumer (ZooKeeper bağımlılığı yok) |
| `-Pnative-static-consumer` | Minimal katalog-only statik consumer |
| `-Pdirect-json-consumer` | `java-rust-dubbo-spring-boot` (`0.9.2`) ile sıfır-DTO Direct JSON aktarımı |
| `-Pzookeeper-discovery` | ZooKeeper keşfini ekler (`sample.dubbo.discovery=zookeeper`) |

---

## Tuning Rehberi

Temel yerel ayarlar [rust-spring.properties](src/main/resources/rust-spring.properties) içindedir. Üretim veya özel ayarlar için `-Dreactor.config.file=...` veya ortam değişkenleri kullanın:

```properties
# Örnek: üretim mikro-pod profili (src/main/resources/config/production.properties)
reactor.runtime.profile=micro-dubbo
reactor.dubbo.providers=dubbo-provider.default.svc.cluster.local:20880
reactor.dubbo.max-inflight=64
reactor.dubbo.native-connections-per-endpoint=2
reactor.dubbo.native-async-workers=2
reactor.dubbo.native-async-transport=blocking   # >200 eşzamanlı RPC için tokio-demux kullanın

# Rota bazlı kabul bütçeleri provider ve DB havuzunu korur
reactor.rust.route-budget.rpc-catalog-read.route-admission.max-concurrent=16
reactor.rust.route-budget.rpc-customer-raw-read.route-admission.max-concurrent=8
reactor.rust.route-budget.rpc-customer-typed-create.route-admission.max-concurrent=4

# Aynı müşteri ID'si üzerindeki eşzamanlı yazmaları sıralar
sample.command.customer-key-admission.enabled=true
sample.command.customer-key-admission.max-concurrent-per-key=1
```

Hazır katman dosyaları:
- [production.properties](src/main/resources/config/production.properties) — üretim bütçeleri ve zaman aşımları
- [query-only.properties](src/main/resources/config/query-only.properties) — yalnızca okuma modu
- [advanced-tuning.properties](src/main/resources/config/advanced-tuning.properties) — ileri taşıma ve tampon ayarları

---

## İlgili Rehberler

- [Direct JSON Consumer Rehberi](docs/DIRECT_JSON.tr.md) · [Fonksiyonel Operasyonlar](docs/functional-operations.tr.md) · [Kullanıcı Rehberi](docs/USER_GUIDE.tr.md) · [Değişiklik Günlüğü](CHANGELOG.md)
