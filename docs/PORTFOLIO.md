# FraudPulse interview guide

## 60-second pitch

FraudPulse is a Java 21 and Spring Boot portfolio project built on Surge77’s MIT-licensed fraud engine. The service accepts synthetic transactions over HTTP and returns 202 once Kafka confirms it has the event. A consumer checks fraud rules, records account activity in Redis, and stores an explainable risk decision in PostgreSQL. I extended the original two-outcome model to approve, review, or block, then built a dashboard that searches recorded decisions and surfaces new blocks. An analyst can record a resolution and note while keeping the original decision. I also tightened failure handling by waiting for broker confirmation, routing failed records to the correct dead-letter topic, and locking duplicate evaluations by transaction ID. I verified the pipeline with real local Kafka, Redis, and PostgreSQL processes and tested the dashboard in Chrome.

## 90-second pitch

FraudPulse is a synthetic transaction monitoring platform built with Java 21, Spring Boot, Kafka, Redis, and PostgreSQL. I started with Surge77’s MIT-licensed engine, which already had scoring, velocity checks, nightly reports, and WebSocket alerts. My work added a three-way decision model, a durable analyst workflow, and a dashboard for searching and investigating decisions.

Kafka lets the REST API acknowledge submission before the scoring work finishes. Redis stores a short-lived activity counter and fraud reference sets. PostgreSQL stores the audit record and case resolution. I use a transaction-scoped PostgreSQL lock to handle simultaneous deliveries of the same ID before the application touches the Redis counter. The unique constraint provides a second safeguard. If a listener gives up after retries, Kafka publishes the failed record to a dead-letter topic with its source metadata.

I verified the packaged Java 21 build, used synthetic payments to produce all three outcomes, and watched a new block appear in Chrome. A trade-off I can explain is the commit boundary across PostgreSQL, Redis, and Kafka. Each component can succeed independently, so the system deduplicates recorded decisions while accepting that replayed notifications can occur. For production delivery I would evaluate a transactional outbox and idempotent downstream consumers.

## Interview questions

### Why did you put Kafka between the REST API and scoring?

Kafka keeps a durable buffer between client traffic and the evaluation work. The API validates the payload and returns 202 after the broker confirms receipt. The consumer can handle events at its own pace, and callers can poll for a decision. The trade-off is eventual consistency. A new transaction can be accepted before the decision is queryable. Kafka partitions preserve order within a partition, so the transaction ID keeps redelivery of that ID on the same incoming partition. Separate transactions for an account can reach different partitions, so velocity reflects processing order.

### What happens when a payment gets a high-risk score?

The pipeline checks whether the merchant is on a demo blocklist, the amount exceeds the account’s configured cap, the location matches a configured demo risk list, and the account crosses the velocity threshold. The score is the sum of matching weights, capped at 100. Defaults start review at 40 and block at 75. PostgreSQL records the score and reason codes. The dashboard turns those codes into readable explanations. A block also produces a Kafka decision and a STOMP notification.

### Why both Redis and PostgreSQL?

Redis fits short-lived account counters and set membership lookups. A Lua script makes the first increment and expiration atomic, so the counter can expire without a cleanup job. PostgreSQL fits records that must survive restarts and need transactional constraints or searchable history. The Redis window is fixed from the first event. An exact sliding window would require a different data structure and more per-account state.

### How do you deal with retries and duplicate transactions?

The client reuses its transaction ID. The evaluator takes a PostgreSQL transaction-scoped advisory lock keyed by that ID, checks for an existing decision, and evaluates only if the row is missing. The audit table also has a unique constraint. A replay after commit can return the stored decision without incrementing Redis again. A failure after a Redis increment and before the database commit can cause a later retry to increment again. Post-commit delivery can also emit duplicate notifications, so downstream consumers should use the transaction ID as a deduplication key.

### How does Kafka recovery work?

The listener acknowledges progress after evaluation and its required delivery steps. The error handler retries eligible failures with a bounded backoff. It routes exhausted or non-retryable records to a dead-letter topic named after the source. The broker can choose a destination partition independently of the source partition count. For undecodable payloads, the serializer preserves the original bytes. A failed DLT publish remains a recovery failure so the handler does not count the record as recovered.

### How do two analysts avoid overwriting each other?

The automated decision remains in the audit table. The resolution is an insert into a separate table with the transaction ID as its primary key. PostgreSQL arbitrates concurrent writes. An identical retry returns the existing resolution, while a conflicting disposition or note returns 409. The demo uses a shared admin token. Production would require user identity, per-role permissions, and an audit trail that identifies the analyst.

### How did you verify the system?

I ran the upstream and customized Java 21 unit suites, built the Spring Boot JAR, and exercised the packaged application with PostgreSQL, Redis, and a local Kafka broker. The smoke test produced all three outcomes and verified search, duplicate persistence, and case resolution. Headless Chrome verified the dashboard feed and a live alert. The Testcontainers suite required a Docker engine unavailable on the machine. I did not run a performance benchmark.

### What would you change first at higher scale?

I would define acceptable decision latency and failure semantics, then instrument and load-test the actual deployment before choosing changes. An outbox could record notification intent inside the same PostgreSQL transaction as the decision. Large audit searches would benefit from query-plan measurements and cursor pagination, and the Redis active-account gauge would need a cheaper alternative to key scans. Analyst access would move from a shared secret to role-based authentication.

## Resume bullets

- Extended a Java 21 and Spring Boot fraud engine with three explainable risk dispositions, configurable thresholds, and an analyst review workflow that preserves automated decisions and resolution notes.
- Hardened Kafka ingestion and recovery with broker-confirmed submissions, source-specific dead-letter routing, and PostgreSQL transaction locks for duplicate evaluation.
- Built a responsive monitoring dashboard with decision counts, risk explanations, transaction filters, and new-block alerts backed by PostgreSQL audit history.
- Verified the packaged application using synthetic end-to-end transactions across Kafka, Redis, PostgreSQL, REST, and Chrome, with passing Java unit tests and coverage checks.
