# FraudPulse architecture

## Source layout

| Package | Responsibility |
| --- | --- |
| `api` | REST controllers, validation responses, and the admin token interceptor. |
| `application` | Orchestrates broker submission, scoring, and reports. |
| `domain` | Transaction and decision records, scoring rules, and interfaces for storage and delivery. |
| `infrastructure` | Kafka, Redis, JPA, WebSocket, and synthetic reference data adapters. |
| `batch` | Schedules nightly reporting and aggregates persisted audit rows in a Spring Batch tasklet. |
| `config` and `observability` | Spring bean wiring, Kafka and WebSocket settings, and metrics. |

## Data and event model

- `audit_log` stores the scoring result, decision timestamp, and reason codes as JSONB. The transaction ID is unique.
- `account_limits` supplies configurable per-transaction amount comparisons for known synthetic accounts. The existing rule compares the transaction amount with the configured limit.
- `case_resolutions` links a one-time analyst resolution to the automated review decision.
- `fraud_reports` stores nightly counts and summary statistics. The report day follows the database session timezone.
- `transactions.incoming` has three partitions. `transactions.flagged` and the two dead-letter topics have one partition each in the local stack. An external ledger can publish to `ledger.transfers.posted`.
- Redis stores the two reference-data sets and a fixed-window velocity counter per account. The monitoring gauge scans matching keys, which can grow expensive at scale.

## Request flow

FraudPulse extends the original Fraud Detection Engine by Surge77. The current public dispositions are `APPROVED`, `REVIEW`, and `BLOCKED`. Migration V3 translates historical `PASS` and `BLOCK` audit rows. Downstream clients that parse decision values from the API or flagged topic must understand the new labels. Kafka topic names, consumer group, Java packages, and Maven artifact ID are retained.

```mermaid
flowchart LR
    Client -->|POST transaction| API[Spring MVC]
    API -->|Broker confirms receipt| Kafka[Kafka incoming topic]
    Kafka --> Consumer[Kafka listener]
    Ledger[Ledger transfer topic] --> Consumer
    Consumer --> Evaluation[Rules, velocity and score]
    Evaluation --> Redis[(Redis counters and lookup sets)]
    Evaluation --> Audit[(PostgreSQL audit and case records)]
    Consumer -->|Blocked| Flagged[Kafka flagged topic]
    Consumer -->|Blocked| STOMP[WebSocket alert]
    Consumer -->|Exhausted recovery| DLT[Source-topic dead letter queue]
    Dashboard -->|Search every 3 seconds on page one| API
    Analyst -->|Token and resolution| API
    API --> Audit
```

### Technology in plain language

| Component | Responsibility |
| --- | --- |
| Java 21 | Records define the transaction and decision shapes. Classes implement scoring, validation, and the application flow. |
| Spring Boot | Starts the web server and wires controllers, configuration, Kafka listeners, and data adapters together. |
| Kafka | Holds accepted events until a consumer can evaluate them. The transaction ID is the partition key for the incoming flow. |
| Redis | Holds fast merchant/location lookups and an account counter that expires. A Lua script increments the counter and sets expiry atomically on the first write. |
| PostgreSQL | Stores the audit trail, account limits, analyst resolutions, and reports. Flyway updates the schema in numbered migrations. |
| Spring Batch | Generates daily aggregates from persisted audit decisions. |
| Micrometer, Prometheus, Grafana and Tempo | Track pipeline activity and expose metrics and traces for operational debugging. |

### Search and analyst cases

`GET /api/v1/transactions` accepts `transactionId`, `accountId`, `merchantId`, `decision`, `from` (inclusive ISO instant), `before` (exclusive ISO instant), `page` (zero-based), and `size` (1–100). Filters combine with AND. Results are ordered by decision time and then database row ID, newest first. Older pages pause automatic refresh to reduce navigation changes while investigating.

Each `REVIEW` decision appears as an open case until a row exists in `case_resolutions`. `GET /api/v1/admin/cases/{transactionId}` returns case status and `POST /api/v1/admin/cases/{transactionId}/resolution` records `{"disposition":"APPROVED","note":"Reviewed synthetic transaction."}`. Send `X-Admin-Token` for both calls. A single conditional insert and primary key prevent conflicting analysts from overwriting one another. Repeating the same resolution is idempotent. Changing a recorded resolution returns HTTP 409. The automated decision stays available for audit.

### Failure and consistency boundaries

- The producer waits up to five seconds for confirmation after starting a send. Kafka metadata lookup can also block for up to five seconds. If the submission is unconfirmed, the API reports HTTP 503 and the client can retry with the same transaction ID.
- A transaction-scoped PostgreSQL advisory lock serializes evaluators for the same ID, including events from both listeners. The unique audit key backs up that lock. A successful retry returns the existing result and skips the velocity increment. The Redis write and PostgreSQL transaction have separate commit boundaries, so a failure between them can increment velocity again on retry.
- Kafka output and STOMP delivery occur after the database commit. A replay can publish a duplicate block notification. Consumers can deduplicate by transaction ID. An outbox plus idempotent consumers would address this as a future improvement.
- The Kafka recovery handler uses bounded retries, then routes to `transactions.incoming.DLT` or `ledger.transfers.posted.DLT`. It lets the broker select the destination partition, preserves undecodable incoming bytes, and treats a failed dead-letter publish as a recovery failure.
- Search shows completed evaluations only. HTTP 404 on a single decision can mean the transaction is pending or absent. A case resolution records an analyst disposition and does not emit a payment action.
- The demo uses a shared admin token for case operations. The in-memory STOMP broker reaches clients connected to the same JVM. Per-analyst identity, role-based access, and a case assignment workflow are future work. The public demo feed should contain synthetic records.

### Local configuration

`DB_URL`, `DB_USER`, `DB_PASSWORD`, `REDIS_HOST`, `REDIS_PORT`, `KAFKA_BOOTSTRAP`, and `ADMIN_TOKEN` override the baseline connection settings. `FRAUDPULSE_BIND_ADDRESS` controls the HTTP listen address and defaults to `127.0.0.1`. The Compose host port mappings also use IPv4 loopback. Keep the demo configuration local. If Prometheus runs in a container and cannot reach the host loopback address, configure an address reachable from the Docker VM and restrict access to it. The local profile changes log levels. The Compose project names are `fraudpulse` and `fraudpulse-monitoring`. Existing volumes created with another Compose project name can be reused by passing the previous project name via `docker compose -p <project>`.
