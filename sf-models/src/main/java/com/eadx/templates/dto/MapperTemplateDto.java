package com.eadx.templates.dto;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Builder
@Getter
public class MapperTemplateDto {

    private String dtoName;
    private String avroClassName;
    private String dtoClassName;
    private List<String> imports;
    private List<MappingFieldsDto> mappingFields;
    private List<MappingFieldsDto> referenceMappingFields;

}
