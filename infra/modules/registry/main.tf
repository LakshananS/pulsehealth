# Private container registry. Admin user disabled: apps pull with their managed
# identity (AcrPull), GitHub pushes with its OIDC identity (AcrPush).
# Premium is required for a private endpoint.

variable "name" { type = string } # alphanumeric, globally unique
variable "location" { type = string }
variable "resource_group_name" { type = string }
variable "sku" {
  type    = string
  default = "Basic"
}
variable "tags" { type = map(string) }

resource "azurerm_container_registry" "this" {
  name                = var.name
  resource_group_name = var.resource_group_name
  location            = var.location
  sku                 = var.sku
  admin_enabled       = false
  tags                = var.tags
}

output "id" { value = azurerm_container_registry.this.id }
output "name" { value = azurerm_container_registry.this.name }
output "login_server" { value = azurerm_container_registry.this.login_server }
output "premium" { value = var.sku == "Premium" }
