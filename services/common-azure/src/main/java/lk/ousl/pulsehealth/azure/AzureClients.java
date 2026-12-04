package lk.ousl.pulsehealth.azure;

import com.azure.core.credential.TokenCredential;
import com.azure.cosmos.CosmosClient;
import com.azure.cosmos.CosmosClientBuilder;
import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.messaging.servicebus.ServiceBusClientBuilder;
import com.azure.messaging.servicebus.ServiceBusErrorContext;
import com.azure.messaging.servicebus.ServiceBusProcessorClient;
import com.azure.messaging.servicebus.ServiceBusReceivedMessageContext;
import com.azure.messaging.servicebus.ServiceBusSenderClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClientBuilder;

import java.util.function.Consumer;

/**
 * One rule for every Azure client in the project:
 *
 *   connection string given  -> local emulator (well-known dev keys)
 *   connection string empty  -> real Azure: endpoint + managed identity
 *
 * DefaultAzureCredential tries, in order: environment, workload/managed identity
 * (it reads AZURE_CLIENT_ID to pick our user-assigned identity), then your
 * `az login`. So the same code runs on a laptop and in Container Apps, and no
 * key or password is ever stored for Azure.
 */
public final class AzureClients {

    private static volatile TokenCredential credential;

    private AzureClients() {
    }

    public static TokenCredential credential() {
        if (credential == null) {
            synchronized (AzureClients.class) {
                if (credential == null) {
                    credential = new DefaultAzureCredentialBuilder().build();
                }
            }
        }
        return credential;
    }

    public static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    // ---------- Service Bus ----------

    private static ServiceBusClientBuilder serviceBus(String connectionString, String namespace) {
        ServiceBusClientBuilder b = new ServiceBusClientBuilder();
        if (hasText(connectionString)) {
            return b.connectionString(connectionString);
        }
        return b.fullyQualifiedNamespace(namespace).credential(credential());
    }

    public static ServiceBusSenderClient topicSender(String connectionString, String namespace, String topic) {
        return serviceBus(connectionString, namespace).sender().topicName(topic).buildClient();
    }

    public static ServiceBusSenderClient queueSender(String connectionString, String namespace, String queue) {
        return serviceBus(connectionString, namespace).sender().queueName(queue).buildClient();
    }

    public static ServiceBusProcessorClient subscriptionProcessor(
            String connectionString, String namespace, String topic, String subscription,
            Consumer<ServiceBusReceivedMessageContext> onMessage, Consumer<ServiceBusErrorContext> onError) {
        return serviceBus(connectionString, namespace).processor()
                .topicName(topic)
                .subscriptionName(subscription)
                .processMessage(onMessage)
                .processError(onError)
                .buildProcessorClient();
    }

    // ---------- Cosmos DB ----------

    /**
     * @param key emulator key locally; empty in Azure (data-plane RBAC via managed identity)
     */
    public static CosmosClient cosmos(String endpoint, String key) {
        CosmosClientBuilder b = new CosmosClientBuilder()
                .endpoint(endpoint)
                .contentResponseOnWriteEnabled(false); // don't echo documents back: less latency and RU
        if (hasText(key)) {
            // Local emulator: gateway mode, single region
            b.key(key).gatewayMode().endpointDiscoveryEnabled(false);
        } else {
            b.credential(credential());
        }
        return b.buildClient();
    }

    // ---------- Blob Storage ----------

    /**
     * @param connectionString Azurite locally; empty in Azure
     * @param accountUrl       https://{account}.blob.core.windows.net in Azure
     * @param createIfMissing  true only locally; in Azure OpenTofu creates containers
     */
    public static BlobContainerClient blobContainer(String connectionString, String accountUrl,
                                                    String container, boolean createIfMissing) {
        BlobServiceClientBuilder b = new BlobServiceClientBuilder();
        if (hasText(connectionString)) {
            b.connectionString(connectionString);
        } else {
            b.endpoint(accountUrl).credential(credential());
        }
        BlobContainerClient c = b.buildClient().getBlobContainerClient(container);
        if (createIfMissing) {
            c.createIfNotExists();
        }
        return c;
    }
}
