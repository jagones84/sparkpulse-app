# SparkPulse v1.9.4 — unified memory accounting, charts, process list (2026-12-27)

Invariants fixed in this release. Each one is a behaviour the tests and the
code now guarantee; treat them as regression guards.

## 1. Telemetry charts (unchanged rules, extended series)

- Every chart is pinned to the **fixed server window** `[end - window, end]`
  taken from the `/api/history` response (`start`/`end`). The chart never
  auto-zooms to the data extent; empty time stays empty.
- Straight segments only — no spline, no moving average, no smoothing.
  Long ranges carry a **min–max envelope** from the server buckets
  (`<key>_min`/`<key>_max`), so peaks are never clipped.
- The **unified-memory series** ("MEMORIA UNIFICATA", GB) is a first-class
  chart sampled by the server like every other metric
  (`memory.unified_used_gb` + `_min`/`_max` in `/api/history`). It must
  survive all windows 5m / 15m / 1h / 6h / 24h.

## 2. Memory reconciliation (system / unified vs VRAM)

On GB10 the system RAM **is** the unified memory. The numbers must be
honest and add up:

- **Unified memory = system RAM** (`unified_used_gb == ram_used_gb`).
  The UI tile and card show **used % and GB** from this figure.
- **Per-process accounting is for SYSTEM memory**, taken from
  `/proc/<pid>/smaps_rollup` **PSS** where available, else RSS. `top_procs`
  is returned **sorted by system memory (PSS) descending**.
- **Reconciliation invariant**: the server reports
  `system_procs_sum_gb` (sum of the returned processes' system memory) and
  an explicit **rest** bucket `system_other_gb` (every other process, the
  kernel, page cache, shared pages) such that

  ```
  system_procs_sum_gb + system_other_gb == system_used_gb
  ```

  within `system_reconcile_tolerance_gb` (declared in the UI). The card
  shows this breakdown so the used total is fully accounted for.
- **VRAM attributed to GPU compute processes is a different number**: it is
  shown under its own label ("VRAM ATTRIBUITA GPU") and is **not** added to
  the unified total — it is inside it. Labels are distinct and honest; a
  graphics/desktop process sharing the unified pool without a driver
  figure is listed as *non-attributed*, never counted as VRAM.

## 3. Top process list

- **Default order is by system memory (MEM / PSS), descending.**
- The existing sortable headers (CPU / MEM / VRAM / NAME / PID) keep
  working; the **MEM** header sorts on the new system-memory column
  (`systemMemGb`, RSS fallback) and a tap toggles asc/desc (default desc).
- The chosen order **survives auto-refresh**: sort key and direction live in
  `rememberSaveable`, so polling never resets them.
- The order is a **total order with fixed tie-breakers** — see §5.

## 4. Process-row expansion is stable

- Expansion state is **anchored to the PID** (not the row index) and stored
  in `rememberSaveable`. Automatic polling never closes an expanded row;
  the detail stays open across every refresh (verified ≥ 3 poll cycles).

## 5. Process list is a total, deterministic order

- The order is **total and deterministic**: primary key chosen by the user
  (default **MEM = system memory / PSS descending**), then **fixed
  tie-breakers that never flip with the primary direction**:

  ```
  CPU desc  ->  system memory (PSS) desc  ->  name asc  ->  PID asc
  ```

  PID is unique, so no two rows ever compare equal. The same snapshot always
  renders in the same order, and a poll never reshuffles rows that share a
  primary value (the reported defect: rows at `0.0%` CPU appearing in random
  memory order).
- The order **never depends on the arrival order of the payload**. There is
  exactly **one source of truth** for it — `ProcessSort.order(...)` in the
  app — and no screen sorts a process list anywhere else.
- The chosen key and direction live in `rememberSaveable`, so they **survive
  auto-refresh and key changes**.

## 6. Process CPU is a share of the whole machine

- Raw `psutil` CPU is the core convention (`100%` == one full core), so
  `202.1%` is meaningless to a reader. The server normalizes it and is the
  **single source of truth**: it emits, per process, `cpu_percent_total`
  (share of the whole machine: `cpu_pct / n_cpu`, so `202.1%` on 20 cores ->
  `10.1%`) and `cpu_cores` (core-equivalents == `cpu_pct / 100`). The app
  **never re-derives** them.
- The UI shows the **total-machine share as the main figure** (`10.1%`), with
  the core-equivalents as detail (`≈2.0 core`) in the expanded row. The same
  convention is used by the CPU tile and the charts (already whole-machine %),
  so tile, chart and process list agree.
- Consequence: the sum of the listed processes is **≤ 100%** of total CPU; the
  remainder is the rest of the system.

## 7. The shown model state is the real state

- `/api/models` is read live on every call — no cache — and reports an alias
  as `loaded` only when the router says so **and** a llama.cpp server process
  is actually alive (a stale router row for a dead process is `unloaded`).
  Peer aliases (`basalt/<alias>`) keep their router/Basalt verdict.
- The app re-reads the model list on the **poll cadence** (throttled by
  `ModelRefresh`, ≤ 3 s) with **no cache beyond one interval**, so stopping or
  unloading a model stops the app showing it `LOADED` within a refresh cycle —
  it never stays `LOADED` because the list was fetched once at start-up.

## Tests

`app/src/test/.../StatusParserTest.kt` and `TelemetryParserTest.kt` assert
the reconciliation fields, the PSS/`system_mem_gb` per process, the
unified-memory chart series/envelope, and the server-omitted fallback.
