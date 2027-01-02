# SparkPulse v1.9.5 — DGX / Windows hosts, one dashboard (2027-01-02)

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
- A host that omits `capabilities` is treated as fully capable, so the DGX UI
  is unchanged.

## 3. A host reports what it can, and says so

`capabilities` = `{unified_memory, vram_reconciliation, model_router,
process_pss, cpu_temp}`. Anything a host genuinely cannot measure is shown as
**"not available"**, never as a number borrowed from the other host:

- `unified_memory=false` (Windows): the memory tile/card are titled
  **SYSTEM MEMORY**, the chart is **MEMORY** and reads the `system_used_gb`
  series, and the GB10-only notes (unified-VRAM, near-fixed GPU clock) are
  hidden.
- `vram_reconciliation=false` (Windows, no per-process VRAM on WDDM): the
  "sum of compute processes" reconciliation rows are hidden.
- `model_router=false` (Windows): the LOADED MODEL and MODELS cards show
  "Not available on this host" and the app does not poll `/api/models`.
- `cpu_temp=false` (Windows): the CPU TEMP tile and chart show "—" / "No
  data"; the value is `null`, never invented.

## Tests

`StatusParserTest` (capabilities default / parsed / partial), `TelemetryParserTest`
(Windows system-memory series), `StatusRepositoryTest` (host:port rule),
`ProcessSortTest`, `ModelRefreshTest`.
