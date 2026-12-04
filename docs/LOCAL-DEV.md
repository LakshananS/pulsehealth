# Phases 1–3: run everything on your laptop

Every Azure service has a local stand-in, so all three Spring Boot services, the dashboard and the
storage tiers run on one machine at zero cost.

```text
device-simulator ─▶ Event Hubs emulator ─┬─▶ vitals-processor ─▶ Service Bus emulator ─▶ alert-service ─▶ dashboard
                                         │        │    │                                    │    │
                                         │        │    └─▶ Cosmos emulator (1-min aggregates)│    └─▶ Azurite: audit/
                                         │        └─▶ Redis (hot state)          Redis (board)◀┘
                                         └─▶ audit-archiver ─▶ Azurite: telemetry-raw/  (gzip, hourly paths)
```

| Service | Port | What to open |
| --- | --- | --- |
| vitals-processor | 8082 | `/api/alerts/recent`, `/api/patients/{ref}/vitals/latest`, `/api/patients/{ref}/vitals` |
| alert-service | 8083 | **http://localhost:8083** (dashboard) |
| audit-archiver | 8084 | `/actuator/health` |
| Cosmos DB Data Explorer | 1234 | http://localhost:1234 |

## 0. Install the tools (CachyOS / Arch)

```bash
sudo pacman -S --needed jdk21-openjdk maven docker docker-compose git jq
sudo archlinux-java set java-21-openjdk
sudo systemctl enable --now docker
sudo usermod -aG docker $USER      # log out and back in
```

RAM: phase 1 needs about 2 GB free, `--profile full` about 6 GB (SQL Server and the Cosmos emulator are the heavy ones).

## 1. Build and unit-test

```bash
mvn -q clean install
```

All modules compile and the unit tests run: NEWS2 scoring, validation, the alert path with an
in-memory store, JSON/gzip helpers, archiver path safety. No Docker needed for tests.

> I couldn't compile against the real Spring/Azure libraries while writing this (my workspace couldn't reach
> Maven Central). The code was compile-checked against stand-ins and the tests passed, but your first
> `mvn install` is the real test. Paste any compile error back to me and I'll fix it.

## Phase 1: the alert path

```bash
docker compose up -d                      # Event Hubs emulator, Azurite, Redis
docker compose logs -f eventhubs          # wait until it reports it is up, then Ctrl+C

# terminal 1: processor without Service Bus / Cosmos
SERVICEBUS_ENABLED=false COSMOS_ENABLED=false mvn -pl services/vitals-processor spring-boot:run

# terminal 2: 50 simulated monitors
mvn -pl services/device-simulator spring-boot:run
```

Within ~30 s the simulator injects a deterioration and terminal 1 logs
`ALERT type=CLINICAL severity=HIGH ... latencyMs=37`.

```bash
curl -s localhost:8082/actuator/health | jq
curl -s "localhost:8082/api/alerts/recent?max=5" | jq
curl -s localhost:8082/actuator/metrics/alert.detect.latency | jq
```

## Phase 2: Service Bus, alert-service and the dashboard

```bash
docker compose --profile phase2 up -d     # adds SQL Server + Service Bus emulator (host port 5673)
docker compose logs -f servicebus         # wait until it reports it is up

# terminal 1
COSMOS_ENABLED=false mvn -pl services/vitals-processor spring-boot:run
# terminal 2
COSMOS_ENABLED=false mvn -pl services/alert-service spring-boot:run
# terminal 3
mvn -pl services/device-simulator spring-boot:run
```

Open **http://localhost:8083**. Alerts appear live. Click **Acknowledge** on one and leave another
alone: after 60 s it turns **ESCALATED**. Open a second browser window: both update together
(Redis pub/sub, the same mechanism that keeps several replicas in sync in Azure).

Audit files appear in Azurite every minute under `audit/yyyy/MM/dd/HH/`. To browse Azurite,
install Azure Storage Explorer (AUR `azure-storage-explorer`) or use the `az` CLI with the
connection string from `application.yml`.

## Phase 3: Cosmos DB history and raw archive

```bash
docker compose --profile full up -d       # adds the Cosmos DB emulator

mvn -pl services/vitals-processor spring-boot:run
mvn -pl services/alert-service spring-boot:run
mvn -pl services/audit-archiver spring-boot:run
mvn -pl services/device-simulator spring-boot:run
```

- After two minutes, 1-minute aggregates exist:
  `curl -s "localhost:8082/api/patients/<ref>/vitals" | jq` and in Data Explorer (http://localhost:1234),
  database `pulse`, container `vitals`.
- Alert history per hospital: `curl -s "localhost:8083/api/alerts/history?hospitalId=h03" | jq`
- Every 30 s the archiver writes `telemetry-raw/h03/2026/12/04/08/part-....ndjson.gz` files and only then
  checkpoints (look for `Archived N readings, checkpointed M partition(s)`).

## Experiments for the report (screenshot each)

| Experiment | How | Expected | Proves |
| --- | --- | --- | --- |
| Crash and replay | Ctrl+C the processor 20 s, restart | Catches up, `readings.duplicate` rises a little | Checkpoints + at-least-once + de-duplication |
| Scale out | Second processor: `PORT=8092 mvn -pl services/vitals-processor spring-boot:run` | Partitions split between the two | What KEDA/replicas do in Azure |
| Silent device | Wait for `>>> Silencing device` | `SIGNAL_LOST` alert after ~15 s | A silent monitor is a safety event |
| Alarm fatigue | Watch a deteriorating patient | One HIGH alert, not ten; `alerts.suppressed` rises | Alert gating |
| Broker outage | `docker compose stop servicebus` for 30 s, then start | Processor logs Service Bus errors, events replay, alerts arrive late but arrive | Why a broker sits between the services |
| Archiver crash | Kill the archiver between flushes, restart | No missing sequence numbers in the archive | Checkpoint only after the write |

Counters: `curl -s localhost:8082/actuator/metrics/<name> | jq` for `readings.processed`,
`readings.duplicate`, `alerts.suppressed`, `history.documents.written`.

## Troubleshooting

| Symptom | Fix |
| --- | --- |
| Connection refused on 5672 / 5673 | Emulator not up yet: check `docker compose logs`, restart the service |
| Service Bus client can't connect on 5673 | Your SDK may ignore the port in the emulator string. Stop Event Hubs (`docker compose stop eventhubs`), change the compose mapping to `5672:5672`, and set `SERVICEBUS_CONNECTION_STRING` without `:5673` |
| Cosmos emulator slow to start or TLS errors | Give it 1–2 minutes; it serves plain HTTP on 8081 by default |
| Azurite "API version not supported" | `docker compose pull azurite && docker compose up -d` |
| Port already in use | `PORT=<other> mvn ...` |
| Clean slate | `docker compose --profile full down -v` |
