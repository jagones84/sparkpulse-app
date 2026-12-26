# Contributing

- Branch from `main`, keep changes focused, use Conventional Commits
  (`feat:`, `fix:`, `docs:`, `chore:`…).
- Run `./gradlew testDebugUnitTest assembleDebug` before opening a PR; CI
  must be green.
- **No personal data in code, tests or fixtures**: no real IPs/hostnames,
  usernames, tokens or paths. Use placeholders (e.g. `100.64.0.1`,
  `sparkuser`). History is scanned with gitleaks in CI.
- Files stay modular; configuration lives in one place, never hardcoded.
