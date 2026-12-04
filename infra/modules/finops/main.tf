# FinOps guardrails:
#   1. Budget with actual + forecast alerts, emailed to the whole team
#   2. Tag policy: AUDIT resources missing a cost tag. Not DENY, on purpose:
#      Azure creates some resources itself (private endpoint NICs, the Container Apps
#      managed resource group) without our tags, and Deny would break those deployments.
#   3. HIPAA HITRUST regulatory-compliance initiative (Defender for Cloud dashboard)

variable "name" { type = string }
variable "location" { type = string }
variable "resource_group_id" { type = string }
variable "subscription_id" { type = string }
variable "budget_amount" { type = number }
variable "budget_start_date" {
  type        = string
  description = "First day of a month, e.g. 2026-12-01T00:00:00Z"
}
variable "alert_emails" { type = list(string) }
variable "required_tags" { type = list(string) }
variable "enable_hipaa_initiative" { type = bool }
variable "hipaa_initiative_id" {
  type        = string
  default     = "/providers/Microsoft.Authorization/policySetDefinitions/a169a624-5599-4385-a696-c8d643089fab"
  description = "Built-in 'HITRUST/HIPAA' initiative. Verify in Portal > Policy > Definitions if the assignment fails."
}

resource "azurerm_consumption_budget_resource_group" "this" {
  name              = "budget-${var.name}"
  resource_group_id = var.resource_group_id
  amount            = var.budget_amount
  time_grain        = "Monthly"

  time_period {
    start_date = var.budget_start_date
  }

  dynamic "notification" {
    for_each = { "50" = "Actual", "80" = "Actual", "100" = "Actual", "90" = "Forecasted" }
    content {
      enabled        = true
      threshold      = tonumber(notification.key)
      operator       = "GreaterThan"
      threshold_type = notification.value
      contact_emails = var.alert_emails
    }
  }
}

resource "azurerm_policy_definition" "audit_tag" {
  name         = "audit-missing-tag-${var.name}"
  policy_type  = "Custom"
  mode         = "Indexed"
  display_name = "Audit resources missing a required cost tag (${var.name})"

  parameters = jsonencode({
    tagName = { type = "String", metadata = { displayName = "Tag name" } }
  })

  policy_rule = jsonencode({
    "if" = {
      "field"  = "[concat('tags[', parameters('tagName'), ']')]"
      "exists" = "false"
    }
    "then" = { "effect" = "audit" }
  })
}

resource "azurerm_resource_group_policy_assignment" "tags" {
  for_each             = toset(var.required_tags)
  name                 = "audit-tag-${each.key}"
  resource_group_id    = var.resource_group_id
  policy_definition_id = azurerm_policy_definition.audit_tag.id
  parameters           = jsonencode({ tagName = { value = each.key } })
}

resource "azurerm_subscription_policy_assignment" "hipaa" {
  count                = var.enable_hipaa_initiative ? 1 : 0
  name                 = "hipaa-hitrust-${var.name}"
  subscription_id      = "/subscriptions/${var.subscription_id}"
  policy_definition_id = var.hipaa_initiative_id
  location             = var.location
  display_name         = "HIPAA HITRUST compliance view (${var.name})"

  identity {
    type = "SystemAssigned" # some policies in the set can remediate, which needs an identity
  }
}
