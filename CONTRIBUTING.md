# Contributing to Tamra

Thanks for your interest. Tamra is a tamper-evident evidence ledger for AI agents, so
correctness and trust matter more than features — small, well-tested changes are very welcome.

## Building and testing

**Prerequisites:** JDK 21, Maven, and a running Docker daemon (the store, starter, CLI, and
example modules use [Testcontainers](https://testcontainers.com) for real-Postgres tests).

```sh
mvn verify          # builds all modules and runs every test (needs Docker)
mvn -pl tamra-core test   # core has no container tests; fast
```

The CLI builds a runnable jar at `tamra-cli/target/tamra.jar`.

## Ground rules (see `CLAUDE.md` for the full set)

These are non-negotiable because they are the product's identity:

1. **Append-only.** No code path may `UPDATE` or `DELETE` a sealed event.
2. **The canonical serialization is frozen.** Any change to the hashed event fields or the
   RFC 8785 serialization is a breaking format change and needs an explicit `schemaVersion`
   bump — never "just add a field" to the hashed payload. Discuss in an issue first.
3. **Offline verifiability.** Signatures must stay verifiable with plain `openssl`.
4. **No network in `tamra-core` or the CLI verify paths.** Anchoring is the only component
   allowed to reach the network, and only when explicitly invoked.
5. **Hash-only by default**, self-hosted always (no telemetry / phone-home / API keys), and
   private keys are never committed, logged, printed, or put in a bundle.

Tech standards: Java 21, records and plain Java (**no Lombok**), all timestamps UTC ISO-8601,
sequence numbers (never timestamps) are authoritative for ordering. Every crypto/chain
behavior gets a test.

## Making a change

1. Open an issue first for anything non-trivial (especially anything touching hashed fields,
   the store schema, or the Spring AI version).
2. Write the test first where you can — TDD is the norm here.
3. Keep the build green (`mvn verify`) and add Apache license headers to new files
   (`mvn license:format` once the header plugin is wired).
4. Use [Conventional Commits](https://www.conventionalcommits.org) (`feat:`, `fix:`, `docs:`,
   `test:`, `refactor:`, `chore:`).
5. Sign off your commits (`git commit -s`) to certify the
   [Developer Certificate of Origin](https://developercertificate.org).

## Good first contributions

The MVP is deliberately narrow; the roadmap items are the invitation:

- **A new edict** (ISO 42001, SOC 2, DPDP): one YAML file plus a mapping test — see
  [`docs/edicts.md`](docs/edicts.md). Great first PR.
- **Streaming capture** (`ChatClient.stream()`) and **tool-execution-loop tool-call capture**
  in the Spring AI advisor.
- **Adapters**: LangChain4j, a Python adapter, MCP gateway interception.
- **The IETF agent-evidence draft receipt transform** (SPEC §5).
- **ML-DSA** signer behind the existing `Signer` interface.

## Reporting security issues

Please do **not** open a public issue for vulnerabilities — see [SECURITY.md](SECURITY.md).
