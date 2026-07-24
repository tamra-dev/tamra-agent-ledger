# Getting started with Tamra

A hands-on tutorial: from an empty folder to a Spring AI agent whose every action is sealed into
a tamper-evident ledger — then verify it, catch a tampering, and export a portable evidence
bundle. About 15 minutes, no prior Tamra knowledge needed.

**What you'll build:** a tiny web agent with a `/chat` endpoint and a `/approve` endpoint. Adding
one dependency makes it record `LLM_CALL`, `TOOL_CALL`, and `HUMAN_APPROVAL` events into your own
Postgres, hash-chained and signed — provable later, offline.

> New to the concept? One line: ordinary logs are mutable and prove nothing when challenged; Tamra
> makes the record tamper-evident and independently verifiable. See the [README](../README.md) for
> the "why."

---

## Prerequisites

- **JDK 21** and **Maven** (`java -version`, `mvn -version`)
- **Docker** (for a throwaway Postgres)
- The **`tamra` CLI** — download the signed jar from the latest release:
  ```sh
  curl -fsSL -o tamra.jar https://github.com/tamra-dev/tamra-agent-ledger/releases/latest/download/tamra.jar
  java -jar tamra.jar --version      # tamra 0.1.0
  ```
  (Optional: verify its signature per [SECURITY.md](../SECURITY.md#verifying-a-release).)

We'll refer to the CLI as `tamra` below; either alias it or use `java -jar /path/to/tamra.jar`:
```sh
alias tamra="java -jar $(pwd)/tamra.jar"
```

---

## Step 1 — Start a Postgres ledger

Tamra stores evidence in **your** database. For the tutorial, a throwaway container:

```sh
docker run -d --name tamra-pg \
  -e POSTGRES_DB=tamra -e POSTGRES_USER=tamra -e POSTGRES_PASSWORD=tamra \
  -p 5432:5432 postgres:16-alpine
```

> **Already running Postgres on 5432?** Use another host port, e.g. `-p 55432:5432`, and change
> `5432` → `55432` in every `jdbc:...` URL below.

You don't create any tables — Tamra runs its migrations automatically on first boot.

## Step 2 — Generate a signing key

Checkpoints and evidence bundles are signed with your own Ed25519 key. `tamra keygen` is the only
sanctioned way to make one:

```sh
tamra keygen --keystore .tamra/keystore
```
This writes `.tamra/keystore/ed25519-private.pem` (owner-only, never commit it) and the public
key. Keep the whole `.tamra/` out of version control.

## Step 3 — Create the agent project

```sh
mkdir -p src/main/java/com/example/myagent src/main/resources
```

**`pom.xml`**
```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.4.1</version>
        <relativePath/>
    </parent>

    <groupId>com.example</groupId>
    <artifactId>my-agent</artifactId>
    <version>0.0.1-SNAPSHOT</version>
    <properties>
        <java.version>21</java.version>
        <spring-ai.version>1.0.9</spring-ai.version>
    </properties>

    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.ai</groupId>
                <artifactId>spring-ai-bom</artifactId>
                <version>${spring-ai.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-jdbc</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.ai</groupId>
            <artifactId>spring-ai-client-chat</artifactId>
        </dependency>
        <dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
        </dependency>

        <!-- ===== The one dependency that makes this agent produce evidence ===== -->
        <dependency>
            <groupId>dev.tamra</groupId>
            <artifactId>tamra-spring-boot-starter</artifactId>
            <version>0.1.2</version>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

**`src/main/resources/application.properties`**
```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/tamra
spring.datasource.username=tamra
spring.datasource.password=tamra

# Where the signing key from Step 2 lives (relative to where you run the app).
tamra.keystore.path=.tamra/keystore
```

**`src/main/java/com/example/myagent/MyAgentApp.java`**
```java
package com.example.myagent;

import dev.tamra.spring.HumanApprovalRecorder;
import dev.tamra.spring.TamraChatAdvisor;
import java.util.List;
import java.util.Map;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
public class MyAgentApp {
    public static void main(String[] args) {
        SpringApplication.run(MyAgentApp.class, args);
    }

    // A stub model so the tutorial needs NO API key. It answers "4" and reports one tool call,
    // so Tamra captures an LLM_CALL and a TOOL_CALL. (Swap in a real model — see the end.)
    @Bean
    ChatModel chatModel() {
        return prompt -> {
            AssistantMessage msg = new AssistantMessage(
                    "4", Map.of(),
                    List.of(new AssistantMessage.ToolCall("call-1", "function", "calculator", "{\"expression\":\"2+2\"}")));
            ChatResponseMetadata meta = ChatResponseMetadata.builder()
                    .model("stub-model").usage(new DefaultUsage(11, 7)).build();
            return new ChatResponse(List.of(new Generation(msg)), meta);
        };
    }

    // ChatClient with Tamra's capture advisor (the advisor bean comes from the starter).
    @Bean
    ChatClient chatClient(ChatModel model, TamraChatAdvisor tamraAdvisor) {
        return ChatClient.builder(model).defaultAdvisors(tamraAdvisor).build();
    }
}

@RestController
class AgentController {
    private final ChatClient chat;
    private final HumanApprovalRecorder approvals;   // the one Tamra API you call directly

    AgentController(ChatClient chat, HumanApprovalRecorder approvals) {
        this.chat = chat;
        this.approvals = approvals;
    }

    @PostMapping("/chat")
    String chat(@RequestParam String message) {
        return chat.prompt().user(message).call().content();   // -> LLM_CALL + TOOL_CALL sealed
    }

    @PostMapping("/approve")
    String approve(@RequestParam String subject, @RequestParam String decision) {
        approvals.record("session-1", "you@example.com", decision, subject);  // -> HUMAN_APPROVAL
        return "recorded: " + decision + " for " + subject;
    }
}
```

## Step 4 — Run it and produce evidence

```sh
mvn spring-boot:run
```
Watch the logs: Flyway applies migrations "1 - ledger" and "2 - checkpoints" (the schema is
created for you). Once it's up, in a second terminal:

```sh
curl -s -X POST "http://localhost:8080/chat?message=what-is-2+2"; echo
curl -s -X POST "http://localhost:8080/approve?subject=refund-42&decision=APPROVED"; echo
```

## Step 5 — Verify the ledger

```sh
tamra verify --url jdbc:postgresql://localhost:5432/tamra --user tamra --password tamra
```
```
✓ Chain VALID
  events:        3
  head sequence: 2
  head hash:     …
```
Three events (one LLM_CALL, one TOOL_CALL, one HUMAN_APPROVAL), hash-chained and intact. Peek at
what's stored — note it's **hashes, not raw prompts** (hash-only by default):
```sh
docker exec -it tamra-pg psql -U tamra -d tamra -c \
  "select sequence_number, event_type, actor, left(payload_hash,12) from evidence_events order by 1;"
```

## Step 6 — Export a portable evidence bundle

Produce a signed **Agent Tamrapatra** that verifies offline — no database, no network:

```sh
tamra export \
  --from 2020-01-01 --to 2035-01-01 --edict eu-ai-act --out my-evidence.tamrapatra \
  --keystore .tamra/keystore \
  --url jdbc:postgresql://localhost:5432/tamra --user tamra --password tamra
```
```
✓ Wrote my-evidence.tamrapatra
  events:   3 (sequence 0 to 2)
  edict:    eu-ai-act v0.1
  head:     …
  signed:   checkpoint over the segment head (Ed25519)
```

Now verify it **fully offline** — no database, no network. Note the two distinct verdicts: the
**signature** (the Ed25519 checkpoint over the head) and the **chain** (the events reproduce that
signed head):

```sh
tamra verify --bundle my-evidence.tamrapatra
```
```
✓ Signatures verified (Ed25519)
  edict:      eu-ai-act v0.1 (EU AI Act)
  signer key: … (NOT pinned — compare against the operator's key out of band)
✓ Chain VALID
  events:        3
  head sequence: 2
  head hash:     …
```

That `.tamrapatra` file is what you'd hand an auditor. They verify it themselves, pinning your key
with `--pubkey` (or by hand with `openssl` — see [verify-with-openssl.md](verify-with-openssl.md)).

## Step 7 — Catch a tampering (the whole point)

Edit a sealed event directly in the database — even as a superuser who disables the append-only
trigger — and watch verification catch it:

```sh
docker exec -i tamra-pg psql -U tamra -d tamra <<'SQL'
ALTER TABLE evidence_events DISABLE TRIGGER USER;
UPDATE evidence_events SET actor = 'agent://attacker' WHERE sequence_number = 1;
ALTER TABLE evidence_events ENABLE TRIGGER USER;
SQL

tamra verify --url jdbc:postgresql://localhost:5432/tamra --user tamra --password tamra
```
```
✗ Chain BROKEN at sequence 1
  reason: content hash mismatch: the event has been modified since it was sealed
```
The database trigger stops *casual* edits; the **hash chain** catches even a privileged one. And
notice: the bundle you exported in Step 6 **still verifies VALID** — it's independent of the now
compromised database. That's the point of portable, signed evidence.

## Tear down

```sh
docker rm -f tamra-pg      # remove the throwaway database
```

---

## Use a real LLM (optional)

Swap the stub for any Spring AI model. For example, OpenAI — add the starter and your key, and
delete the `chatModel()` bean (Spring AI auto-configures a real one):

```xml
<dependency>
  <groupId>org.springframework.ai</groupId>
  <artifactId>spring-ai-starter-model-openai</artifactId>
</dependency>
```
```properties
spring.ai.openai.api-key=${OPENAI_API_KEY}
```
Everything else — capture, verification, export — is identical. Tamra itself never needs an API
key; only your model provider does.

## Where to go next

- [usage.md](usage.md) — configuration reference and production notes (key management, DB, retention)
- [examples.md](examples.md) — more recipes (capturing your own event types, using Tamra without Spring AI) and value scenarios
- [SPEC.md](SPEC.md) — the frozen evidence format
- Run `tamra --help` (and `tamra <command> --help`) to explore `verify`, `export`, `keygen`, `anchor`
