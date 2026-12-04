#!/usr/bin/env bash
# Destroy the Azure demo and PROVE it's gone (screenshot the output for the FinOps section).
#
#   ./scripts/teardown.sh            # secondary, then primary
#   ./scripts/teardown.sh primary    # just one stack
#
# Needs: az login, TF_VAR_state_passphrase, infra/live/backend/<stack>.hcl
set -euo pipefail
cd "$(dirname "$0")/../infra/live"

stacks=("${@:-secondary primary}")
for stack in ${stacks[@]}; do
  [ -f "backend/${stack}.hcl" ] || { echo "skip $stack (no backend/${stack}.hcl)"; continue; }
  echo "=== Destroying $stack ==="
  tofu init -reconfigure -backend-config="backend/${stack}.hcl" >/dev/null
  tofu destroy -auto-approve -var-file="env/${stack}.tfvars"
done

echo
echo "=== Verification: resource groups still tagged project=pulsehealth ==="
left=$(az group list --tag project=pulsehealth --query "[?name!='rg-pulse-tfstate'].name" -o tsv)
if [ -z "$left" ]; then
  echo "None. Only the state storage (rg-pulse-tfstate, a few cents/month) remains."
else
  echo "Still present:"; echo "$left"; exit 1
fi

echo
echo "=== Soft-deleted Key Vaults (free; names reserved for 7 days) ==="
az keyvault list-deleted --query "[].{name:name, purgeDate:properties.scheduledPurgeDate}" -o table
