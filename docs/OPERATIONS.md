# Phase 6: observe, test, drill, prove, tear down

## Observability

Every container runs the Application Insights Java agent (`JAVA_TOOL_OPTIONS=-javaagent:...`), which
collects with no code changes:

- incoming requests,
- outgoing calls to Event Hubs, Service Bus, Cosmos DB, Redis and Blob,
- exceptions, logs, JVM heap, GC and CPU.

Its trace context links one reading's journey across services in **Transaction search → end-to-end
transaction details**.

| Question | Query |
| --- | --- |
| Are we meeting the < 1 s alert SLO? | [`kql/alert-latency.kql`](kql/alert-latency.kql): p50/p95/p99 per minute |
| Where does the time go? | [`kql/detection-vs-delivery.kql`](kql/detection-vs-delivery.kql) |
| Is the JVM healthy? | [`kql/jvm-health.kql`](kql/jvm-health.kql) |
| What's failing? | [`kql/failures.kql`](kql/failures.kql) |

Pin each chart to an **Azure Workbook** called "PulseHealth operations" for the demo.

### Alert rules (created by OpenTofu)

| Rule | Fires when | Severity |
| --- | --- | --- |
| p99 latency | reading→dashboard p99 > 800 ms over 5 min (before the 1 s SLO breaks) | 1 |
| Dead letters | any message in a Service Bus dead-letter queue | 3 |
| Event Hubs throttling | senders are being throttled: raise max TUs | 2 |
| Processor restarts | > 3 restarts in 15 min | 2 |
| Cosmos 429 | > 10 rate-limited requests in 15 min | 3 |
| Budget | 50 / 80 / 100% actual, 90% forecast | email |

To **test** the dead-letter rule safely, send a message the alert-service can't process (for example with
Service Bus Explorer in the portal, a message with no `id` property is skipped; one that throws is retried
5 times, then dead-lettered) and watch the email arrive.

## Load test: does it hold at the design load?

The design target is 6,000 devices = 2,000 events/s. Raise the in-Azure simulator step by step:

```bash
az containerapp update -g $RG -n ca-$PREFIX-device-simulator --set-env-vars SIM_DEVICES=1000
# watch for 10 min, then 3000, then 6000 (raise its CPU to 1.0 / 2Gi first)
```

Record for each step: p99 latency (`alert-latency.kql`), processor replica count
(`az containerapp replica list ...`), Event Hubs incoming messages and throttled requests (Metrics blade).
A table of these numbers is strong evidence for the "scalable" rubric line.

## Failure drills

### Replica / zone failure (automatic recovery, RPO 0)

```bash
RG=$(cd infra/live && tofu output -raw resource_group) PREFIX=$(cd infra/live && tofu output -raw name_prefix) \
  ./scripts/failover-drill.sh
```

Show: alerts continue on the dashboard; no gap in readings (archive sequence numbers); the latency chart
shows the blip and recovery time. That blip is your measured RTO for a replica failure.

### Regional failover (runbook, RTO target 15 min)

1. **Declare** the incident; note the time (RTO clock starts).
2. **Event Hubs**: re-point the alias to the secondary:
   `az eventhubs georecovery-alias fail-over -g rg-pulse-prod-si --namespace-name <secondary-ns> --alias evh-pulse-alias`
3. **Cosmos DB**: if the service hasn't failed over by itself, promote South India:
   `az cosmosdb failover-priority-change -g rg-pulse-prod-ci -n <account> --failover-policies southindia=0 centralindia=1`
4. **Scale up** the secondary apps: `az containerapp update -g rg-pulse-prod-si -n ca-pulse-prod-si-vitals-processor --min-replicas 2`
5. **Gateways** flush their 5-minute buffers to the alias name (no change needed on their side).
6. **Verify** alerts flow on the secondary dashboard; note the time (RTO clock stops).

Doing the Geo-DR fail-over for real breaks the pairing (you must re-pair afterwards). For the coursework,
walk through it on paper or do it once just before teardown.

| Data class | RTO target | RPO target | How |
| --- | --- | --- | --- |
| High-risk alert generation | 2 min zone / 15 min region | ≈ 0 | warm replicas, Geo-DR alias, gateway store-and-forward |
| Recent history (Cosmos DB) | 15 min | ≤ 15 min | multi-region account, automatic failover |
| Raw + audit archive (Blob) | 24 h | ≤ 15 min | GRS + customer-initiated failover |

## FinOps evidence

- **Cost analysis**: Portal → Cost Management → Cost analysis, group by tag `project`, then by service. Screenshot.
- **Tag compliance**: Portal → Policy → Compliance → "Audit resources missing a required cost tag". Resources
  Azure created itself show up as non-compliant: explain why the policy audits instead of denying.
- **Budget**: screenshot the budget and one alert email.
- **Teardown**: `./scripts/teardown.sh` output, plus Cost analysis a day later showing spend has stopped.

## Evidence checklist (rubric mapping)

| Rubric criterion | Evidence to capture |
| --- | --- |
| Java microservices + architecture (25%) | Container Apps blade (4 apps, replicas), dashboard with live alerts, p99 chart, load-test table |
| DevSecOps CI/CD (25%) | green `app-ci` run; red Log4Shell run stopped at stage 3; Sonar quality gate; Trivy SARIF; blue/green deploy log |
| Security, IAM, secrets (20%) | roles.tf vs portal IAM; local auth disabled on EH/SB/Cosmos; Key Vault CMK on storage; private endpoints; Defender HIPAA view; Checkov summary |
| Data + resilience (15%) | Cosmos aggregates via API; WORM policy on `audit`; lifecycle rule; archive part files; failover drill; RTO/RPO table |
| FinOps + observability (15%) | budget + emails; tag policy; cost analysis; KQL dashboards; alert rule firing; teardown proof |
