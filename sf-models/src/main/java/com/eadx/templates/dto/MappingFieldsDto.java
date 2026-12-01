package com.eadx.templates.dto;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class MappingFieldsDto {

    private String dtoName;
    private String avroName;

}
