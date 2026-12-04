# Values for GitHub repository variables, the demo, and the secondary stack.

output "resource_group" { value = azurerm_resource_group.this.name }
output "name_prefix" { value = local.name }
output "acr_name" { value = module.registry.name }
output "acr_login_server" { value = module.registry.login_server }

output "github_vars" {
  description = "Paste into GitHub: Settings -> Secrets and variables -> Actions -> Variables"
  value = {
    AZURE_CLIENT_ID       = module.identity.github_client_id
    AZURE_TENANT_ID       = data.azurerm_client_config.current.tenant_id
    AZURE_SUBSCRIPTION_ID = data.azurerm_client_config.current.subscription_id
    ACR_NAME              = module.registry.name
    RESOURCE_GROUP        = azurerm_resource_group.this.name
    NAME_PREFIX           = local.name
  }
}

output "dashboard_url" { value = "https://${module.container_apps.fqdns["alert-service"]}" }
output "processor_api_url" { value = "https://${module.container_apps.fqdns["vitals-processor"]}" }

output "eventhubs_namespace_id" { value = module.eventhubs.namespace_id }
output "eventhubs_namespace_fqdn" { value = module.eventhubs.namespace_fqdn }
output "eventhubs_alias_fqdn" { value = module.eventhubs.alias_fqdn }
output "cosmos_account_id" { value = local.cosmos_account_id }
output "cosmos_endpoint" { value = local.cosmos_endpoint }
output "storage_account" { value = module.storage.name }
output "redis_host" { value = module.redis.host }
output "appinsights_id" { value = module.monitoring.appinsights_id }
