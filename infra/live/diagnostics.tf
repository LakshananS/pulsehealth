# HIPAA-style access logging: who read, wrote or deleted archive blobs, and who
# touched Key Vault keys, goes to Log Analytics (30-day query window). The 7-year
# legal record of clinical events is the immutable `audit` blob container.

resource "azurerm_monitor_diagnostic_setting" "blob" {
  name                       = "diag-to-law"
  target_resource_id         = "${module.storage.id}/blobServices/default"
  log_analytics_workspace_id = module.monitoring.workspace_id

  enabled_log {
    category = "StorageRead"
  }
  enabled_log {
    category = "StorageWrite"
  }
  enabled_log {
    category = "StorageDelete"
  }
}

resource "azurerm_monitor_diagnostic_setting" "keyvault" {
  name                       = "diag-to-law"
  target_resource_id         = module.keyvault.id
  log_analytics_workspace_id = module.monitoring.workspace_id

  enabled_log {
    category_group = "audit"
  }
}

resource "azurerm_monitor_diagnostic_setting" "servicebus" {
  name                       = "diag-to-law"
  target_resource_id         = module.servicebus.namespace_id
  log_analytics_workspace_id = module.monitoring.workspace_id

  # OperationalLogs exist on every tier (runtime audit logs are Premium-only)
  enabled_log {
    category = "OperationalLogs"
  }
}
