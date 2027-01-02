# SparkPulse — local project rules

Loaded by Trae for this workspace. Short and enforceable.

## UI language

- All user-visible text is **English only**. No Italian word in any Compose
  string, label, button, dialog, toast, share text or notification.
- Code comments, docstrings, logs, commit messages and docs are English too.

## UI density

- Keep screens compact. A card carries a short label, the value, and at most
  **one one-line note**.
- No long explanatory sentences inside a card. If a fact needs a paragraph,
  it belongs in the README, not on the screen.
- Prefer the smallest layout that still reads: fixed-height tiles, thin bars,
  tight vertical spacing (<= 10 dp between cards), no decorative filler text.

## Scope

Applies to `app/src/main` (Compose screens, ViewModels, stores) and to every
screen or string added later.

## Public repositories (sparkpulse-app, sparkpulse-server)

- These repos are **public**. Nothing specific to the operator's machine
  goes in code, tests, docs, config or **commit metadata**: no real host /
  IP / hostname, username, filesystem path or e-mail.
- Commit as `Muse <muse@local>` on author **and** committer — never the
  operator's personal name or e-mail (git identity leaks through commit
  metadata, which gitleaks does not scan).
- Run the gitleaks full scan (`--log-opts=--all`) before every push.

## Ordering

- Any list that shows a ranking is **totally and deterministically ordered**:
  a user-chosen primary key plus fixed tie-breakers ending in a unique field
  (e.g. PID). Never rely on payload arrival order; keep exactly one sort
  function.
- A sort key is offered only where the host reports the underlying figure:
  gate it on a capability (`ProcessSort.keys`) and hide it otherwise. Never a
  dead column.

## Hosts and capabilities

- The gateway contract is per-host `capabilities`; anything a host cannot
  measure is shown as "not available", never borrowed from the other host.
  Both hosts emit the block explicitly (DGX in `status_server.py`, Windows in
  `windows_agent.py`) — keep the two in sync when a flag is added.
- **Never merge two different memories into one counter.** A dedicated-VRAM
  host shows GPU VRAM (used/total, GB *and* %) and system RAM as two separate
  labelled counters (tile and card); a unified-memory host keeps one.
- Measured on the Windows PC (2027-01-02): no CPU temperature is readable.
  LibreHardwareMonitor reports `Core (Tctl/Tdie)=0` (only a foreign
  `inpoutx64` driver is loaded — no MSR/SMN access) and OpenHardwareMonitor
  enumerates no temperature sensor; the vulnerable-driver blocklist is on.
  `cpu_temp` stays false until a working sensor bridge exists — no invented
  value.
- Also measured there: the GPU performance-counter field `Dedicated Usage` is
  **wrong** (Microsoft KB 4490156): it climbs past the card and measures 7.2×
  the device total, in raw, cooked and PDH form alike. The reliable
  per-process figure is **`LocalUsage`** of the same counter set, summed per
  PID over the discrete adapter's LUID (sum/device 0.965–0.974, flat over
  time); NVML is useless under WDDM (`NVML_VALUE_NOT_AVAILABLE`). Gate any
  such source on `gpu_mem_reconciles` (sum ≤ device total) before emitting it.
- Per-process VRAM resolves through **one** helper (the process row, falling
  back to `gpu_processes`) shared by the sort, the compact row and the
  expanded detail: a host may carry the figure only in `gpu_processes` (the
  DGX does), so resolving it differently per place shows "VRAM 0" on a row the
  sort ranked by its real VRAM.
- The compact process row holds **CPU% + the memory the list is sorted by
  only**; adding GPU% and/or the second memory squeezes the name to `...` on a
  phone. GPU% lives in the expanded detail (its sort key stays in the header).

## Ops lessons

- `pkill -f PATTERN` matches the **caller's own command line** when the
  pattern text appears in it, killing the shell mid-run (silent, no output).
  Kill by exact process name (`pkill -x <comm>`) or by a PID from `pgrep`.
- The status server binds the Tailscale address, not loopback: probe
  `<tailscale-ip>:8787`, not `127.0.0.1:8787`.
- llama-swap ignores the config `port:` with this binary; set the bind with
  `-listen 127.0.0.1:8180`. Start it only for a proof and stop it after
  (leave the box as found).
- Remote PowerShell through `ssh win_eth '…'` mangles quoting: put the script
  in a `.ps1`, ship it with `scp`, run it with `-File`. To run in the agent's
  real context, create a `schtasks /RU SYSTEM` task that calls a `.bat` and
  read its redirected output file.
