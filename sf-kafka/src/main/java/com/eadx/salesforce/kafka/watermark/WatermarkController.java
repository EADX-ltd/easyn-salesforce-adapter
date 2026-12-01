package com.eadx.salesforce.kafka.watermark;

import com.eadx.context.ModelContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Sets the watermark of SObjects by hand. Both endpoints accept only {@code Content-Type: application/json}: a
 * browser cannot send that cross-site without a CORS preflight, which {@code /api/**} refuses unless the origin is
 * configured, so a page on another site cannot use an operator's cached credentials to reset a watermark (CSRF).
 * Only the SObjects of this build are accepted, and answers never repeat a value that was not validated.
 */
@Slf4j
@RestController
@RequestMapping(value = "/api/watermark", consumes = MediaType.APPLICATION_JSON_VALUE,
        produces = MediaType.TEXT_PLAIN_VALUE)
@RequiredArgsConstructor
public class WatermarkController {

    /** The SObjects this build was generated for, e.g. {@code Account}. */
    static final Set<String> KNOWN_SOBJECTS = Arrays.stream(ModelContext.values())
            .map(ModelContext::getSObjectName)
            .collect(Collectors.toCollection(TreeSet::new));

    static final String UNKNOWN_SOBJECT = "Unknown SObject. Known: " + String.join(", ", KNOWN_SOBJECTS);

    private final KafkaTemplate<String, Long> watermarkKafkaTemplate;

    @Value("${kafka.topics.watermark}")
    private String watermarkTopic;

    /**
     * Body {@code {"Account": "2024-01-01T00:00:00Z", "Event": "1704067200000"}} (ISO-8601 or epoch millis). Every
     * entry is checked first; nothing is published when one is invalid.
     */
    @PostMapping
    public ResponseEntity<String> publishWatermark(@RequestBody Map<String, String> watermarkRequest) {
        Map<String, Long> watermarks = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : watermarkRequest.entrySet()) {
            String sObject = entry.getKey();
            if (!KNOWN_SOBJECTS.contains(sObject)) {
                return ResponseEntity.badRequest().body(UNKNOWN_SOBJECT);
            }
            Long epochMillis = parseTimestamp(entry.getValue());
            if (epochMillis == null) {
                return ResponseEntity.badRequest().body("Invalid timestamp for " + sObject
                        + ": use ISO-8601 with offset (2024-01-01T00:00:00Z) or epoch milliseconds");
            }
            watermarks.put(sObject, epochMillis);
        }

        watermarks.forEach((sObject, epochMillis) -> {
            watermarkKafkaTemplate.send(watermarkTopic, sObject, epochMillis);
            log.info("[WATERMARK] Published watermark for table '{}': {}", sObject, epochMillis);
        });
        return ResponseEntity.ok("Watermark(s) published successfully");
    }

    @PostMapping("/reset/{tableName}")
    public ResponseEntity<String> resetWatermark(@PathVariable String tableName) {
        if (!KNOWN_SOBJECTS.contains(tableName)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(UNKNOWN_SOBJECT);
        }
        Long initialEpochMillis = WatermarkConstants.INITIAL_WATERMARK.toInstant().toEpochMilli();
        watermarkKafkaTemplate.send(watermarkTopic, tableName, initialEpochMillis);
        log.info("[WATERMARK] Reset watermark for table '{}' to initial value: {} ({})",
                tableName, initialEpochMillis, WatermarkConstants.INITIAL_WATERMARK_STRING);
        return ResponseEntity.ok("Watermark for '" + tableName + "' reset to full load (" + WatermarkConstants.INITIAL_WATERMARK_STRING + ")");
    }

    /** Epoch millis of an ISO-8601 timestamp with offset or of an epoch-millis number; {@code null} for anything else. */
    private static Long parseTimestamp(String value) {
        if (value == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toInstant().toEpochMilli();
        } catch (DateTimeParseException notIso) {
            try {
                return Long.parseLong(value);
            } catch (NumberFormatException notMillis) {
                return null;
            }
        }
    }
}
