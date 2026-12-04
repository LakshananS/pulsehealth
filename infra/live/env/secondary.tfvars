# Secondary (DR) region: same modules, warm standby, reuses the primary's global Cosmos DB account.

env      = "prod"
role     = "secondary"
location = "southindia" # CHANGE if not allowed for your subscription

address_space = "10.20.0.0/16" # must not overlap the primary VNet

private_endpoints_enabled = true
cmk_enabled               = true
servicebus_sku            = "Standard"
acr_sku                   = "Basic"
redis_sku                 = "Balanced_B0"
redis_high_availability   = false
lock_immutability         = false

processor_min_replicas = 1     # warm standby: one replica until failover
simulator_enabled      = false # gateways fail over via the Event Hubs alias

# From `tofu output` of the PRIMARY stack:
shared_cosmos_account_id = "" # CHANGE
shared_cosmos_endpoint   = "" # CHANGE

allowed_ip_ranges = ["203.0.113.10"]              # CHANGE
alert_emails      = ["team-member-1@example.com"] # CHANGE
budget_amount     = 50
budget_start_date = "2026-12-01T00:00:00Z" # CHANGE

github_repository       = "" # the primary stack already created the GitHub identity
enable_hipaa_initiative = false

image_tag = ""
