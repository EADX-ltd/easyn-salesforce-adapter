package com.eadx.salesforce.common.json;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.module.afterburner.AfterburnerModule;
import org.apache.camel.component.salesforce.api.FieldsToNullPropertyFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * The application's primary {@link ObjectMapper} (bean name {@value #DEFAULT_MAPPER}), auto-configured for every app
 * that has this module on its classpath. It replaces Spring Boot's default mapper (configured before
 * {@link JacksonAutoConfiguration}, whose mapper backs off when one exists).
 * <ul>
 *   <li>unknown properties are ignored, unknown enum values become {@code null}, empty beans serialize</li>
 *   <li>{@code null} fields are not written</li>
 *   <li>java.time support, plus lenient Integer/Short and LocalDate/LocalTime/LocalDateTime parsing
 *       ({@link LenientNumberDeserializers}, {@link LenientTemporalDeserializers})</li>
 *   <li>the {@code fieldsToNull} filter that the camel-salesforce DTOs are annotated with</li>
 * </ul>
 */
@AutoConfiguration(before = JacksonAutoConfiguration.class)
public class JacksonConfig {

    public static final String DEFAULT_MAPPER = "default_mapper";

    @Bean(name = DEFAULT_MAPPER)
    @Primary
    public ObjectMapper defaultObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(SerializationFeature.FAIL_ON_EMPTY_BEANS, false);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        mapper.configure(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL, true);
        mapper.setSerializationInclusion(JsonInclude.Include.NON_NULL);
        mapper.registerModule(new AfterburnerModule());
        mapper.registerModule(new JavaTimeModule());

        SimpleModule lenient = new SimpleModule("lenient-parsing");
        lenient.addDeserializer(Short.class, new LenientNumberDeserializers.ShortDeserializer());
        lenient.addDeserializer(Integer.class, new LenientNumberDeserializers.IntegerDeserializer());
        lenient.addDeserializer(LocalDateTime.class, new LenientTemporalDeserializers.LocalDateTimeDeserializer());
        lenient.addDeserializer(LocalDate.class, new LenientTemporalDeserializers.LocalDateDeserializer());
        lenient.addDeserializer(LocalTime.class, new LenientTemporalDeserializers.LocalTimeDeserializer());
        mapper.registerModule(lenient);

        mapper.setFilterProvider(new SimpleFilterProvider().addFilter("fieldsToNull", new FieldsToNullPropertyFilter()));
        return mapper;
    }
}
