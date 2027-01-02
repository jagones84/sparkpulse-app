# SparkPulse v1.9.6 — DGX / Windows hosts, one dashboard (2027-01-02)

Invariants fixed here. Each is a behaviour the tests and the code guarantee.

## 1. One dashboard, parameterised by host — never a copy

- The PULSE tab carries a **DGX SPARK | WINDOWS PC** switch. Selecting a host
  only swaps the data source: the same composables render both
  (`SparkPulseDashboard(model, hostSlot)`), so there is **no second UI
  implementation**; any card added later appears on both hosts.
- Two pollers (`StatusViewModel`, keys `dgx` / `windows`) run independently.
- The host is persisted per slot (`PulseConfig.host/save(context, slot, …)`):
  `dgx` and `windows` keep separate addresses.
- A host may carry its own port (`host:port`); without one the DGX port 8787
  is assumed, so the Windows agent is reached by typing `host:8788`.

## 2. The server contract is shared, byte for byte

- `/status.json`, `/api/history?range=…` and `/api/models` have the same shape
  on the DGX and on the Windows agent. The app cannot tell the hosts apart
  except through the data.
- Both hosts now emit an explicit `capabilities` block; a host that omits it is
  still treated as fully capable, so an older DGX UI is unchanged.

## 3. A host reports what it can, and says so

`capabilities` = `{unified_memory, vram_reconciliation, model_router,
process_pss, cpu_temp, process_gpu}`. Anything a host genuinely cannot measure
is shown as **"not available"**, never as a number borrowed from the other
host:

- `unified_memory=false` (Windows): a **dedicated** card's VRAM and the system
  RAM are shown as **two separate labelled counters** (see §4), the memory
  chart is **MEMORY** and reads the `system_used_gb` series, and the GB10-only
  notes (unified-VRAM, near-fixed GPU clock) are hidden.
- `vram_reconciliation=false` (Windows, no per-process VRAM on WDDM): the
  per-process VRAM list is replaced by the honest device-wide figure and the
  "sum of compute processes" rows are hidden.
- `model_router=false` (Windows): the LOADED MODEL and MODELS cards show
  "Not available on this host" and the app does not poll `/api/models`.
- `cpu_temp=false` (Windows, measured: no sensor readable via LHM/OHM): the CPU
  TEMP tile and chart show "—" / "No data"; the value is `null`, never invented.
- `process_gpu` (Windows `true` via `nvidia-smi pmon`, DGX `false`): the GPU%
  sort key exists only where a real per-process figure is reported.

## 4. Dedicated VRAM is never merged with system RAM

- The Windows agent reports `memory.vram_used_gb`/`vram_total_gb` (the card's
  dedicated memory, nvidia-smi `memory.used`/`memory.total`) **and**
  `system_used_gb`/`system_total_gb` (system RAM) as two independent counters.
- The app renders each through one shared `MemoryCounterCard` (used/total in
  GB **and** percent, a fill bar and, where applicable, a reconciling
  breakdown). A dedicated-card host shows **GPU VRAM** and **SYSTEM RAM** as
  two cards in the tile row and two cards in the memory section; a
  unified-memory host shows the single **UNIFIED MEMORY** counter as before.
  No code path adds VRAM into the RAM total or vice versa.

## 5. Process sort keys are capability-gated (no dead columns)

- `ProcessSort.KEYS = [CPU, GPU, MEM, VRAM, NAME, PID]`; `ProcessSort.keys(gpu,
  vram)` offers only the keys a host can fill, and the UI coerces a stale
  selection back to `MEM`.
- `GPU` sorts on the per-process `gpu_percent` (`nvidia-smi pmon` SM %, the
  machine share on a single-GPU host); `VRAM` sorts on the per-process VRAM.
  On the DGX that is CPU/MEM/VRAM/NAME/PID, on Windows CPU/GPU/MEM/NAME/PID.
- The total, deterministic order and its fixed tie-breakers (CPU desc → memory
  desc → name → PID) are unchanged; GPU is a primary key only, never a
  tie-breaker, so the DGX order is untouched.

## Tests

`StatusParserTest` (capabilities default / parsed / partial, dedicated VRAM
counter, per-process GPU%), `TelemetryParserTest` (Windows system-memory
series), `StatusRepositoryTest` (host:port rule), `ProcessSortTest` (GPU key,
capability-gated keys), `ModelRefreshTest`. Agent side:
`test_windows_agent.py` (pmon parsing, `gpu_percent`, capabilities,
`memory.total`).
