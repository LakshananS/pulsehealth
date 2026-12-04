# One user-assigned managed identity per service (least privilege: each gets only
# the roles it needs), plus one for GitHub Actions using OIDC federation:
# GitHub proves who it is with a short-lived token, so no client secret exists anywhere.

variable "name" { type = string }
variable "location" { type = string }
variable "resource_group_name" { type = string }
variable "services" { type = list(string) }
variable "github_repository" {
  type        = string
  description = "owner/repo, for the OIDC trust. Empty = skip the GitHub identity."
}
variable "tags" { type = map(string) }

resource "azurerm_user_assigned_identity" "svc" {
  for_each            = toset(var.services)
  name                = "id-${var.name}-${each.key}"
  location            = var.location
  resource_group_name = var.resource_group_name
  tags                = var.tags
}

resource "azurerm_user_assigned_identity" "github" {
  count               = var.github_repository == "" ? 0 : 1
  name                = "id-${var.name}-github"
  location            = var.location
  resource_group_name = var.resource_group_name
  tags                = var.tags
}

# Trust tokens from: pushes to main, and jobs in the "production" environment
resource "azurerm_federated_identity_credential" "github" {
  for_each = var.github_repository == "" ? {} : {
    main       = "repo:${var.github_repository}:ref:refs/heads/main"
    production = "repo:${var.github_repository}:environment:production"
    pr         = "repo:${var.github_repository}:pull_request"
  }
  name                = "github-${each.key}"
  resource_group_name = var.resource_group_name
  parent_id           = azurerm_user_assigned_identity.github[0].id
  audience            = ["api://AzureADTokenExchange"]
  issuer              = "https://token.actions.githubusercontent.com"
  subject             = each.value
}

output "ids" { value = { for k, v in azurerm_user_assigned_identity.svc : k => v.id } }
output "client_ids" { value = { for k, v in azurerm_user_assigned_identity.svc : k => v.client_id } }
output "principal_ids" { value = { for k, v in azurerm_user_assigned_identity.svc : k => v.principal_id } }
output "github_client_id" { value = try(azurerm_user_assigned_identity.github[0].client_id, "") }
output "github_principal_id" { value = try(azurerm_user_assigned_identity.github[0].principal_id, "") }
