package com.eadx.salesforce.kafka.watermark;

import java.time.OffsetDateTime;

public final class WatermarkConstants {

    private WatermarkConstants() {
    }

    public static final String INITIAL_WATERMARK_STRING = "1024-01-24T07:47:11.033Z";
    public static final OffsetDateTime INITIAL_WATERMARK = OffsetDateTime.parse(INITIAL_WATERMARK_STRING);
}
