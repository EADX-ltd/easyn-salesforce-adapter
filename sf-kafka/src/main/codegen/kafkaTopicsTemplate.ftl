<#list dataModel.dataModels as dataModel>
    docker exec -it kafka kafka-topics --create --bootstrap-server localhost:9092 --replication-factor 1 --partitions 1 --topic ${dataModel.objectNameCamelCase}.raw.v1
</#list>
docker exec -it kafka kafka-topics --create   --topic salesforce.watermarks --bootstrap-server localhost:9092 --config cleanup.policy=compact --config min.cleanable.dirty.ratio=0.01 --config segment.ms=1000