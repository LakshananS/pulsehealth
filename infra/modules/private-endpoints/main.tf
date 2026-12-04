# Private endpoints: each data service gets a private IP inside snet-endpoints,
# and a private DNS zone makes its normal hostname resolve to that IP inside the
# VNet. The apps keep using the same hostnames; traffic never leaves Azure's network.

variable "location" { type = string }
variable "resource_group_name" { type = string }
variable "vnet_id" { type = string }
variable "subnet_id" { type = string }
variable "endpoints" {
  type = list(object({
    name        = string # short, static
    resource_id = string
    subresource = string # e.g. blob, Sql, vault, namespace, registry, redisEnterprise
    dns_zone    = string # e.g. privatelink.blob.core.windows.net
  }))
}
variable "tags" { type = map(string) }

locals {
  zones     = toset([for e in var.endpoints : e.dns_zone])
  endpoints = { for e in var.endpoints : e.name => e }
}

resource "azurerm_private_dns_zone" "z" {
  for_each            = local.zones
  name                = each.value
  resource_group_name = var.resource_group_name
  tags                = var.tags
}

resource "azurerm_private_dns_zone_virtual_network_link" "l" {
  for_each              = local.zones
  name                  = "link-${replace(each.value, ".", "-")}"
  resource_group_name   = var.resource_group_name
  private_dns_zone_name = azurerm_private_dns_zone.z[each.value].name
  virtual_network_id    = var.vnet_id
  tags                  = var.tags
}

resource "azurerm_private_endpoint" "pe" {
  for_each            = local.endpoints
  name                = "pe-${each.key}"
  location            = var.location
  resource_group_name = var.resource_group_name
  subnet_id           = var.subnet_id
  tags                = var.tags

  private_service_connection {
    name                           = "psc-${each.key}"
    private_connection_resource_id = each.value.resource_id
    subresource_names              = [each.value.subresource]
    is_manual_connection           = false
  }

  private_dns_zone_group {
    name                 = "default"
    private_dns_zone_ids = [azurerm_private_dns_zone.z[each.value.dns_zone].id]
  }
}

output "endpoint_ids" { value = { for k, v in azurerm_private_endpoint.pe : k => v.id } }
