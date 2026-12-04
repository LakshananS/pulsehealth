# Alert fan-out. Standard is enough for the logic; Premium is required only for
# private endpoints (and costs far more than a student credit per month).

variable "name" { type = string }
variable "location" { type = string }
variable "resource_group_name" { type = string }
variable "sku" {
  type    = string
  default = "Standard"
  validation {
    condition     = contains(["Standard", "Premium"], var.sku)
    error_message = "sku must be Standard or Premium."
  }
}
variable "private" {
  type        = bool
  description = "Disable public access (only possible with Premium + private endpoint)"
}
variable "tags" { type = map(string) }

locals {
  premium = var.sku == "Premium"
}

resource "azurerm_servicebus_namespace" "this" {
  name                          = "sbns-${var.name}"
  location                      = var.location
  resource_group_name           = var.resource_group_name
  sku                           = var.sku
  capacity                      = local.premium ? 1 : 0
  premium_messaging_partitions  = local.premium ? 1 : 0
  local_auth_enabled            = false
  minimum_tls_version           = "1.2"
  public_network_access_enabled = !(local.premium && var.private)
  tags                          = var.tags
}

resource "azurerm_servicebus_topic" "alerts" {
  name                                    = "alerts"
  namespace_id                            = azurerm_servicebus_namespace.this.id
  default_message_ttl                     = "PT1H"
  requires_duplicate_detection            = true # message id = alert id: a resend is dropped
  duplicate_detection_history_time_window = "PT10M"
}

resource "azurerm_servicebus_subscription" "dashboard" {
  name                                 = "dashboard"
  topic_id                             = azurerm_servicebus_topic.alerts.id
  max_delivery_count                   = 5 # then dead-letter (Azure Monitor alert fires)
  lock_duration                        = "PT1M"
  default_message_ttl                  = "PT1H"
  dead_lettering_on_message_expiration = true
}

resource "azurerm_servicebus_queue" "invalid" {
  name                = "telemetry-invalid"
  namespace_id        = azurerm_servicebus_namespace.this.id
  default_message_ttl = "P7D"
  max_delivery_count  = 5
}

output "namespace_id" { value = azurerm_servicebus_namespace.this.id }
output "namespace_fqdn" { value = "${azurerm_servicebus_namespace.this.name}.servicebus.windows.net" }
output "premium" { value = local.premium }
