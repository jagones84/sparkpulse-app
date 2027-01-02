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

## Ops lessons

- `pkill -f PATTERN` matches the **caller's own command line** when the
  pattern text appears in it, killing the shell mid-run (silent, no output).
  Kill by exact process name (`pkill -x <comm>`) or by a PID from `pgrep`.
- The status server binds the Tailscale address, not loopback: probe
  `<tailscale-ip>:8787`, not `127.0.0.1:8787`.
- llama-swap ignores the config `port:` with this binary; set the bind with
  `-listen 127.0.0.1:8180`. Start it only for a proof and stop it after
  (leave the box as found).
