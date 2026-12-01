# easyn-salesforce-adapter

Streams Salesforce records into Kafka as Avro.

**sf-extractor-app** polls Salesforce (Bulk API 2.0, or the Query API for single records) and writes every record of
an SObject to `<object>.raw.v1`. It remembers how far it got per SObject in a compacted watermark topic, so each run
only fetches what changed since the last one (`SystemModstamp`).

The Java model of each SObject (DTOs, Avro schemas, mappers) is generated at build time from your Salesforce org,
so the adapter follows your org's fields, including custom fields.

```mermaid
flowchart LR
    SF[(Salesforce)] -- "Bulk API 2.0 / Query API<br/>every 5 min, since last watermark" --> EX[sf-extractor-app]
    EX -- "Avro records" --> RAW[["&lt;object&gt;.raw.v1"]]
    EX <-- "per-SObject watermark" --> WM[["salesforce.watermarks<br/>(compacted)"]]
```

> Status: preparing the first public release, 0.1.0 (see [CHANGELOG.md](CHANGELOG.md)). No known issues are open;
> [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md) lists what was found and fixed.

## Modules

| Module | What it contains |
|---|---|
| `sf-models` | Generated from the Salesforce org **on every build**: camel-salesforce DTOs, Avro schemas and classes (`com.eadx.avro.sf`), DTO↔Avro mappers, `ModelContext`. The SObjects are listed in `salesforce.objects` in `sf-models/pom.xml`. |
| `sf-codegen` | Build-time generator: each module renders its own `src/main/codegen/*.ftl` templates, registered in `src/main/codegen/templates.properties`, once per SObject or once for all (routes, serdes, `createTopics.sh`). Not a runtime dependency. |
| `sf-common` | Shared runtime pieces: the default Jackson `ObjectMapper`, HTTP basic auth for `/api/**`, the flow log format, Kafka defaults (`common.properties`). |
| `sf-kafka` | Camel Kafka endpoints, Avro serdes, the watermark topic (writer, REST controller, KTable store). |
| `sf-adapter` | Camel Salesforce routes (Bulk API 2.0 and Query API), SOQL generation, processors. |
| `apps/sf-extractor-app` | Deployable: `sf-adapter` + `sf-kafka`. |

Module boundaries are enforced by an ArchUnit test (`*ArchitectureTest`) in each library module; for example,
`sf-kafka` must not depend on Camel Salesforce or on the Salesforce DTOs.

## Building

Requirements: Java 17 and, optionally, Docker (for the Kafka integration test). No Salesforce org is needed:

```bash
./mvnw clean verify
```

The models are built from the Salesforce DTOs committed in `sf-models/src/snapshot/java` (`User`, `Event`,
`Account`, generated from a Developer Edition org).

### Generating the models from your org

To generate the DTOs from your own org instead, for other SObjects or your custom fields, set the credentials as
environment variables. They are never read from the repository:

```bash
# ~/.config/sf-models.env  (chmod 600)
SF_CLIENT_ID=<consumer key of the External Client App>
SF_USERNAME=<user to log in as>
SF_LOGIN_URL=https://<your-domain>.my.salesforce.com
SF_KEYSTORE=/path/to/sf-models-jwt.p12
SF_KEYSTORE_PASSWORD=<keystore password>
```

```bash
set -a; . ~/.config/sf-models.env; set +a
./mvnw clean verify
```

With `SF_CLIENT_ID` set, the `salesforce-live` profile logs in, generates the DTOs and copies them into the snapshot
(with the org's host name replaced by `example.my.salesforce.com`). `git diff sf-models/src/snapshot` then shows what
changed in the org. If another required variable is missing, the build stops at `validate` with a message that
names it. `-P!salesforce-live` uses the snapshot even when the variables are set.

### Salesforce setup (OAuth JWT Bearer)

1. Create a key pair and keystore (the private key never leaves your machine):
   ```bash
   keytool -genkeypair -alias sf-models -keyalg RSA -keysize 2048 -validity 730 -dname "CN=sf-models-build" \
     -storetype PKCS12 -keystore sf-models-jwt.p12
   keytool -exportcert -rfc -alias sf-models -keystore sf-models-jwt.p12 -file sf-models-jwt.crt
   ```
2. In Salesforce Setup create an **External Client App**: OAuth enabled, scopes *api* and *refresh_token,
   offline_access*, **Enable JWT Bearer Flow** with `sf-models-jwt.crt` uploaded.
3. In its policies set *Permitted Users* to **Admin approved users are pre-authorized** and add the profile or
   permission set of the build user (it needs *API Enabled* and read access to the SObjects).
4. Put the consumer key and the username into the env file above.

An org that has a Connected App with the username-password flow works too: set `SF_PASSWORD` and
`SF_CLIENT_SECRET` instead of the keystore variables (details at the top of `sf-models/pom.xml`).

### Adding an SObject

Add its API name to `salesforce.objects` in `sf-models/pom.xml` and rebuild with credentials (see above), then
commit the updated snapshot. The DTO, Avro schema, mapper, routes,
serdes and topic script are generated for it.

### Tests and coverage

Every module must cover **100% of the lines and branches** of its hand-written code; `verify` fails otherwise
(JaCoCo). Generated code is excluded (see the comment on `jacoco-maven-plugin` in the root `pom.xml`) and is tested
through its generators and the code that uses it. A module without coverage data fails the build too.
Reports: `<module>/target/site/jacoco/index.html`.

`WatermarkStoreKafkaIntegrationTest` (sf-kafka) runs against a real Kafka broker in Docker (Testcontainers) and is
skipped when Docker is not available.

## Running

Create the topics (`sf-kafka/target/generated-resources/sf-codegen/createTopics.sh` is generated for the configured
SObjects), then start the app:

```bash
java -jar apps/sf-extractor-app/target/sf-extractor-app-*.jar
```

The app has a Dockerfile in its directory. The image runs on a JRE as the unprivileged user `app` (uid 10001):
volumes mounted at `/app/kafka-streams` and `/app/logs` must be writable by that uid.

### Configuration

| Variable | App | Default | Meaning |
|---|---|---|---|
| `SF_CLIENT_ID`, `SF_CLIENT_SECRET`, `SF_LOGIN_URL` | extractor | – | Salesforce login at runtime (OAuth client credentials flow). |
| `KAFKA_BOOTSTRAP_SERVERS` | extractor | `localhost:9092` | Kafka brokers. |
| `SCHEMA_REGISTRY_URL` | extractor | `http://localhost:8081` | Confluent Schema Registry. |
| `KAFKA_ORIGIN` | extractor | `remote` | Where the Camel Kafka endpoints connect: `remote` (`KAFKA_BOOTSTRAP_SERVERS`, `SCHEMA_REGISTRY_URL`), `local` (localhost), `docker` (`kafka:9092`, `schema-registry:8081`) or `test`. Any other value stops the start. |
| `KAFKA_STREAMS_STATE_DIR` | extractor | `<tmp>/kafka-streams`; `/app/kafka-streams` in the image | State store of the watermark KTable. Mount a volume there; without it the store is rebuilt from the watermark topic on every start. |
| `WATERMARK_TOPIC` | extractor | `salesforce.watermarks` | Compacted topic with the last `SystemModstamp` per SObject. |
| `EXTRACTOR_KAFKA_STREAMS_ID` | extractor | `sf-extractor-watermark` | `application.id` of the extractor's watermark KTable. |
| `BASIC_AUTH_USERNAME`, `BASIC_AUTH_PASSWORD` | extractor | – (required) | User for HTTP basic auth on `/api/**`. |
| `CORS_ALLOWED_ORIGINS` | extractor | – (none) | Comma-separated browser origins that may call `/api/**` (with credentials), e.g. `https://ops.example.org`. |
| `JOB_DELAY`, `RETRY_CALL_DELAY`, `MAX_SHORT_RETRY` | extractor | `40000`, `10000`, `10` | Bulk API job polling: first delay and retry delay (ms), number of polls. A `Failed` or `Aborted` job fails at once. |
| `MAX_RECORDS` | extractor | `2000` | Bulk API: records per result page. |
| `SALESFORCE_LOG_HEADERS` | extractor | `false` | Log every header of the Bulk API result responses (including the SOQL query) at INFO, for troubleshooting. |

**Field exclusions.** The queries select every field of the generated DTO. Fields that exist in the org the models
were generated from but not in the org you query (or that the API user may not read) can be left out per SObject:

```properties
salesforce.query.exclude-fields[Account]=Duns_Number__c,Tax_number__c
```

Keep such org-specific lists with your deployment, e.g. `--spring.config.additional-location=file:/config/exclusions.properties`.

### HTTP endpoints

| Endpoint | App / port | Auth | Purpose |
|---|---|---|---|
| `POST /api/watermark` body `{"Account": "2024-01-01T00:00:00Z"}` (or epoch millis) | extractor / 8080 | basic | Set the watermark of one or more SObjects. Nothing is written when one entry is invalid. |
| `POST /api/watermark/reset/{sobject}` | extractor / 8080 | basic | Reset an SObject to a full load on the next run. |
| `GET /api/trigger-initial-flow` | extractor / 8088 (Camel) | basic | Start a full load of all SObjects in the background; answers `202`. Each SObject that loads completely gets a new watermark, so the next scheduled run continues from there. |
| `GET /api/trigger-initial-flow/{sobject}` | extractor / 8088 (Camel) | basic | The same for one SObject, e.g. `Account`. |
| `GET /api/trigger-flow/{sobject}/{salesforceId}` | extractor / 8088 (Camel) | basic | Fetch one record now and send it to Kafka; answers the number sent, `400` for an invalid id, `404` for an unknown SObject, `502` when Salesforce fails. |
| `/swagger-ui.html`, `/api-docs` | extractor / 8080 | none | OpenAPI documentation. |

All `/api` endpoints use the same user (`BASIC_AUTH_USERNAME` / `BASIC_AUTH_PASSWORD`). Basic auth sends the
password with every request, so put the app behind TLS (a reverse proxy or ingress) when they are reachable from
outside a trusted network.

The watermark endpoints accept only `Content-Type: application/json`, also for the reset, which has no body. A
browser cannot send that from another site without a CORS preflight, so a malicious page cannot use an operator's
saved credentials (CSRF). They accept only the SObjects of the build and answer `400`/`404` otherwise:

```bash
curl -u "$BASIC_AUTH_USERNAME:$BASIC_AUTH_PASSWORD" -X POST -H 'Content-Type: application/json' \
     http://extractor:8080/api/watermark/reset/Account
```

### Kafka security

The extractor uses two Kafka clients, configured separately. Set both when the brokers or the Schema Registry need
TLS or SASL:

| Client | Used for | Settings |
|---|---|---|
| Spring Kafka | the watermark KTable and writer | `spring.kafka.properties.<Kafka client property>`, e.g. `security.protocol`, `sasl.*`, `ssl.truststore.*`, and `basic.auth.*` for the Schema Registry. Use this form, not `spring.kafka.security.*`/`spring.kafka.ssl.*`: the Kafka Streams configuration is built from `spring.kafka.properties.*` only. |
| Camel Kafka component | the records the extractor sends (`*.raw.v1`, watermarks) | `camel.component.kafka.security-protocol`, `.sasl-mechanism`, `.sasl-jaas-config`, `.ssl-truststore-location`, `.ssl-keystore-location` (and passwords), `.additional-properties[...]` for Schema Registry credentials |

Example for SASL_SSL with a Schema Registry user:

```properties
spring.kafka.properties.security.protocol=SASL_SSL
spring.kafka.properties.sasl.mechanism=PLAIN
spring.kafka.properties.sasl.jaas.config=${KAFKA_JAAS_CONFIG}
spring.kafka.properties.basic.auth.credentials.source=USER_INFO
spring.kafka.properties.basic.auth.user.info=${SCHEMA_REGISTRY_USER_INFO}

camel.component.kafka.security-protocol=SASL_SSL
camel.component.kafka.sasl-mechanism=PLAIN
camel.component.kafka.sasl-jaas-config=${KAFKA_JAAS_CONFIG}
camel.component.kafka.additional-properties[basic.auth.credentials.source]=USER_INFO
camel.component.kafka.additional-properties[basic.auth.user.info]=${SCHEMA_REGISTRY_USER_INFO}
```

Setting only `spring.kafka.*` leaves the records the extractor sends unencrypted.

### Logging

Processing steps are logged as one structured line each, delimited by `#HLS#` and `#HLE#` for log parsers:

```text
flowInfo=PROCESSING, exchangeId=ID-1, message="#HLS# IID: SALESFORCE_ADAPTER, STEP: RECEIVE_FROM_SF, PKEY: 001A, STATE: IN_PROGRESS, MSG0: Fetched 3 records, PROPS: TYPE: Account #HLE#"
```

`flowInfo` is one of `START`, `PROCESSING`, `SUCCESS`, `FAILURE`, `RETRY`.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Report security issues privately as described in [SECURITY.md](SECURITY.md).

## Dependencies and licences

The project uses Spring Boot, Apache Camel, Apache Kafka and Apache Avro (Apache License 2.0), and Confluent's Avro
serializers and Schema Registry client, which are under the
[Confluent Community License](https://www.confluent.io/confluent-community-license/).

## License

Copyright 2026 EADX Ltd. Licensed under the [Apache License, Version 2.0](LICENSE) with the
[Commons Clause](https://commonsclause.com/) License Condition v1.0; see [LICENSE](LICENSE) and [NOTICE](NOTICE).

You may use, modify and redistribute the adapter, also inside your own commercial systems. You may not sell it, or
offer a product or service (including hosting or paid support) whose value derives entirely or substantially from
it. Because of this condition the licence is source-available, not an OSI-approved open-source licence.
