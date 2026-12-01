package com.eadx.salesforce.common.json;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalQuery;
import java.util.List;

/**
 * LocalDate / LocalTime / LocalDateTime deserializers that try a list of common formats in order. Empty text gives
 * {@code null}; text that matches no format is logged at WARN and also gives {@code null} (never an exception).
 */
@Slf4j
final class LenientTemporalDeserializers {

    static final List<DateTimeFormatter> DATE_TIME_FORMATS = formats(
            "yyyyMMddHHmmss", "yyyyMMddHHmmss.SSSSSSS", "yyyy-MM-dd'T'HH:mm:ss'Z'", "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss", "dd.MM.yyyy HH:mm:ss", "dd/MM/yyyy HH:mm:ss", "dd-MM-yyyy HH:mm",
            "EEEE, d MMMM yyyy HH:mm:ss", "d MMMM yyyy, HH:mm", "dd/MM/yyyy HH:mm:ss.SSS", "MM/dd/yyyy HH:mm:ss");

    static final List<DateTimeFormatter> DATE_FORMATS = formats(
            "yyyy-MM-dd", "yyyyMMdd", "dd.MM.yyyy", "dd/MM/yyyy", "MM-dd-yyyy", "EEE, dd MMM yyyy", "MMMM dd, yyyy",
            "yyyy/MM/dd", "dd-MM-yyyy", "yyyy.MM.dd");

    static final List<DateTimeFormatter> TIME_FORMATS = formats(
            "HH:mm:ss", "HH:mm", "hh:mm:ss a", "hh:mm a", "HHmmss", "HH:mm:ss.SSS", "hh:mm:ss.SSS a", "HH:mm:ss z",
            "HH:mm:ss XXX", "KK:mm:ss a", "hh 'o''clock' a", "HH:mm:ss Z");

    private LenientTemporalDeserializers() {
    }

    private static List<DateTimeFormatter> formats(String... patterns) {
        return java.util.Arrays.stream(patterns).map(DateTimeFormatter::ofPattern).toList();
    }

    /** First format that parses {@code text}, or {@code null} (logged) if none does. */
    static <T> T parse(String text, List<DateTimeFormatter> formats, TemporalQuery<T> query, String kind) {
        for (DateTimeFormatter format : formats) {
            try {
                return format.parse(text, query);
            } catch (DateTimeParseException e) {
                // try the next format
            }
        }
        log.warn("{}: Text {} could not be parsed", kind, text);
        return null;
    }

    static final class LocalDateTimeDeserializer extends JsonDeserializer<LocalDateTime> {
        @Override
        public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            String raw = p.getText().trim();
            if (StringUtils.isBlank(raw)) {
                return null;
            }
            // quotes inside the value (e.g. "'2024-01-02 03:04:05'") are dropped
            String text = StringUtils.replaceEach(raw, new String[]{"'", "\""}, new String[]{"", ""});
            return parse(text, DATE_TIME_FORMATS, LocalDateTime::from, "DateTimeParseException");
        }
    }

    static final class LocalDateDeserializer extends JsonDeserializer<LocalDate> {
        @Override
        public LocalDate deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            String text = p.getText().trim();
            return text.isEmpty() ? null : parse(text, DATE_FORMATS, LocalDate::from, "DateParseException");
        }
    }

    static final class LocalTimeDeserializer extends JsonDeserializer<LocalTime> {
        @Override
        public LocalTime deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            String text = p.getText().trim();
            return text.isEmpty() ? null : parse(text, TIME_FORMATS, LocalTime::from, "TimeParseException");
        }
    }
}
