# docs/demo.tape — a scripted terminal recording of the tamper -> verify demo.
#
# Renders docs/demo.gif with VHS (https://github.com/charmbracelet/vhs):
#   brew install vhs          # (or: go install github.com/charmbracelet/vhs@latest)
#   vhs docs/demo.tape        # writes docs/demo.gif
#
# One-time setup BEFORE recording (so the GIF captures real output against a live stack):
#   mvn -q -pl tamra-cli -am package -DskipTests          # build tamra-cli/target/tamra.jar
#   docker compose up -d                                  # postgres + seeder (500 events)
#   docker wait tamra-agent-ledger-seeder-1               # blocks until the seed finishes (exit 0)
#
# Port note: if you ALREADY run Postgres on 5432, start the stack on a free port instead —
#   TAMRA_HOST_PORT=55432 docker compose up -d
# and set the same port in the `export TAMRA_DB_URL=...` line below so the demo talks to the
# container (not your local Postgres). Verify it says VALID before recording:
#   java -jar tamra-cli/target/tamra.jar verify --url jdbc:postgresql://localhost:55432/tamra --user tamra --password tamra

Output docs/demo.gif

Require java
Require docker

Set Shell "bash"
Set FontSize 18
Set Width 1240
Set Height 720
Set Theme "Dracula"
Set TypingSpeed 55ms
Set Margin 20
Set MarginFill "#1e1e2e"
Set BorderRadius 10

# Hidden prep (not shown in the GIF): a short alias and the DB connection via env, so the
# on-screen commands stay clean. Set the port to match your running stack.
Hide
Type "alias tamra='java -jar tamra-cli/target/tamra.jar'" Enter
Type "export TAMRA_DB_URL=jdbc:postgresql://localhost:55432/tamra TAMRA_DB_USER=tamra TAMRA_DB_PASSWORD=tamra" Enter
Type "clear" Enter
Show

Sleep 800ms
Type "# A self-hosted ledger, seeded with 500 agent events. Verify the hash chain:" Enter
Sleep 700ms
Type "tamra verify" Enter
Sleep 3s

Type "# Now tamper with event #250 by hand — as a superuser, past the append-only trigger:" Enter
Sleep 700ms
Type "scripts/demo-tamper.sh 250" Enter
Sleep 6s

Type "# The DB trigger stops casual edits; the hash chain catches even a privileged one." Enter
Sleep 3s
