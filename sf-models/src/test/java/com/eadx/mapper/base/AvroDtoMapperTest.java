package com.eadx.mapper.base;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

/**
 * The default conversion methods of {@link AvroDtoMapper}, which MapStruct uses in the generated mapper
 * implementations. The abstract mapping methods are implemented by MapStruct and not tested here.
 */
class AvroDtoMapperTest {

    @SuppressWarnings("unchecked")
    private final AvroDtoMapper<?, ?> mapper = mock(AvroDtoMapper.class, CALLS_REAL_METHODS);

    private static final Instant INSTANT = Instant.parse("2024-03-15T10:15:30.123Z");

    @Test
    void mapsAByteBufferToItsBytes() {
        assertThat(mapper.map(ByteBuffer.wrap(new byte[]{1, 2, 3}))).containsExactly(1, 2, 3);
    }

    @Test
    void mapsOnlyTheRemainingBytesOfAByteBufferAndLeavesItsPosition() {
        ByteBuffer slice = ByteBuffer.wrap(new byte[]{1, 2, 3}, 1, 1);

        assertThat(mapper.map(slice)).containsExactly(2);
        assertThat(slice.position()).isEqualTo(1);
    }

    @Test
    void mapsBytesToAByteBuffer() {
        byte[] bytes = {1, 2, 3};

        assertThat(mapper.map(bytes).array()).isSameAs(bytes);
    }

    @Test
    void mapsEpochMillisToTheLocalDateInUtc() {
        assertThat(mapper.mapToLocalDate(Instant.parse("2024-03-15T23:30:00Z").toEpochMilli()))
                .isEqualTo(LocalDate.of(2024, 3, 15));
    }

    @Test
    void mapsEpochMillisToAZonedDateTimeInTheSystemZone() {
        assertThat(mapper.mapToZonedDateTime(INSTANT.toEpochMilli()))
                .isEqualTo(INSTANT.atZone(ZoneId.systemDefault()));
    }

    @Test
    void mapsAZonedDateTimeToEpochMillis() {
        assertThat(mapper.map(INSTANT.atZone(ZoneOffset.ofHours(2)))).isEqualTo(INSTANT.toEpochMilli());
    }

    @Test
    void zonedDateTimeRoundTripsThroughLong() {
        ZonedDateTime value = INSTANT.atZone(ZoneId.systemDefault());

        assertThat(mapper.mapToZonedDateTime(mapper.map(value))).isEqualTo(value);
    }

    @Test
    void mapsALocalDateTimeToEpochMillisInUtc() {
        LocalDateTime value = LocalDateTime.of(2024, 3, 15, 10, 15, 30, 123_000_000);

        assertThat(mapper.map(value)).isEqualTo(INSTANT.toEpochMilli());
    }

    @Test
    void mapsALocalDateToItsStartOfDayInUtc() {
        LocalDate value = LocalDate.of(2024, 3, 15);

        assertThat(mapper.map(value)).isEqualTo(Instant.parse("2024-03-15T00:00:00Z").toEpochMilli());
        assertThat(mapper.mapToLocalDate(mapper.map(value))).isEqualTo(value);
    }

    @Test
    void mapsAStringToASingletonList() {
        assertThat(mapper.map("a")).containsExactly("a");
    }

    @Test
    void mapsAListToItsFirstElement() {
        assertThat(mapper.map(List.of("a", "b"))).isEqualTo("a");
    }

    @Test
    void mapsAnEmptyListToNull() {
        assertThat(mapper.map(List.<String>of())).isNull();
    }

    @Test
    void mapsAnInstantToAZonedDateTimeInTheSystemZone() {
        assertThat(mapper.mapInstantToZoned(INSTANT)).isEqualTo(INSTANT.atZone(ZoneId.systemDefault()));
    }

    @Test
    void mapsAZonedDateTimeToItsInstant() {
        assertThat(mapper.mapZonedToInstant(INSTANT.atZone(ZoneOffset.ofHours(2)))).isEqualTo(INSTANT);
    }

    @Test
    void mapsNullToNull() {
        assertThat(mapper.map((ByteBuffer) null)).isNull();
        assertThat(mapper.map((byte[]) null)).isNull();
        assertThat(mapper.mapToLocalDate(null)).isNull();
        assertThat(mapper.mapToZonedDateTime(null)).isNull();
        assertThat(mapper.map((ZonedDateTime) null)).isNull();
        assertThat(mapper.map((LocalDateTime) null)).isNull();
        assertThat(mapper.map((List<String>) null)).isNull();
        assertThat(mapper.map((LocalDate) null)).isNull();
        assertThat(mapper.map((String) null)).isNull();
        assertThat(mapper.mapInstantToZoned(null)).isNull();
        assertThat(mapper.mapZonedToInstant(null)).isNull();
    }
}
