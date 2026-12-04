# PulseHealth telemetry platform (OUSL Cloud Computing, Case Study 2)

Patient vitals every 3 seconds → **Azure Event Hubs** → Java 21 / Spring Boot 4 microservices on
**Azure Container Apps** → alerts in under a second, with **Redis / Cosmos DB / immutable Blob** storage
tiers, a **DevSecOps** pipeline that blocks vulnerable JARs before Docker, and **OpenTofu** for every
Azure resource.

## The six phases

| Phase | What you get | Guide |
| --- | --- | --- |
| 1 | Alert path locally: simulator → Event Hubs emulator → `vitals-processor` (NEWS2) → Redis | [LOCAL-DEV](docs/LOCAL-DEV.md) |
| 2 | Service Bus, `alert-service`, live dashboard, acknowledgement + escalation, audit trail | [LOCAL-DEV](docs/LOCAL-DEV.md) |
| 3 | Cosmos DB 1-minute aggregates + history API, `audit-archiver` → gzip blobs | [LOCAL-DEV](docs/LOCAL-DEV.md) |
| 4 | Distroless non-root images; GitHub Actions: tests → Sonar → Dependency-Check → Trivy → ACR → blue/green | [CI-CD](docs/CI-CD.md) |
| 5 | OpenTofu full design: VNet, private endpoints, managed identities, CMK, WORM, 2 regions | [AZURE-DEPLOY](docs/AZURE-DEPLOY.md) |
| 6 | App Insights KQL, alert rules, load test, failure drills, FinOps evidence, teardown | [OPERATIONS](docs/OPERATIONS.md) |

## Layout

```text
services/
  common-model/       reading + alert contract, NEWS2 scorer, validation (pure Java)
  common-azure/       one client factory: emulator locally, managed identity in Azure; gzip blob writer
  vitals-processor/   Event Hubs consumer → validate → dedupe → score → alert FIRST → Redis → Cosmos (async)
  alert-service/      Service Bus → board (Redis) → dashboard (SSE) → ack / escalate → Cosmos + Blob audit
  audit-archiver/     2nd consumer group → every raw reading to Blob, checkpoint only after the write
  device-simulator/   fake gateways: N devices, injected deterioration and dropouts
infra/
  bootstrap/          state storage (run once)
  modules/            network, identity, eventhubs, servicebus, cosmos, redis, storage, keyvault,
                      registry, private-endpoints, container-apps, monitoring, alerting, finops
  live/               root config + env/primary.tfvars, env/secondary.tfvars
.github/workflows/    app-ci, nightly-scan, infra, teardown  (+ dependabot)
scripts/              deploy.sh (blue/green), teardown.sh, log4shell-demo.sh, failover-drill.sh
docs/                 guides, KQL queries, security-scan triage, supply-chain notes
Dockerfile            one multi-stage build for every service (--build-arg SERVICE=...)
docker-compose.yml    all emulators, with profiles per phase
```

## Quick start

```bash
mvn -q clean install                         # build + unit tests
docker compose --profile full up -d          # all local emulators
mvn -pl services/vitals-processor spring-boot:run
mvn -pl services/alert-service    spring-boot:run   # dashboard: http://localhost:8083
mvn -pl services/audit-archiver   spring-boot:run
mvn -pl services/device-simulator spring-boot:run
```

## Verification status

What was checked while building this repo, and what wasn't:

| Area | Checked | Not yet checked |
| --- | --- | --- |
| Java | All modules compile against stand-in library classes; 22 unit tests pass | Compiling against the real Spring Boot / Azure SDK jars (Maven Central was unreachable): first real test is your `mvn install` |
| OpenTofu | `tofu fmt` clean (all HCL parses); Checkov: 90 passed, rest triaged in docs/SECURITY-SCAN.md | `tofu validate` / `plan` (provider registry unreachable): run them before the first apply |
| Containers / emulators | Dockerfile and compose reviewed | Not run (container registries unreachable) |
| Workflows | YAML parses | Not run on GitHub yet |
