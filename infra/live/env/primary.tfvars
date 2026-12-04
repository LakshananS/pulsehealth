# Primary region: full production design.
# Check every value marked CHANGE before the first apply.

env      = "prod"
role     = "primary"
location = "centralindia" # CHANGE if your student subscription doesn't allow it

# Second Cosmos DB region (automatic failover). Doubles Cosmos cost: set "" to save credit.
cosmos_secondary_location = "southindia"

address_space = "10.10.0.0/16"

# Full design toggles
private_endpoints_enabled = true
cmk_enabled               = true
zone_redundant            = false      # true needs region support and costs more
servicebus_sku            = "Standard" # "Premium" only for a short screenshot window: very expensive
acr_sku                   = "Basic"    # "Premium" adds an ACR private endpoint (~daily cost)
redis_sku                 = "Balanced_B0"
redis_high_availability   = false # true = 2 nodes (production); false halves the demo cost
lock_immutability         = false # NEVER true on a student subscription

processor_min_replicas = 2
simulator_enabled      = true
simulator_devices      = 200

allowed_ip_ranges = ["203.0.113.10"]              # CHANGE: your public IP (curl ifconfig.me), for laptop simulator + tofu
alert_emails      = ["team-member-1@example.com"] # CHANGE: all five of you
budget_amount     = 100
budget_start_date = "2026-12-01T00:00:00Z" # CHANGE: first day of the current month

github_repository = "your-org/pulsehealth" # CHANGE, or "" to skip GitHub OIDC

# Dashboard sign-in (see docs/AZURE-DEPLOY.md, step 6). Empty = open dashboard (demo only).
auth_client_id = ""

# Filled in after the secondary stack exists (step 9 of docs/AZURE-DEPLOY.md):
dr_partner_eventhub_namespace_id = ""

# Set after CI has pushed images (empty = placeholder image on first apply)
image_tag = ""
