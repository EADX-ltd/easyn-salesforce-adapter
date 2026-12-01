package com.eadx.salesforce.kafka.characterization;

import com.eadx.salesforce.kafka.watermark.WatermarkController;
import com.eadx.salesforce.kafka.watermark.WatermarkConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The manual watermark REST API (POST /api/watermark, POST /api/watermark/reset/{table}). */
class WatermarkControllerTest {

    private static final String TOPIC = "salesforce.watermarks";

    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, Long> template = mock(KafkaTemplate.class);
    private final WatermarkController controller = new WatermarkController(template);

    @BeforeEach
    void setTopic() {
        ReflectionTestUtils.setField(controller, "watermarkTopic", TOPIC);
    }

    @Test
    void publishesIsoTimestampAsEpochMillis() {
        ResponseEntity<String> response = controller.publishWatermark(Map.of("Account", "2024-05-01T10:00:00Z"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(template).send(TOPIC, "Account", 1714557600000L);
    }

    @Test
    void publishesEpochMillisAsIs() {
        controller.publishWatermark(Map.of("Event", "1714557600000"));

        verify(template).send(TOPIC, "Event", 1714557600000L);
    }

    @Test
    void invalidTimestampReturns400() {
        Map<String, String> request = new LinkedHashMap<>();
        request.put("Account", "not-a-date");

        ResponseEntity<String> response = controller.publishWatermark(request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(template, never()).send(anyString(), anyString(), anyLong());
    }

    @Test
    void nothingIsPublishedWhenOneEntryIsInvalid() {
        Map<String, String> request = new LinkedHashMap<>();
        request.put("Account", "1714557600000");
        request.put("Event", "garbage");

        ResponseEntity<String> response = controller.publishWatermark(request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo(
                "Invalid timestamp for Event: use ISO-8601 with offset (2024-01-01T00:00:00Z) or epoch milliseconds");
        verify(template, never()).send(anyString(), anyString(), anyLong());
    }

    @Test
    void missingTimestampReturns400() {
        Map<String, String> request = new LinkedHashMap<>();
        request.put("Account", null);

        assertThat(controller.publishWatermark(request).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(template, never()).send(anyString(), anyString(), anyLong());
    }

    @Test
    void unknownSObjectIsRejectedWithoutRepeatingIt() {
        ResponseEntity<String> response = controller.publishWatermark(Map.of("<script>x</script>", "1714557600000"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo("Unknown SObject. Known: Account, Event, User");
        verify(template, never()).send(anyString(), anyString(), anyLong());
    }

    @Test
    void resetOfAnUnknownSObjectReturns404() {
        ResponseEntity<String> response = controller.resetWatermark("Invoice__c\r\nINFO forged");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isEqualTo("Unknown SObject. Known: Account, Event, User");
        verify(template, never()).send(anyString(), anyString(), anyLong());
    }

    /** CSRF: a cross-site form or no-cors fetch cannot send application/json without a CORS preflight. */
    @Test
    void endpointsAcceptOnlyJsonRequests() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller).build();

        mvc.perform(post("/api/watermark/reset/Account").contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(post("/api/watermark/reset/Account").contentType(MediaType.TEXT_PLAIN))
                .andExpect(status().isUnsupportedMediaType());
        mvc.perform(post("/api/watermark").contentType(MediaType.TEXT_PLAIN).content("{\"Account\":\"1\"}"))
                .andExpect(status().isUnsupportedMediaType());
        verify(template, never()).send(anyString(), anyString(), anyLong());

        mvc.perform(post("/api/watermark/reset/Account").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN));
        mvc.perform(post("/api/watermark").contentType(MediaType.APPLICATION_JSON).content("{\"Event\":\"1\"}"))
                .andExpect(status().isOk());
        verify(template).send(TOPIC, "Event", 1L);
    }

    @Test
    void resetPublishesInitialWatermark() {
        ResponseEntity<String> response = controller.resetWatermark("Account");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(template).send(TOPIC, "Account", WatermarkConstants.INITIAL_WATERMARK.toInstant().toEpochMilli());
        verify(template, never()).send(any(), any());
    }
}
