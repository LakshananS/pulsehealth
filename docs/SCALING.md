# Scaling vitals-processor on Event Hubs lag (KEDA)

The deployed stack scales `vitals-processor` on CPU (60%) with a floor of 2 replicas. That works,
but CPU is an indirect signal. The direct signal is **lag**: how many events are waiting.

```text
lag = last enqueued sequence number - last checkpointed sequence number   (per partition)
```

Container Apps runs KEDA, whose `azure-eventhub` scaler computes exactly that by reading the
checkpoint blobs our binder writes. A rule looks like:

```json
{
  "name": "eventhub-lag",
  "custom": {
    "type": "azure-eventhub",
    "metadata": {
      "eventHubNamespace": "evhns-pulse-prod-ci-xxxxx",
      "eventHubName": "telemetry",
      "consumerGroup": "processor",
      "unprocessedEventThreshold": "500",
      "storageAccountName": "stpulseprodcixxxxx",
      "blobContainer": "checkpoints",
      "checkpointStrategy": "blobMetadata"
    },
    "identity": "<resource id of id-pulse-prod-ci-vitals-processor>"
  }
}
```

Our services have local (key) auth disabled, so the scaler must authenticate with the app's
managed identity (the `identity` field above). Check that your Container Apps API version supports
scale-rule identities, then add the rule in the portal (Container App → Scale) or with
`az containerapp update --scale-rule-*`. Grant nothing new: the identity already has
Event Hubs Data Receiver and Blob Data Contributor on `checkpoints`.

Why max replicas = 16: one replica per partition. More replicas than partitions would sit idle,
because a partition is read by only one consumer in a group at a time.
