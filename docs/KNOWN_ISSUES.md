# Known issues

Found while bringing the hand-written code to 100% test coverage (2026-11-25). Each issue was pinned by a test that
asserted the behaviour at the time; the fix changed that test to assert the expected behaviour. New issues go in a
table here, with the test that pins them.

Paths are relative to each module's `src/main/java/com/eadx/...`; line numbers are as of 2026-11-25.

No open issues are known.

## Cleaned up

- sf-common `BasicAuthRestConfig`: the unused `RestTemplate` bean and JAXB XML message converter are removed, with
  the JAXB dependencies.
- sf-common lenient Integer/Short parsing returns `null` for blank text, like the date/time parsers (the Bulk path
  already turned empty CSV cells into `null`, so this only affects other callers).
- sf-adapter `SOQLQueryGenerator` is a normal bean: the configured exclusions are constructor-injected instead of
  static state, and `QueryApiRouteBuilder` gets the generator injected.
- sf-adapter `SFLogProcessor`: the property is `salesforce.log.headers` (`SALESFORCE_LOG_HEADERS`).
- sf-models `GenerateAvroSchema`: the commented-out heuristics and their helpers, and `DROP_FIELD_NAMES` (fully
  covered by the `BeanSerializerModifier`) are removed; the whitelist is per run instead of static. The schemas
  generated for the real SObjects are byte-identical before and after.
- sf-models `GenerateModelContextEnum.main` takes `<dtoPackage> <avroPackage> <outputDir>` (the pom passes them).
- sf-models `GenerateMappers`: unused imports and the log typo; the manual `DtoRewriter` tool and its JDT test
  dependency.
- sf-extractor-app test: Camel starts the Kafka producers of the stopped routes with the context; the test makes
  them lazy, so it no longer tries `localhost:9092`. In production the routes run and use those producers.

## Removed during the public-release clean-up

- Org-specific field exclusions in `SOQLQueryGenerator` (now configuration: `salesforce.query.exclude-fields[...]`).
- The committed Pub/Sub Avro classes (`AccountPubSub`, `AccountChangeEvent`, `Address`, `ChangeEventHeader`,
  `ChangeType`), their unused serde beans, `AvroRawMapper`, the Pub/Sub `Address` Jackson mix-in, and the fully
  commented-out `AnnotationBasedSchemaGenerator` and `AccountMapperPubSub`. They belonged to a separate Pub/Sub
  integration and were generated from one particular org.
- `SOQLQueryGenerator.main()` and the unused `convertToCamelCase`.

## Fixed after the public-release clean-up

- #1 sf-adapter `ValidationProcessor`: a Bulk API job in state `Failed` or `Aborted` now fails at once with
  `QueryProcessException` (job id and state) instead of being polled until `max.short.retry`.
- #2 `ValidationProcessor`: when the last status poll returned no job, the max-attempts error dereferenced `null`;
  it now uses the job id header and throws `QueryProcessException`.
- #3 sf-adapter `QueryApiRouteBuilder`: the failure log is built per exchange, with the real Kafka key (or `UNKNOWN`)
  and the exception's stack trace instead of literal `${...}` placeholders.
- #4 `QueryApiRouteBuilder`: records the mapper turns into `null` are filtered out before counting and reported in
  a WARN line.
- #5 `fetchedCount` is an `AtomicLong` everywhere (`IncrementFetchedCounter.add/current`); the Query API route
  returns it as a `Long`.
- #6 sf-adapter `SalesforceConfig`: the Salesforce component's DTO package is `org.apache.camel.salesforce.dto`.
- #7 sf-adapter `SalesforceEndpointProducer`: the API version comes from `camel.component.salesforce.api-version`
  (default `56.0`).
- #9 sf-adapter `ResultDataProcessor`: a short Bulk CSV row fails with `QueryProcessException` giving the column and
  field counts and the cause; the row values are no longer logged.
- #9a sf-common `BasicAuthRestConfig`: CORS allows only the origins in `application.cors.allowed-origins`
  (`CORS_ALLOWED_ORIGINS`), none by default.
- #1b `ValidationProcessor` no longer sleeps on the route thread: it judges one job-status response, and the Bulk
  route polls again after an asynchronous `delay` (route `pollBulkJobStatus`) while the job is pending.
- #10 A DTO field without a superclass (primitive or interface type) no longer causes a `NullPointerException` in
  `SOQLQueryGenerator`, `GenerateAvroSchema` and `GenerateMappers`; it is treated as a scalar field.
- #11 `BulkQueryRouteBuilder`: without the `startTime` property the summary line says `for :unknown` instead of
  failing.
- #12 `BaseRouteBuilder` / `QueryApiRouteBuilder` error handlers: without a route context the SObject is logged as
  `UNKNOWN` instead of failing inside the handler.
- #13 sf-kafka `StoreRepository.getLatestWatermark()` (unused, and broken on the watermark store) and
  `WatermarkConstants.LATEST_WATERMARK_KEY` are removed.
- #14 sf-models `AvroDtoMapper` (and `MapperTemplate.ftl`): all time conversions use epoch milliseconds in UTC and
  are inverses; a `LocalDate` is its start of day in UTC (no longer the current time of day).
- #15 `AvroDtoMapper.map(List<String>)` returns `null` for `null`.
- #16 `AvroDtoMapper.map(ByteBuffer)` returns the remaining bytes and leaves the buffer's position alone.
- #17 sf-models `GenerateAvroSchema`: the describe-file whitelist also applies to `String[]` fields.

## Fixed while adding tests

- sf-models `GenerateAvroSchema.loadWhitelists`: a describe file without a `fields` array threw `ClassCastException`
  (`path("fields")` never returns `null`); it is now skipped.
- sf-models `GenerateAvroSchema.main` ignored its arguments and always wrote to `./target/generated-avro`; with a bad
  argument count it called `System.exit(1)` (which kills Maven's JVM under `exec:java`); it now throws.
- sf-kafka: the Kafka Streams state listener was never registered, so the watermark store was never attached
  (`KafkaStreamsStateListenerConfig`, covered by `WatermarkStoreKafkaIntegrationTest` against a real broker).

## Found in end-to-end tests

- The REST full load (`/api/trigger-initial-flow`, Query API) wrote no watermark, so the next scheduled Bulk run
  loaded every record again and the raw topics received each record twice. A successful full load now writes the
  newest `SystemModstamp` it sent as the watermark (`QueryApiRouteBuilder`). A failed one writes none, and neither
  does `/api/trigger-flow` (one record).
