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

## Initial verification before Docker installation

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

## Follow-up engineering verification

- Java 21 unit suite passed **92 tests** and the JaCoCo gate. New tests check HTTP 400 on a missing report date, 405 with the Allow header for an unsupported method, and 415 for unsupported content.
- Fixed the blacklisted-merchant integration assertion to expect REVIEW at score 40. The report test now derives the report day from PostgreSQL. Added a concurrent evaluation check that verifies one Redis increment.
- Ran the four integration classes with a temporary native-service fixture. All five tests passed against isolated PostgreSQL, Redis, and embedded Kafka. This run covered the test assertions and application behavior with the alternate fixture.
- The packaged app listened on `127.0.0.1`, returned healthy, and passed the synthetic API smoke test. Chrome verified the transaction feed, new-block banner, exact and date/decision filters, review dialog, and narrow viewport.
- Both Compose manifests passed `config -q`. The public image manifests listed Linux ARM64 for every service image. The Compose PostgreSQL host port can be overridden to avoid the existing local listener on 5432.
- Frontend title and logo, Spring application and log display name, OpenAPI title, and README use FraudPulse. Kafka group, metrics and routing identifiers remain stable for compatibility.
- The demo HTTP server and published container ports default to loopback. The Kafka consumer uses the configured transaction type regardless of incoming type headers. A targeted scan of tracked files and Git patch history found no common private-key or GitHub/AWS token signatures. Bundled demo credentials are documented. A full dependency vulnerability scan was outside this verification.
- Installed Docker Desktop 4.100.1 with approval and verified Docker Engine 29.9.3 on Linux ARM64. The inherited Testcontainers 1.19.8 client received HTTP 400 from the engine with its default API. Updated to Testcontainers 1.21.4 and ran a clean `mvn verify` without forcing an API version. All **92 unit tests**, the JaCoCo gate, and **five Testcontainers tests across four classes** passed.
- All six data Compose services started. Kafka responded to topic administration, PostgreSQL reported ready, Redis responded to ping, and Kafka UI and RedisInsight returned HTTP 200. The app used Compose PostgreSQL on port 25432 and left the pre-existing listener on port 5432 alone.
- Repeated the API and browser smoke tests against the Compose data stack. Synthetic submissions reached APPROVED, REVIEW and BLOCKED. PostgreSQL contained all three decisions, Redis held the account velocity counter, and Chrome showed a new block alert. Search, case resolution, and the branded OpenAPI document also passed against this stack.
- Prometheus, Tempo and Grafana started from the final monitoring manifest. Tempo 3.0.0 rejected the legacy ingester and compactor keys, so the Compose image is pinned and the config uses the supported worker settings. Prometheus reported the FraudPulse target up, Grafana provisioned the FraudPulse dashboard, and Tempo returned a trace for a synthetic transaction.
