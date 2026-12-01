package com.eadx.mapper.base;

import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;

import org.mapstruct.BeanMapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.NullValuePropertyMappingStrategy;
import org.mapstruct.control.DeepClone;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * MapStruct base of the generated DTO/Avro mappers. Time values are epoch milliseconds in UTC: a {@code LocalDate} is
 * its start of day in UTC, and the {@code Long -> time} methods are the inverses of the {@code time -> Long} ones.
 */
public interface AvroDtoMapper<AVRO extends SpecificRecordBase, DTO extends AbstractDescribedSObjectBase> {
    DTO avroToDto(AVRO avro);
    AVRO dtoToAvro(DTO dto);

    @BeanMapping(mappingControl = DeepClone.class)
    AVRO cloneAvro(AVRO in);

    @BeanMapping(mappingControl = DeepClone.class)
    DTO cloneDto(DTO in);

    @BeanMapping(mappingControl = DeepClone.class)
    void copyAvro(@MappingTarget AVRO existingAvro, AVRO deltaAvro);

    @BeanMapping(mappingControl = DeepClone.class)
    void copyDto(@MappingTarget DTO target, DTO source);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE, mappingControl = DeepClone.class)
    void patchAvro(@MappingTarget AVRO existingAvro, AVRO deltaAvro);

    @BeanMapping(nullValuePropertyMappingStrategy = NullValuePropertyMappingStrategy.IGNORE, mappingControl = DeepClone.class)
    void patchDto(@MappingTarget DTO target, DTO source);

    default byte[] map(ByteBuffer value) {
        if (value != null) {
            // the remaining bytes, without moving the buffer's position
            ByteBuffer view = value.duplicate();
            byte[] bytes = new byte[view.remaining()];
            view.get(bytes);
            return bytes;
        }
        return null;
    }

    default ByteBuffer map(byte[] value) {
        if (value != null) {
            return ByteBuffer.wrap(value);
        }
        return null;
    }
    default LocalDate mapToLocalDate(Long value) {
        if (value != null) {
            return Instant.ofEpochMilli(value).atZone(ZoneOffset.UTC).toLocalDate();
        }
        return null;
    }

    default ZonedDateTime mapToZonedDateTime(Long value) {
        if (value != null) {
            return Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault());
        }
        return null;
    }

    default Long map(ZonedDateTime value) {
        if (value != null) {
            return value.toInstant().toEpochMilli();
        }
        return null;
    }

    default Long map(LocalDateTime value) {
        if (value != null) {
            return value.toInstant(ZoneOffset.UTC).toEpochMilli();
        }
        return null;
    }

    default Long map(LocalDate value) {
        if (value != null) {
            return value.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        }
        return null;
    }

    default List<String> map(String value) {

        if (value != null) {
            ArrayList<String> result = new ArrayList<>();
            result.add(value);
            return result;
        }
        return null;
    }

    default String map(List<String> value) {
        if (value != null && !value.isEmpty()) {
            return value.get(0);
        }
        return null;
    }
    default ZonedDateTime mapInstantToZoned(Instant value) {
        if (value != null) {
            return value.atZone(ZoneId.systemDefault());
        }
        return null;
    }

    default Instant mapZonedToInstant(ZonedDateTime value) {
        if (value != null) {
            return value.toInstant();
        }
        return null;
    }
}
