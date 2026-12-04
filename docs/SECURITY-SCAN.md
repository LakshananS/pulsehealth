# IaC security scan results (Checkov) and how each finding is handled

Scan: `checkov -d infra --framework terraform`, run while writing this repo.
Result after hardening: **90 passed, 33 flagged**. Every flag falls into one of four groups below.
Re-run it yourself (`pip install checkov`) and put the summary in the report.

Hardening added because of the scan: NSGs on both subnets (HTTPS-only ingress), diagnostic
logs for blob access, Key Vault and Service Bus, and `access_key_metadata_writes_enabled = false`
on Cosmos DB.

## 1. False positives: the setting is variable-driven

Checkov reads literal values and can't evaluate expressions like `!var.private`. With
`private_endpoints_enabled = true` (our primary.tfvars) these ARE compliant:

| Check | Resource | Actual behaviour |
| --- | --- | --- |
| CKV_AZURE_59, CKV2_AZURE_33 | storage account | public access disabled + blob private endpoint when private = true |
| CKV_AZURE_101, CKV_AZURE_99 | Cosmos DB | public access disabled + Sql private endpoint |
| CKV_AZURE_189, CKV2_AZURE_32 | Key Vault | default-deny network ACL + vault private endpoint |
| CKV2_AZURE_1 | storage | customer-managed key via `azurerm_storage_account_customer_managed_key` |

## 2. Accepted by design (documented trade-off)

| Check | Why we accept it |
| --- | --- |
| CKV_AZURE_204 Service Bus public access | Private endpoint needs Premium (more than the whole credit per month). Local auth is disabled, so only Entra identities with RBAC roles can connect. Set `servicebus_sku = "Premium"` briefly to demonstrate. |
| CKV_AZURE_206 replication (state account) | Bootstrap state account is LRS; it has blob versioning for recovery. |
| CKV_AZURE_33 queue logging | We use no storage queues. |
| CKV2_AZURE_21 blob read logging | Enabled via `azurerm_monitor_diagnostic_setting.blob` (StorageRead/Write/Delete); Checkov looks for the legacy logging block. |
| CKV_AZURE_112 HSM-backed key | Needs Key Vault Premium/Managed HSM. RSA 3072 software key with yearly rotation for the demo. |
| CKV_AZURE_40 key expiry date | The rotation policy (`expire_after = P1Y`, auto-rotate 30 days before) covers this. |

## 3. Premium-only registry features (Basic ACR in the demo)

CKV_AZURE_139 (private registry), 163/166 (scan/quarantine), 164 (signed images), 165 (geo-replication),
167 (retention), 233 (zone redundancy), 237 (dedicated data endpoints).
Mitigation in our design: Trivy scans every image in CI **before** push, admin user disabled,
pulls only by managed identity. `acr_sku = "Premium"` enables the private endpoint automatically.

## 4. Service Bus encryption extras (Premium-only)

CKV_AZURE_199 (double encryption), 201 (customer-managed key), 202 (managed identity on the namespace).
Messages are encrypted at rest by default and live at most 1 hour (alerts) / 7 days (invalid readings).
