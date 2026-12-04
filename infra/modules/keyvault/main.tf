# Key Vault: customer-managed encryption keys (and any third-party API key).
# RBAC authorization (no legacy access policies), purge protection on.

variable "name" { type = string } # 3-24 chars, globally unique
variable "location" { type = string }
variable "resource_group_name" { type = string }
variable "tenant_id" { type = string }
variable "deployer_object_id" { type = string }
variable "network_default_action" {
  type        = string
  default     = "Deny"
  description = "Deny = only allowed IPs + private endpoint. Your apply machine's IP must be in allowed_ip_ranges."
}
variable "allowed_ip_ranges" { type = list(string) }
variable "create_storage_key" { type = bool }
variable "tags" { type = map(string) }

resource "azurerm_key_vault" "this" {
  name                       = var.name
  location                   = var.location
  resource_group_name        = var.resource_group_name
  tenant_id                  = var.tenant_id
  sku_name                   = "standard"
  enable_rbac_authorization  = true
  purge_protection_enabled   = true # required for CMK; a deleted key can't vanish for 7 days
  soft_delete_retention_days = 7
  tags                       = var.tags

  network_acls {
    default_action = var.network_default_action
    bypass         = "AzureServices"
    ip_rules       = var.allowed_ip_ranges
  }
}

# Whoever runs `tofu apply` needs to create keys
resource "azurerm_role_assignment" "deployer" {
  scope                = azurerm_key_vault.this.id
  role_definition_name = "Key Vault Crypto Officer"
  principal_id         = var.deployer_object_id
}

resource "azurerm_key_vault_key" "storage" {
  count        = var.create_storage_key ? 1 : 0
  name         = "storage-cmk"
  key_vault_id = azurerm_key_vault.this.id
  key_type     = "RSA"
  key_size     = 3072
  key_opts     = ["wrapKey", "unwrapKey"]

  rotation_policy {
    expire_after         = "P1Y"
    notify_before_expiry = "P29D"
    automatic {
      time_before_expiry = "P30D"
    }
  }

  depends_on = [azurerm_role_assignment.deployer]
}

output "id" { value = azurerm_key_vault.this.id }
output "uri" { value = azurerm_key_vault.this.vault_uri }
output "storage_key_name" { value = try(azurerm_key_vault_key.storage[0].name, "") }
