package com.eadx.salesforce.adapter.testsupport;

import com.eadx.salesforce.adapter.routes.base.RouteBuilderContext;
import com.eadx.context.ModelContext;
import com.eadx.mapper.base.AvroDtoMapper;
import com.eadx.mappers.AccountMapper;
import org.apache.avro.specific.SpecificRecordBase;
import org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase;
import org.mapstruct.factory.Mappers;

/**
 * Hand-written equivalent of the generated {@code AccountRouteBuilderContext}, without the
 * Spring/Kafka Streams wiring. Used by the phase 0 characterization tests.
 */
public class TestRouteBuilderContext implements RouteBuilderContext {

    public static final String ACCOUNT_RAW_TOPIC = "account.raw.v1";

    private final ModelContext modelContext;
    private final AvroDtoMapper<? extends SpecificRecordBase, ? extends AbstractDescribedSObjectBase> mapper;
    private final String kafkaTopic;

    public TestRouteBuilderContext(ModelContext modelContext,
                                   AvroDtoMapper<? extends SpecificRecordBase, ? extends AbstractDescribedSObjectBase> mapper,
                                   String kafkaTopic) {
        this.modelContext = modelContext;
        this.mapper = mapper;
        this.kafkaTopic = kafkaTopic;
    }

    public static TestRouteBuilderContext account() {
        return new TestRouteBuilderContext(ModelContext.ACCOUNT, Mappers.getMapper(AccountMapper.class), ACCOUNT_RAW_TOPIC);
    }

    @Override
    public AvroDtoMapper<? extends SpecificRecordBase, ? extends AbstractDescribedSObjectBase> getMapper() {
        return mapper;
    }

    @Override
    public String getKafkaTopic() {
        return kafkaTopic;
    }

    @Override
    public ModelContext getModelContext() {
        return modelContext;
    }
}
