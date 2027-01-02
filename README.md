# SparkPulse (Android)

Native Android app (Kotlin / Jetpack Compose) to monitor and chat with a local
**NVIDIA DGX Spark** from your phone, over your own network (Tailscale or LAN).
Companion server: **sparkpulse-server**, which runs on the DGX itself.

No account, no cloud, no telemetry of its own: the app only talks to the
server address you enter.

## Features

**PULSE — live telemetry** (parity with the NVIDIA Sync resource monitor)

A **DGX SPARK | WINDOWS PC** switch picks the host. Both hosts render through
the **same** cards and charts — one dashboard, two data sources — and each
host keeps its own persisted address (`host:port` is honoured, so the Windows
agent on another port just works). A host advertises what it can measure and
anything it cannot is shown as **not available**, never as a number copied
from the other host.

- GPU utilisation / temperature / power, memory (used % + GB), swap
- **Memory reconciled**: system memory is broken down as the
  reported processes (PSS) + an explicit rest bucket (other processes /
  kernel / cache) that must add up to the used total; VRAM attributed to
  GPU compute processes is shown as a **distinct**, non-additive figure.
  On a host with **dedicated** GPU memory (Windows) the graphics VRAM and the
  system RAM are shown as **two separate labelled counters** (used/total in GB
  *and* percent, in both the tile row and the memory section) — never merged
  into one number; on a unified-memory host the single unified counter is kept
- CPU utilisation with **per-core heatmap** (every core the host reports), CPU
  temperature and frequency, load average
- Charts for CPU, GPU, temperatures, power, memory, network RX/TX, disk R/W.
  On a **dedicated**-memory host the memory is plotted as **two separate
  charts — SYSTEM RAM and GPU VRAM** — from the same chart component; on a
  unified-memory host there is the single **UNIFIED MEMORY** chart
- **Time ranges 5 min / 15 min / 1 h / 6 h / 24 h** from one compact dropdown;
  every chart is pinned to the selected window, peaks preserved (min–max
  envelope, no smoothing)
- Network / disk / system card, uptime, system info
- Top-10 processes by **system memory (PSS)** — sortable headers
  (CPU / GPU / MEM / VRAM / NAME / PID, order survives refresh), a **total
  deterministic order** with fixed tie-breakers (CPU → memory → name → PID,
  so it never reshuffles between polls), tap a row for
  PID, PPID, user, CPU %, GPU %, RSS / PSS, elapsed time and the **full
  command line**; the expanded row stays open across auto-refresh. Only the
  keys a host can fill are offered — the **GPU** key appears where a real
  per-process GPU figure exists (`nvidia-smi pmon`, Windows), the **VRAM** key
  where per-process VRAM exists, so a host never shows a dead column. Where a
  separate VRAM column is present the system-memory key is labelled **RAM**
  (it stays MEM on the unified-memory DGX)
- Process CPU is a **share of the whole machine** (`cpu_percent_total`), with
  the core-equivalents as detail (`10.1% · ≈2.0 core`) — same convention as
  the CPU tile and charts; the app never shows the raw per-core figure
- Local model list with loaded state and model switching (with confirmation);
  the list is re-read on the poll cadence, so a model stopped on the machine
  stops showing as loaded within a refresh cycle

**CHAT** — inference on your local models through the server proxy
(llama-swap router): multiple persisted sessions, streaming replies, stop /
regenerate, markdown rendering, edit & resend, per-session drafts.

## Screenshots

| CPU heatmap | Time-range dropdown |
|---|---|
| ![CPU heatmap](docs/screenshots/cpu-heatmap.png) | ![Time ranges](docs/screenshots/time-range-dropdown.png) |

| 24 h window | Process detail |
|---|---|
| ![24h telemetry](docs/screenshots/telemetry-24h.png) | ![Process detail](docs/screenshots/process-detail.png) |

## Setup

1. Install **sparkpulse-server** on the DGX (see its README) and note the
   address the phone can reach (e.g. the DGX Tailscale IP).
2. Install this app (build below, or the APK from GitHub Releases).
3. First launch, PULSE tab: enter the server host, tap **SALVA HOST**.
   It is stored only on the device (SharedPreferences) and reused on start.

Server contract: `http://<host>:8787` — endpoints and schema are documented
in the sparkpulse-server README. No personal data is compiled into the app:
no hardcoded host, no tokens.

## Build

```bash
./gradlew testDebugUnitTest assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Requires Android SDK (API 34+) and JDK 17. `local.properties` (SDK path) is
gitignored and machine-local.

## Architecture

- `StatusRepository` / `StatusViewModel` — polling of `/status.json` and
  `/api/history`, connection state (online / retry / offline)
- `Telemetry.kt` — chart rendering (fixed window domain, min–max buckets)
- `Chat*` — sessions, streaming, persistence (on-device only)

## License

AGPL-3.0 — see [LICENSE](LICENSE).
