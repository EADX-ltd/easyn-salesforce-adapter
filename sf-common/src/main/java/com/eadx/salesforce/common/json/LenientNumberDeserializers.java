package com.eadx.salesforce.common.json;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;

import java.io.IOException;

/**
 * Integer/Short deserializers that trim the text and accept a trailing minus sign ({@code "12-"} is {@code -12}),
 * as some source systems write negative numbers that way. Blank text is {@code null}, like in the lenient date/time
 * deserializers. Anything else that is not a number fails.
 */
final class LenientNumberDeserializers {

    private LenientNumberDeserializers() {
    }

    static String normalize(String text) {
        String trimmed = text.trim();
        if (trimmed.endsWith("-")) {
            return "-" + trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    static final class IntegerDeserializer extends JsonDeserializer<Integer> {
        @Override
        public Integer deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            String text = normalize(p.getText());
            return text.isEmpty() ? null : Integer.valueOf(text);
        }
    }

    static final class ShortDeserializer extends JsonDeserializer<Short> {
        @Override
        public Short deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            String text = normalize(p.getText());
            return text.isEmpty() ? null : Short.valueOf(text);
        }
    }
}
