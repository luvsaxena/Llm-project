# Llm-project: LLM experiments with LangChain4j

Small Java experiments with LLMs using [LangChain4j](https://github.com/langchain4j/langchain4j) 0.35.0. The main one is a **tool-calling agent with a human in the loop**: a cloud security auditor that must ask a person before it changes anything.

## What is in here

| Package | What it is |
|---|---|
| `cloudinfraautitoragent` | Tool-calling agent with human approval (the main project) |
| `Rag` | Minimal RAG demo with local models (Ollama) |
| `piimasking` | Prompt-only PII masking example |

## 1. Cloud Security Auditor agent (human in the loop)

**Idea:** the model decides which tools to call. Read-only checks run freely. Any fix needs a yes from a human first.

### Flow

1. The user asks: *"Check my cloud buckets and tell me if I have any security risks."*
2. The model calls `checkS3Buckets()` and sees which buckets are unencrypted.
3. On finding a risk, it must call `askPermission(description)`. The system prompt forbids asking in plain text.
4. The console shows `[ACTION REQUIRED]` and waits for `yes` or `no`. The tool returns `true` or `false` to the model.
5. If approved, the model calls `enableS3Encryption(bucket)`. If denied, it only reports.
6. The model writes the final summary.

### Files

- `CloudArchitectAgent.java`: the agent interface. A LangChain4j `AiServices` proxy with a `@SystemMessage` that sets the role (Cloud Security Auditor) and the rule "call `askPermission` before any fix, then wait for its result".
- `CloudInfrastructureTools.java`: the tools, each annotated with `@Tool`:
  - `checkS3Buckets()`: lists buckets and encryption status
  - `isMultiAzEnabled(service)`: Multi-AZ check
  - `askPermission(bucket, action)`: the human-in-the-loop gate, returns a one-time token or `DENIED`
  - `enableS3Encryption(bucket, token)`: the remediation action, refuses without a valid token
- `ApprovalService.java`, `AuditLog.java`, `Approver.java`, `ConsoleApprover.java`: approval tokens, audit trail and the human channel.
- `CloudAgent.java`: wires the Gemini model (`gemini-2.5-flash`, 3 retries) to the agent and the tools, then runs one query. An Ollama model (`llama3.1`) is included as a commented alternative.

### Design notes

- **Approval is a tool call.** The human gate (`askPermission`) is real code that blocks on a person's answer, and the fix tool depends on its result (see below).
- **Rule of thumb:** *don't trust the model to enforce a rule, enforce it in the tool.* The system prompt still tells the model what to do, but the fix tool itself checks the approval (see below), so a model that ignores the prompt cannot change anything.
- **Limits, stated honestly:** tokens live in memory (lost on restart, not shared across instances), and the cloud tools are mocked, so this is a prototype of the control, not a production system.

### Approval enforced in code (implemented)

The fix tool refuses to run without a valid approval, whatever the model does:

1. `askPermission(bucket, action)` asks the human through an `Approver` (console today). On "yes" it returns a **one-time token**; on "no" it returns `DENIED`. The action is a fixed value (`ENABLE_ENCRYPTION`), not free text, so the human sees exactly what will run.
2. The token is only a random key (32 bytes from `SecureRandom`). What it allows (bucket, action, expiry, default 2 minutes) is kept on the server side in `ApprovalService`, in an in-memory `ConcurrentHashMap`.
3. `enableS3Encryption(bucket, token)` calls `consume`, which removes the token from the map and checks it in one step (`remove` is atomic, so a token cannot be used twice). It refuses if the token is unknown or already used, expired, or issued for another bucket or action. A token used for the wrong bucket is burned too, so the human must be asked again.
4. `AuditLog` appends one JSON line per event to `audit.log`: approval granted, approval denied, token used, token refused (time, bucket, action, reason). Only the first few characters of a token are written, never the whole token.

### Tests (no LLM needed)

`ApprovalServiceTest` and `CloudInfrastructureToolsTest` call the tools directly, the way the model would, with a fake `Approver` and a controllable `Clock`:

- fix without a token is refused, even if the model skips `askPermission`
- an approved fix works once, the second use is refused
- a token for one bucket cannot fix another
- an expired token is refused
- "no" from the human gives no token
- the audit log has every event and never the full token

```bash
mvn test
```

### Other notes

- The cloud tools are **mocked** (hard-coded results). Real use would call the AWS SDK.
- The console `Scanner` stands in for a real approval channel (Slack, ticket, UI).

### Ideas for next steps

- Call the real AWS SDK (`listBuckets`, `getBucketEncryption`)
- Audit log of every tool call (approvals and refusals are already logged; read-only tool calls are not)
- Keep tokens in a shared store (Redis or a database) so they survive a restart and work across several instances
- Limit which tools the agent can use per role
- Real approval channel (Slack, ticket or UI) instead of the console

## 2. RAG demo (`Rag/RAGProject.java`)

A minimal retrieval-augmented generation example, fully local:

- Chat model: Ollama `llama3.2`; embedding model: Ollama `nomic-embed-text`
- Store: `InMemoryEmbeddingStore`, one hand-written text segment
- `EmbeddingStoreContentRetriever` feeds the retrieved text into an `AiServices` assistant that is told to answer only from the context and say "don't know" otherwise

It is a starting point. A fuller RAG assistant (document loading, chunking, top-K retrieval over many files) is a separate project.

## 3. PII masking (`piimasking/PiiMasker.java`)

Prompt-only masking with Gemini: the model replaces names, phones and emails with `[NAME]`, `[PHONE]`, `[EMAIL]`. It is a demo. LLM masking is not reliable enough for compliance on its own; use rules or a dedicated PII detector for that, with the model as a second check.

## Run it

Requirements: Java 23 (see `pom.xml`), Maven.

```bash
export GEMINI_API_KEY=<your key>     # for the agent and PII masker
mvn compile exec:java -Dexec.mainClass=cloudinfraautitoragent.CloudAgent
```

For the RAG demo, run Ollama locally and pull the models first:

```bash
ollama pull llama3.2
ollama pull nomic-embed-text
mvn compile exec:java -Dexec.mainClass=Rag.RAGProject
```

If `exec:java` is not set up in your Maven config, run the `main` methods from your IDE.

## Stack

Java 23, LangChain4j 0.35.0 (`langchain4j`, `-google-ai-gemini`, `-open-ai`, `-ollama`), SLF4J, Gemini 2.5 Flash, Ollama.
