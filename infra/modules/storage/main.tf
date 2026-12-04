# Cold / archive tier + checkpoints.
#
# Replication is GRS, not GZRS, on purpose: the ARCHIVE access tier is only
# supported on LRS, GRS and RA-GRS accounts. We trade zone redundancy in the
# primary region for the cheapest 7-year storage plus a copy in the paired region.

variable "name" { type = string } # 3-24 lowercase letters/digits, globally unique
variable "location" { type = string }
variable "resource_group_name" { type = string }
variable "replication" {
  type    = string
  default = "GRS"
}
variable "private" { type = bool }
variable "allowed_ip_ranges" {
  type        = list(string)
  description = "Your IP, so you can list archive files for evidence (apps use the private endpoint)"
}
variable "retention_days" {
  type        = number
  default     = 2555 # 7 years
  description = "WORM retention for audit + raw telemetry"
}
variable "lock_immutability" {
  type        = bool
  default     = false
  description = "LOCKED = irreversible: the account can't be deleted until every blob expires. Production only."
}
variable "cmk" {
  type = object({
    enabled      = bool
    key_vault_id = string
    key_name     = string
    identity_id  = string
  })
}
variable "tags" { type = map(string) }

resource "azurerm_storage_account" "this" {
  name                            = var.name
  resource_group_name             = var.resource_group_name
  location                        = var.location
  account_tier                    = "Standard"
  account_kind                    = "StorageV2"
  account_replication_type        = var.replication
  min_tls_version                 = "TLS1_2"
  https_traffic_only_enabled      = true
  allow_nested_items_to_be_public = false
  shared_access_key_enabled       = false # Entra ID only
  default_to_oauth_authentication = true
  public_network_access_enabled   = true # "selected networks": see network_rules
  tags                            = var.tags

  network_rules {
    default_action = var.private ? "Deny" : "Allow"
    ip_rules       = var.allowed_ip_ranges
    bypass         = ["AzureServices"]
  }

  blob_properties {
    delete_retention_policy {
      days = 7
    }
    container_delete_retention_policy {
      days = 7
    }
  }

  dynamic "identity" {
    for_each = var.cmk.enabled ? [1] : []
    content {
      type         = "UserAssigned"
      identity_ids = [var.cmk.identity_id]
    }
  }

  lifecycle {
    ignore_changes = [customer_managed_key] # managed by the resource below
  }
}

# Encrypt at rest with OUR key in Key Vault (customer-managed key) instead of Microsoft's
resource "azurerm_storage_account_customer_managed_key" "this" {
  count                     = var.cmk.enabled ? 1 : 0
  storage_account_id        = azurerm_storage_account.this.id
  key_vault_id              = var.cmk.key_vault_id
  key_name                  = var.cmk.key_name
  user_assigned_identity_id = var.cmk.identity_id
}

resource "azurerm_storage_container" "c" {
  for_each              = toset(["checkpoints", "archiver-checkpoints", "telemetry-raw", "audit"])
  name                  = each.key
  storage_account_id    = azurerm_storage_account.this.id
  container_access_type = "private"
}

# Write-once-read-many: nobody, not even an admin, can change or delete these blobs early
resource "azurerm_storage_container_immutability_policy" "worm" {
  for_each                              = toset(["telemetry-raw", "audit"])
  storage_container_resource_manager_id = azurerm_storage_container.c[each.key].id
  immutability_period_in_days           = var.retention_days
  protected_append_writes_enabled       = false
  locked                                = var.lock_immutability
}

# Hot -> Cool -> Cold -> Archive -> delete, automatically by age
resource "azurerm_storage_management_policy" "tiering" {
  storage_account_id = azurerm_storage_account.this.id

  rule {
    name    = "archive-7-years"
    enabled = true
    filters {
      prefix_match = ["telemetry-raw/", "audit/"]
      blob_types   = ["blockBlob"]
    }
    actions {
      base_blob {
        tier_to_cool_after_days_since_modification_greater_than    = 30
        tier_to_cold_after_days_since_modification_greater_than    = 90
        tier_to_archive_after_days_since_modification_greater_than = 180 # Archive has a 180-day minimum charge
        delete_after_days_since_modification_greater_than          = var.retention_days + 1
      }
    }
  }
}

output "id" { value = azurerm_storage_account.this.id }
output "name" { value = azurerm_storage_account.this.name }
output "blob_endpoint" { value = azurerm_storage_account.this.primary_blob_endpoint }
output "container_ids" { value = { for k, v in azurerm_storage_container.c : k => v.id } }
