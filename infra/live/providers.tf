provider "azurerm" {
  subscription_id     = var.subscription_id # or ARM_SUBSCRIPTION_ID
  storage_use_azuread = true                # storage accounts have shared keys disabled

  features {
    key_vault {
      purge_soft_delete_on_destroy    = false # purge protection is on anyway
      recover_soft_deleted_key_vaults = true
    }
    resource_group {
      # Azure adds resources we don't manage (e.g. smart detector alert rules); allow destroy anyway
      prevent_deletion_if_contains_resources = false
    }
  }
}

provider "azapi" {
  subscription_id = var.subscription_id
}
