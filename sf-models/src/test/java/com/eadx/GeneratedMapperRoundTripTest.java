package com.eadx;

import com.eadx.mappers.EventMapper;
import org.apache.camel.salesforce.dto.Event;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end check of the build's code generation: the Salesforce DTO, the Avro class generated from the
 * {@code .avsc} written by {@link GenerateAvroSchema}, and the MapStruct mapper written by {@link GenerateMappers}.
 * Uses standard Event fields, which every Salesforce org has.
 */
class GeneratedMapperRoundTripTest {

    private final EventMapper mapper = Mappers.getMapper(EventMapper.class);

    @Test
    void anEventSurvivesADtoToAvroToDtoRoundTrip() {
        Event dto = new Event();
        dto.setSubject("Kick-off");
        dto.setActivityDate(LocalDate.of(2024, 3, 15));
        dto.setActivityDateTime(ZonedDateTime.of(2024, 3, 15, 10, 15, 30, 0, ZoneOffset.UTC));

        Event back = mapper.avroToDto(mapper.dtoToAvro(dto));

        assertThat(back.getSubject()).isEqualTo("Kick-off");
        assertThat(back.getActivityDate()).isEqualTo(LocalDate.of(2024, 3, 15));
        assertThat(back.getActivityDateTime().toInstant()).isEqualTo(dto.getActivityDateTime().toInstant());
    }

    @Test
    void dateTimesBecomeInstantsInTheAvroRecord() {
        Event dto = new Event();
        dto.setActivityDateTime(ZonedDateTime.of(2024, 3, 15, 12, 15, 30, 0, ZoneOffset.ofHours(2)));

        assertThat(mapper.dtoToAvro(dto).getActivityDateTime()).hasToString("2024-03-15T10:15:30Z");
    }
}
