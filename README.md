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
  - `askPermission(action)`: the human-in-the-loop gate (reads `yes`/`no` from the console)
  - `enableS3Encryption(bucket)`: the remediation action
- `CloudAgent.java`: wires the Gemini model (`gemini-2.5-flash`, 3 retries) to the agent and the tools, then runs one query. An Ollama model (`llama3.1`) is included as a commented alternative.

### Design notes

- **Approval is a tool call.** The human gate (`askPermission`) is real code that blocks on a person's answer; what is missing is making the fix tool depend on it (see below).
- **Limit, stated honestly:** today the approval is enforced by the **prompt**, not by the **code**. The system prompt tells the model to call `askPermission` before any fix, but nothing stops it from calling `enableS3Encryption` directly if it ignores or misses the instruction. Rule of thumb: *don't trust the model to enforce a rule, enforce it in the tool.*

### Planned: enforce approval in code (not implemented yet)

The remediation tool itself should refuse to run without a valid approval:

1. `askPermission(bucket, action)` asks the human. On "yes" it records an **approval** tied to that bucket and action (an in-memory map at first, a database later) with an **expiry**.
2. `enableS3Encryption(bucket)` first checks for a valid, unexpired approval for that exact bucket and action. If there is none, it returns a refusal and does nothing, whatever the model does.
3. Approval options:
   - **One-time token:** consumed on first use, so it covers exactly the action approved. Use this for destructive actions such as deleting data.
   - **Time-limited approval** (for example 30 to 60 minutes), scoped to the specific bucket and action: simpler, and acceptable for low-risk, easy-to-repeat actions such as enabling encryption. It can be reused inside its window.
4. Log every approval request, decision and use (who, what, when) in an audit trail.

### Other notes

- The cloud tools are **mocked** (hard-coded results). Real use would call the AWS SDK.
- The console `Scanner` stands in for a real approval channel (Slack, ticket, UI).

### Ideas for next steps

- Implement the in-code approval check above (token or time-limited, scoped to bucket and action)
- Call the real AWS SDK (`listBuckets`, `getBucketEncryption`)
- Audit log of every tool call and every approval decision
- Limit which tools the agent can use per role
- Tests with a fake model to check the approval flow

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
