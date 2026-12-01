package com.eadx.mappers;

<#--<#list mapperTemplateData.imports as import>-->
<#--import ${import};-->
<#--</#list>-->
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import com.eadx.mapper.base.AvroDtoMapper;

import java.time.*;
import java.util.ArrayList;
import java.util.List;
import org.mapstruct.MappingTarget;

@Mapper
public interface ${mapperTemplateData.dtoName}Mapper extends AvroDtoMapper<${mapperTemplateData.avroClassName},${mapperTemplateData.dtoClassName}>{

    @Override
    <#list mapperTemplateData.referenceMappingFields as mappingField>
<#--    @Mapping(source = "${mappingField.dtoName}", target = "${mappingField.avroName}", ignore = true)-->
    </#list>
    <#list mapperTemplateData.mappingFields as mappingField>
        @Mapping(source = "${mappingField.dtoName}", target = "${mappingField.avroName}")
    </#list>
    ${mapperTemplateData.avroClassName} dtoToAvro(${mapperTemplateData.dtoClassName} dto);

    @Override
    <#list mapperTemplateData.referenceMappingFields as mappingField>
<#--    @Mapping(source = "${mappingField.avroName}", target = "${mappingField.dtoName}", ignore = true)-->
    </#list>
    <#list mapperTemplateData.mappingFields as mappingField>
        @Mapping(source = "${mappingField.avroName}", target = "${mappingField.dtoName}")
    </#list>
    ${mapperTemplateData.dtoClassName} avroToDto(${mapperTemplateData.avroClassName} avro);

    @Override
    <#list mapperTemplateData.referenceMappingFields as mappingField>
<#--        @Mapping(source = "${mappingField.avroName}", target = "${mappingField.avroName}", ignore = true)-->
    </#list>
    ${mapperTemplateData.avroClassName} cloneAvro(${mapperTemplateData.avroClassName} in);

    @Override
    <#list mapperTemplateData.referenceMappingFields as mappingField>
        @Mapping(source = "${mappingField.dtoName}", target = "${mappingField.dtoName}", ignore = true)
    </#list>
    ${mapperTemplateData.dtoClassName} cloneDto(${mapperTemplateData.dtoClassName} in);

    @Override
    <#list mapperTemplateData.referenceMappingFields as mappingField>
<#--        @Mapping(source = "${mappingField.avroName}", target = "${mappingField.avroName}", ignore = true)-->
    </#list>
    void copyAvro(@MappingTarget ${mapperTemplateData.avroClassName} target, ${mapperTemplateData.avroClassName} source);

    @Override
    <#list mapperTemplateData.referenceMappingFields as mappingField>
        @Mapping(source = "${mappingField.dtoName}", target = "${mappingField.dtoName}", ignore = true)
    </#list>
    void copyDto(@MappingTarget ${mapperTemplateData.dtoClassName} target, ${mapperTemplateData.dtoClassName} source);

    @Override
    <#list mapperTemplateData.referenceMappingFields as mappingField>
<#--        @Mapping(source = "${mappingField.avroName}", target = "${mappingField.avroName}", ignore = true)-->
    </#list>
    void patchAvro(@MappingTarget ${mapperTemplateData.avroClassName} target, ${mapperTemplateData.avroClassName} source);

    @Override
    <#list mapperTemplateData.referenceMappingFields as mappingField>
        @Mapping(source = "${mappingField.dtoName}", target = "${mappingField.dtoName}", ignore = true)
    </#list>
    void patchDto(@MappingTarget ${mapperTemplateData.dtoClassName} target, ${mapperTemplateData.dtoClassName} source);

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

    default String mapCharSequenceToString(CharSequence charSequence) {
         return charSequence != null ? charSequence.toString() : null;
    }

    default CharSequence mapStringToCharSequence(String string) {
         return string;
    }

    default Instant mapLongToInstant(Long value) {
         if (value == null) {
            return null;
         }
         return Instant.ofEpochMilli(value);
    }

    default List<Integer> mapLongToIntegerListForDate(Long value) {
         if (value == null) {
            return null;
         }
         LocalDate date = Instant.ofEpochMilli(value)
             .atZone(ZoneId.systemDefault()) // Or ZoneOffset.UTC if appropriate
             .toLocalDate();
         List<Integer> result = new ArrayList<>();
         result.add(date.getYear());
         result.add(date.getMonthValue());
         result.add(date.getDayOfMonth());
         return result;
    }

    default String mapListOfCharSequenceToString(List<CharSequence> list) {
         if (list == null || list.isEmpty()) {
             return null;
         }
         return list.get(0).toString();
    }

     default Long map(Instant instant) {
        return instant == null ? null : instant.toEpochMilli();
    }

    // Use @Named so you can select it with qualifiedByName
    @Named("slaDateToEpochMillis")
    default Long slaDateToEpochMillis(List<Integer> dateParts) {
        if (dateParts == null || dateParts.size() < 3) {
            return null;
        }
        // assume [year, month, day]
        LocalDate ld = LocalDate.of(dateParts.get(0), dateParts.get(1), dateParts.get(2));
        return ld.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    default Long mapListOfIntsToLong(List<Integer> parts) {
        if (parts == null || parts.size() < 3) {
            return null;
        }
        LocalDate date = LocalDate.of(parts.get(0), parts.get(1), parts.get(2));
        return date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

}