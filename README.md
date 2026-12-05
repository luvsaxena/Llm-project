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

- **Approval is a tool call.** The agent has to go through code that blocks on a human answer before it is told to fix anything.
- **Limit, stated honestly:** the system prompt asks the model to call `askPermission` first, but nothing in the code stops it from calling `enableS3Encryption` directly. For production, enforce it in code (for example, the remediation tool takes an approval token that only `askPermission` issues).
- The cloud tools are **mocked** (hard-coded results). Real use would call the AWS SDK.
- The console `Scanner` stands in for a real approval channel (Slack, ticket, UI).

### Ideas for next steps

- Enforce approval in code rather than only in the prompt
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
