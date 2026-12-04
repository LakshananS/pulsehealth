#!/usr/bin/env bash
# Zone/replica failure drill: deactivate the running vitals-processor revision's replicas
# by restarting the revision, while the simulator keeps sending. Then show:
#   - no gap in readings (Event Hubs retention + checkpoints)
#   - alerts still arrive (watch the dashboard and docs/kql/alert-latency.kql)
#
#   RG=rg-pulse-prod-ci PREFIX=pulse-prod-ci ./scripts/failover-drill.sh
set -euo pipefail
: "${RG:?}" "${PREFIX:?}"
app="ca-${PREFIX}-vitals-processor"

rev=$(az containerapp revision list -g "$RG" -n "$app" --query "[?properties.active].name | [0]" -o tsv)
echo "Restarting revision $rev at $(date -u +%H:%M:%S) UTC"
az containerapp revision restart -g "$RG" -n "$app" --revision "$rev" -o none

echo "Watching replicas (Ctrl+C to stop)..."
for i in $(seq 1 18); do
  n=$(az containerapp replica list -g "$RG" -n "$app" --revision "$rev" --query "length(@)" -o tsv 2>/dev/null || echo "?")
  echo "  $(date -u +%H:%M:%S) replicas=$n"
  sleep 10
done
echo "Now run docs/kql/alert-latency.kql for the drill window and screenshot it."
