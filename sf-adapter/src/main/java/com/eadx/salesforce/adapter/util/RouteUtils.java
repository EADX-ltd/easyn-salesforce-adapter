package com.eadx.salesforce.adapter.util;

public final class RouteUtils {

    private RouteUtils() {
    }

    public static final String SALESFORCE_ID_HEADER = "salesforceId";

    public static final String SOBJECT_QUERY_HEADER = "sObjectQuery";
    public static final String IS_SINGLE_QUERY_HEADER = "isSingleQuery";
    public static final String HAS_NEXT_RECORDS_URL_PROPERTY = "hasNextRecordsUrl";
    public static final String IS_NEXT_RECORDS_URL_PROPERTY = "isNextRecordsUrl";
    public static final String NEXT_RECORDS_URL = "nextRecordsUrl";
    public static final String ROUTE_BUILDER_CONTEXT = "routeBuilderContext";

    public static final String INITIAL_LOAD_ROUTE_ID = "InitialLoadRoute";
    public static final String WATERMARK_ROUTE_ID = "WatermarkQueryRoute";
    public static final String QUERY_BY_SALESFORCE_ID_ROUTE_ID = "QueryById";
    public static final String QUERY_BY_SALESFORCE_ID = "QueryBySalesforceId";
    public static final String WATERMARK_ROUTE = "WatermarkRoute";
    public static final String START_ROUTE_INIT_ALL_WITH_WATERMARK = "StartRouteInitAllEntities";
    public static final String QUERY_JOB_ID = "jobId";
    public static final String LIST_OF_SOBJECT_FIELD_NAMES = "listOfFieldNames";

    public static final String BULK_QUERY_ROUTE = "bulkQueryRoute";



}
