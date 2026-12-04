# Observability: Log Analytics + workspace-based Application Insights,
# an action group that emails the team, and the alert rules from the design doc.

variable "name" { type = string }
variable "location" { type = string }
variable "resource_group_name" { type = string }
variable "retention_days" {
  type    = number
  default = 30
}
variable "daily_quota_gb" {
  type        = number
  default     = 1
  description = "Hard cap on log ingestion per day: a runaway log loop can't burn the credit"
}
variable "alert_emails" { type = list(string) }
variable "tags" { type = map(string) }

resource "azurerm_log_analytics_workspace" "this" {
  name                = "log-${var.name}"
  location            = var.location
  resource_group_name = var.resource_group_name
  sku                 = "PerGB2018"
  retention_in_days   = var.retention_days
  daily_quota_gb      = var.daily_quota_gb
  tags                = var.tags
}

resource "azurerm_application_insights" "this" {
  name                = "appi-${var.name}"
  location            = var.location
  resource_group_name = var.resource_group_name
  workspace_id        = azurerm_log_analytics_workspace.this.id
  application_type    = "web"
  tags                = var.tags
}

resource "azurerm_monitor_action_group" "team" {
  name                = "ag-${var.name}"
  resource_group_name = var.resource_group_name
  short_name          = "pulseteam"
  tags                = var.tags

  dynamic "email_receiver" {
    for_each = var.alert_emails
    content {
      name                    = "email-${email_receiver.key}"
      email_address           = email_receiver.value
      use_common_alert_schema = true
    }
  }
}

# The safety SLO: p99 end-to-end alert latency (reading -> dashboard) over 800 ms
# for 5 minutes pages the team BEFORE the 1-second promise is broken.
resource "azurerm_monitor_scheduled_query_rules_alert_v2" "latency" {
  name                 = "alert-${var.name}-p99-latency"
  resource_group_name  = var.resource_group_name
  location             = var.location
  scopes               = [azurerm_application_insights.this.id]
  severity             = 1
  evaluation_frequency = "PT5M"
  window_duration      = "PT5M"
  description          = "p99 reading-to-dashboard alert latency above 800 ms"
  tags                 = var.tags

  criteria {
    query                   = <<-KQL
      traces
      | where message startswith "ALERT_DELIVERED"
      | extend ms = toint(extract(@"latencyMs=(-?\d+)", 1, message))
      | where ms >= 0
      | summarize p99 = percentile(ms, 99)
    KQL
    time_aggregation_method = "Maximum"
    metric_measure_column   = "p99"
    operator                = "GreaterThan"
    threshold               = 800

    failing_periods {
      minimum_failing_periods_to_trigger_alert = 1
      number_of_evaluation_periods             = 1
    }
  }

  action {
    action_groups = [azurerm_monitor_action_group.team.id]
  }
}

output "workspace_id" { value = azurerm_log_analytics_workspace.this.id }
output "appinsights_id" { value = azurerm_application_insights.this.id }
output "appinsights_connection_string" {
  value     = azurerm_application_insights.this.connection_string
  sensitive = true
}
output "action_group_id" { value = azurerm_monitor_action_group.team.id }
