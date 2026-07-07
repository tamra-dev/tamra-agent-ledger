## What & why

Briefly, what does this change and why. Link any related issue (`Closes #…`).

## Checklist

- [ ] `mvn verify` passes (Docker running for Testcontainers)
- [ ] Tests added/updated (crypto and chain behavior must be tested)
- [ ] Conventional Commit messages; commits signed off (`git commit -s`, DCO)
- [ ] Apache license header on any new source file
- [ ] **Not** hash-affecting — or, if it changes hashed event fields / RFC 8785
      serialization, it bumps `schemaVersion` and was discussed in an issue first
- [ ] No Spring in `tamra-core` / `tamra-store`; no network in core or the verify paths;
      no telemetry, no committed keys

## Notes for reviewers

Anything worth calling out (trade-offs, follow-ups, threat-model implications).
