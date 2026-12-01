package com.eadx.salesforce.common.json;

import com.fasterxml.jackson.databind.JsonMappingException;
import org.apache.camel.component.salesforce.api.dto.AbstractSObjectBase;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JacksonConfigTest {

    private final ObjectMapper mapper = new JacksonConfig().defaultObjectMapper();

    @Test
    void replacesSpringBootsObjectMapperWhenAutoConfigured() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonConfig.class, JacksonAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasSingleBean(ObjectMapper.class);
                    assertThat(context.getBeanNamesForType(ObjectMapper.class)).containsExactly(JacksonConfig.DEFAULT_MAPPER);
                });
    }

    @Test
    void isRegisteredAsAnAutoConfiguration() throws Exception {
        String imports = new String(getClass().getResourceAsStream(
                "/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports").readAllBytes());

        assertThat(imports.lines()).contains(JacksonConfig.class.getName());
    }

    @Test
    void ignoresUnknownPropertiesAndUnknownEnumValues() throws Exception {
        Target target = mapper.readValue("{\"name\":\"a\",\"unknown\":1,\"color\":\"PURPLE\"}", Target.class);

        assertThat(target.name).isEqualTo("a");
        assertThat(target.color).isNull();
    }

    @Test
    void doesNotWriteNullFieldsAndSerializesEmptyBeans() throws Exception {
        assertThat(mapper.writeValueAsString(new Target())).isEqualTo("{}");
        assertThat(mapper.writeValueAsString(new Empty())).isEqualTo("{}");
    }

    @Test
    void writesJavaTimeTypes() throws Exception {
        assertThat(mapper.writeValueAsString(Map.of("d", LocalDate.of(2024, 1, 2)))).isEqualTo("{\"d\":[2024,1,2]}");
    }

    @Test
    void knowsTheFieldsToNullFilterOfTheSalesforceDtos() throws Exception {
        // camel-salesforce DTOs are annotated with @JsonFilter("fieldsToNull"); without the filter this would fail
        SalesforceDto dto = new SalesforceDto();
        dto.setName("x");

        assertThat(mapper.writeValueAsString(dto)).contains("\"Name\":\"x\"");
    }

    @Nested
    class LenientNumbers {

        @ParameterizedTest
        @CsvSource({"' 42 ', 42", "'12-', -12", "-7, -7"})
        void parsesIntegersWithSpacesAndTrailingMinus(String text, int expected) throws Exception {
            assertThat(mapper.readValue("{\"i\":\"" + text + "\"}", Numbers.class).i).isEqualTo(expected);
        }

        @ParameterizedTest
        @CsvSource({"' 42 ', 42", "'12-', -12"})
        void parsesShortsWithSpacesAndTrailingMinus(String text, short expected) throws Exception {
            assertThat(mapper.readValue("{\"s\":\"" + text + "\"}", Numbers.class).s).isEqualTo(expected);
        }

        @Test
        void blankTextIsNull() throws Exception {
            Numbers n = mapper.readValue("{\"i\":\"\",\"s\":\"  \"}", Numbers.class);

            assertThat(n.i).isNull();
            assertThat(n.s).isNull();
        }

        @Test
        void failsOnTextThatIsNotANumber() {
            assertThatThrownBy(() -> mapper.readValue("{\"i\":\"4x\"}", Numbers.class))
                    .isInstanceOf(JsonMappingException.class)
                    .hasRootCauseInstanceOf(NumberFormatException.class);
        }
    }

    @Nested
    class LenientTemporals {

        @ParameterizedTest
        @ValueSource(strings = {"2024-01-02", "20240102", "02.01.2024", "02/01/2024", "2024/01/02", "2024.01.02",
                " 2024-01-02 "})
        void parsesDatesInManyFormats(String text) throws Exception {
            LocalDate date = mapper.readValue("{\"date\":\"" + text + "\"}", Temporals.class).date;

            assertThat(date).isEqualTo(LocalDate.of(2024, 1, 2));
        }

        @ParameterizedTest
        @ValueSource(strings = {"2024-01-02T03:04:05Z", "2024-01-02T03:04:05", "2024-01-02 03:04:05", "20240102030405",
                "02.01.2024 03:04:05", "'2024-01-02 03:04:05'", "01/02/2024 03:04:05"})
        void parsesDateTimesInManyFormatsAndDropsQuotes(String text) throws Exception {
            String json = "{\"dateTime\":" + mapper.writeValueAsString(text) + "}";

            LocalDateTime dateTime = mapper.readValue(json, Temporals.class).dateTime;

            // "01/02/2024 ..." is read as dd/MM (2024-02-01): the day-first formats come before MM/dd/yyyy
            LocalDate expectedDate = text.startsWith("01/02") ? LocalDate.of(2024, 2, 1) : LocalDate.of(2024, 1, 2);
            assertThat(dateTime).isEqualTo(expectedDate.atTime(3, 4, 5));
        }

        @ParameterizedTest
        @ValueSource(strings = {"03:04:05", "03:04", "030405"})
        void parsesTimesInManyFormats(String text) throws Exception {
            LocalTime time = mapper.readValue("{\"time\":\"" + text + "\"}", Temporals.class).time;

            assertThat(time).isEqualTo(text.equals("03:04") ? LocalTime.of(3, 4) : LocalTime.of(3, 4, 5));
        }

        @Test
        void emptyTextIsNull() throws Exception {
            Temporals t = mapper.readValue("{\"date\":\" \",\"time\":\"\",\"dateTime\":\"  \"}", Temporals.class);

            assertThat(List.of(t)).allSatisfy(v -> {
                assertThat(v.date).isNull();
                assertThat(v.time).isNull();
                assertThat(v.dateTime).isNull();
            });
        }

        @Test
        void textInNoKnownFormatIsNull() throws Exception {
            Temporals t = mapper.readValue("{\"date\":\"soon\",\"time\":\"later\",\"dateTime\":\"never\"}", Temporals.class);

            assertThat(t.date).isNull();
            assertThat(t.time).isNull();
            assertThat(t.dateTime).isNull();
        }
    }

    public enum Color { RED }

    public static class Target {
        public String name;
        public Color color;
    }

    public static class Empty {
    }

    public static class SalesforceDto extends AbstractSObjectBase {
    }

    public static class Numbers {
        public Integer i;
        public Short s;
    }

    public static class Temporals {
        public LocalDate date;
        public LocalTime time;
        public LocalDateTime dateTime;
    }
}
