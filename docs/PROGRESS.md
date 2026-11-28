# FraudPulse implementation and verification

## Upstream baseline

- Cloned Surge77’s repository into the existing empty workspace and branched at `25676e8` on `portfolio-customization`. The 26 upstream commits, original remote, and MIT license were preserved.
- Inventoried the merchant REST ingestion path, external ledger consumer, Kafka incoming/flagged/dead-letter topics, Redis velocity and lookup sets, PostgreSQL audits and account limits, Spring Batch reports, STOMP alerts, original alerts dashboard, Flyway migrations, and the Prometheus/Grafana/Tempo configuration.
- Re-ran the unmodified snapshot with a temporary Temurin Java 21 JDK and Maven 3.9.14. All 79 baseline unit tests and the JaCoCo check passed. The local sandbox required a preloaded Byte Buddy agent for Mockito. No system tools were installed.

## Implemented

| Work | Result |
| --- | --- |
| Branding | FraudPulse dashboard, icon and favicon, Maven display name, Spring Boot application name, Swagger title, Grafana title, Compose project names, and developer documentation. |
| Risk decisions | Configurable review and block boundaries, distinct outcome metrics, historical decision migration, and readable dashboard risk explanations. |
| Analyst workflow | Token-protected case lookup and resolution, required analyst notes, idempotent identical updates, and conflict protection. |
| Investigation | Sorted and paginated transaction history with exact-ID, decision, and UTC date filtering. |
| Reliability | PostgreSQL transaction-scoped duplicate lock, Kafka-confirmed submissions, broker failure problem responses, source-specific DLTs, and preservation of malformed message bytes. |
| Monitoring | Responsive dashboard with a recent-100 sample, decision distribution, automated refresh, and new-block alerts. Existing Kafka/STOMP block outputs and nightly reporting remain available. |
| Portfolio | README, architecture and beginner-friendly stack guide, two actual running-app screenshots, two interview pitches, interview questions and answers, and resume bullets. |

## Verification performed locally

| Check | Observed result |
| --- | --- |
| Java 21 tests | 89 unit tests passed, along with the configured JaCoCo check. The Spring Boot executable JAR was built and run with Java 21. |
| Native backing services | PostgreSQL 15.17, Redis 7.2.11, and an isolated Kafka 3.7 KRaft broker ran locally. No production or personal transaction data was used. |
| Synthetic pipeline | The packaged app returned APPROVED at 0, REVIEW at 40, and BLOCKED at 100. Search returned the persisted reason codes. |
| Duplicates | Twenty concurrent submissions of one ID produced one audit row and one Redis increment. Matching HTTP and ledger Kafka events shared one recorded decision and velocity increment. |
| Kafka recovery | Malformed records on partition 2 of both source topics reached their corresponding DLTs on partition 0. The incoming binary payload and original partition metadata were preserved. The REST API returned HTTP 503 with same-ID retry guidance after the broker stopped. |
| Browser | Chrome showed a new block after submission. Exact search, decision/date filters, the case dialog, and a 390-pixel viewport were exercised. The two screenshots were captured from that app. |
| Case persistence | Verified admin rejection without a token, open and resolved states, same-resolution retry, and conflicting-resolution HTTP 409. |
| Data and existing features | Verified V3 translation of synthetic legacy labels, triggered and fetched a batch report with blocked counts, and received a STOMP block alert. |
| Compose configuration | Both manifests passed the standalone Docker Compose v5.8.1 `config -q` check. |
| Docker Testcontainers | `mvn verify` reached all four integration test classes. Setup reported that no Docker engine was available. Container startup and the optional monitoring stack remain unverified. |

## Scope and open items

- The app is a local synthetic-data demo. The shared admin token and local STOMP broker are described in the architecture guide.
- Post-commit Kafka/STOMP output can be repeated on replay. Redis and PostgreSQL have separate write boundaries.
- No load test or performance benchmark was run. No GitHub push or deployment was performed.
