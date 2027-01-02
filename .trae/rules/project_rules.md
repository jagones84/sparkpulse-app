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
