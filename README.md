# Tweet Audit (Java)

Analyse your X (Twitter) archive using the Google Gemini AI API and export a CSV of tweets flagged for deletion — based on **your own custom criteria**.

---

## Table of Contents

1. [What it does](#what-it-does)
2. [Architecture overview](#architecture-overview)
3. [Project structure](#project-structure)
4. [Prerequisites](#prerequisites)
5. [Setup & usage](#setup--usage)
6. [Configuration reference](#configuration-reference)
7. [Output format](#output-format)
8. [Running the tests](#running-the-tests)
9. [Development phases — how this was built](#development-phases--how-this-was-built)

---

## What it does

1. Reads your `tweet.js` file from the X archive download.
2. Sends tweets to Google Gemini in batches, along with your alignment criteria.
3. Parses Gemini's responses to decide which tweets to flag.
4. Writes flagged tweet URLs to a CSV file for manual review and deletion.

```
tweet.js  →  [Parser]  →  [Gemini AI]  →  [CSV Writer]  →  flagged_tweets.csv
```

---

## Architecture overview

```
com.tweetaudit
├── Main.java                    Entry point. Wires components together.
│
├── config/
│   └── AppConfig.java           Loads config.json. Validates required fields.
│
├── model/
│   ├── Tweet.java               Value object: id, fullText, createdAt
│   └── AuditResult.java         Pairs a Tweet with flagged=true/false + reason
│
├── parser/
│   └── TweetArchiveParser.java  Reads tweet.js → List<Tweet>
│
├── ai/
│   ├── GeminiClient.java        HTTP layer: POST to Gemini REST API
│   └── GeminiAuditService.java  Builds prompts, parses JSON responses
│
├── audit/
│   └── TweetAuditor.java        Splits tweets into batches, calls the AI service
│
└── output/
    └── CsvReportWriter.java     Writes flagged tweets to CSV
```

Each class has **one job**. This makes every file short and easy to read.

---

## Project structure

```
tweet-audit/
├── pom.xml                      Maven build config & dependencies
├── config.example.json          Template — copy to config.json and fill in
├── TRADEOFFS.md                 Design decisions with explanations
├── .gitignore
├── src/
│   ├── main/java/com/tweetaudit/
│   │   ├── Main.java
│   │   ├── config/AppConfig.java
│   │   ├── model/{Tweet,AuditResult}.java
│   │   ├── parser/TweetArchiveParser.java
│   │   ├── ai/{GeminiClient,GeminiAuditService}.java
│   │   ├── audit/TweetAuditor.java
│   │   └── output/CsvReportWriter.java
│   └── test/java/com/tweetaudit/
│       ├── parser/TweetArchiveParserTest.java
│       ├── audit/{GeminiAuditServiceTest,TweetAuditorTest}.java
│       └── output/CsvReportWriterTest.java
└── README.md
```

---

## Prerequisites

| Tool | Version | Why |
|------|---------|-----|
| Java JDK | 17+ | `record` syntax, `Files.readString`, `List.of` |
| Maven | 3.8+ | Build tool and dependency manager |
| Gemini API key | — | From [Google AI Studio](https://aistudio.google.com/app/apikey) |
| X data archive | — | From Settings → Your Account → Download archive |

Check your versions:
```bash
java -version
mvn -version
```

---

## Setup & usage

### Step 1 — Get your X archive

1. Log in at x.com
2. Go to: **More → Settings → Your Account → Download an archive of your data**
3. Verify your identity
4. Wait 24–48 hours for the download email
5. Extract the ZIP file somewhere on your machine

### Step 2 — Get a Gemini API key

1. Visit https://aistudio.google.com/app/apikey
2. Click **Create API key**
3. Copy the key (you'll paste it into config.json)

### Step 3 — Clone and build

```bash
git clone <this-repo>
cd tweet-audit
mvn package -DskipTests    # compiles and packages into a fat JAR
```

### Step 4 — Create your config file

```bash
cp config.example.json config.json
```

Edit `config.json` with your values:

```json
{
  "archivePath": "/Users/you/Downloads/twitter-archive/data/tweet.js",
  "geminiApiKey": "AIzaSy...",
  "twitterUsername": "yourhandle",
  "outputCsvPath": "flagged_tweets.csv",
  "batchSize": 10,
  "criteria": {
    "forbiddenWords": ["crypto", "NFT"],
    "professionalCheck": true,
    "tone": "respectful and thoughtful",
    "excludePolitics": false,
    "additionalInstructions": "Flag tweets where I'm complaining."
  }
}
```

### Step 5 — Run

```bash
java -jar target/tweet-audit-1.0.0.jar config.json
```

You'll see progress logs like:
```
[main] INFO  - Tweet Audit starting up...
[main] INFO  - Parsed 1247 tweets from archive.
[main] INFO  - Starting audit of 1247 tweets in batches of 10.
[main] INFO  - Processing batch 1/125 (10 tweets)...
[main] INFO  - Batch 1 complete: 2/10 tweets flagged.
...
[main] INFO  - Audit complete.
[main] INFO  - Total tweets reviewed : 1247
[main] INFO  - Total tweets flagged  : 43
[main] INFO  - Total tweets clean    : 1204
```

### Step 6 — Review and delete

Open `flagged_tweets.csv` in Excel or Google Sheets, visit each URL, and manually delete the tweets you agree should go.

---

## Configuration reference

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `archivePath` | string | ✅ | Path to `tweet.js` in your extracted X archive |
| `geminiApiKey` | string | ✅ | Your Gemini API key |
| `twitterUsername` | string | ✅ | Your X handle (no @), used to build tweet URLs |
| `outputCsvPath` | string | ✅ | Where to write the output CSV |
| `batchSize` | int | ❌ | Tweets per API call (default: 10) |
| `criteria.forbiddenWords` | string[] | ❌ | Words that auto-trigger a flag |
| `criteria.professionalCheck` | bool | ❌ | Flag unprofessional tweets |
| `criteria.tone` | string | ❌ | Desired tone description |
| `criteria.excludePolitics` | bool | ❌ | Flag political tweets |
| `criteria.additionalInstructions` | string | ❌ | Free-form extra rules for Gemini |

---

## Output format

```csv
tweet_url,deleted,reason
https://x.com/yourhandle/status/123456789,false,"Contains forbidden word: crypto"
https://x.com/yourhandle/status/987654321,false,"Unprofessional tone detected"
```

- **tweet_url** — direct link to the tweet
- **deleted** — always `false` initially; update to `true` after you delete it
- **reason** — Gemini's explanation, useful for borderline cases

---

## Running the tests

```bash
mvn test
```

All tests use mocks — no real API calls, no cost, no internet required.

```
[INFO] Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
```

---

## Development phases — how this was built

This section documents the **order of development** — what was built first, why, and what each phase unlocks for the next one. Reading this helps you understand how to approach a project like this from scratch.

---

### Phase 1 — Understand the problem and design the data model

**What to do first:**
Before writing any code, understand what data flows through the system.

- Read the X archive format: open `tweet.js` in a text editor and examine the structure.
- Identify the fields you need: `id`, `full_text`, `created_at`.
- Define your output format: tweet URL + deletion flag.

**Files created in this phase:**
- `model/Tweet.java` — what a tweet looks like in code
- `model/AuditResult.java` — what the verdict for one tweet looks like

**Why first?**
Everything else depends on these shapes. The parser produces `Tweet` objects. The AI service consumes them. The CSV writer consumes `AuditResult` objects. Getting the data model right first means every subsequent class has a clear contract to work toward.

**Key concepts to study:** Value objects, immutability, the Builder pattern.

---

### Phase 2 — Configuration loading

**What to do next:**
Define how the application will be configured before writing any logic.

- Design `config.example.json` with all the fields you know you'll need.
- Write `AppConfig.java` to load it and validate that required fields are present.

**Files created in this phase:**
- `config/AppConfig.java`
- `config.example.json`

**Why second?**
Almost every class needs configuration (the archive path, the API key, the batch size). Defining configuration early means you never write "magic strings" inside your logic — all settings flow in from the config. It also forces you to think through what the user needs to provide.

**Key concepts to study:** Jackson `@JsonProperty`, validation, static factory methods.

---

### Phase 3 — Archive parsing

**What to do next:**
Write the code that reads the raw archive file and produces the data model from Phase 1.

- Examine `tweet.js` — notice the `window.YTD.tweets.part0 = [...]` JavaScript wrapper.
- Write the string-stripping logic to get valid JSON.
- Parse with Jackson and map to `Tweet` objects.

**Files created in this phase:**
- `parser/TweetArchiveParser.java`
- `parser/TweetArchiveParserTest.java` ← write the test alongside the code

**Why third?**
You can test this completely without an API key or internet access. Write it, run the tests, get it right, then move on. This is the "read input" phase of the pipeline.

**Key concepts to study:** `Files.readString`, Jackson `JsonNode` tree model, `@TempDir` in JUnit 5.

---

### Phase 4 — AI service layer

**What to do next:**
Build the two-class AI layer: the HTTP client and the prompt/response service.

Build `GeminiClient` first:
- Just handles the HTTP request/response with OkHttp.
- Returns a raw string. No tweet logic at all.

Then build `GeminiAuditService`:
- Builds the structured prompt (role + criteria + tweets + format instructions).
- Calls `GeminiClient`.
- Parses the JSON response back into `AuditResult` objects.
- Handles edge cases: malformed JSON, unexpected code fences.

**Files created in this phase:**
- `ai/GeminiClient.java`
- `ai/GeminiAuditService.java`
- `audit/GeminiAuditServiceTest.java` ← mock the GeminiClient, no real calls

**Why fourth?**
This is the most complex layer. By this point your data model and config are solid, so you can focus purely on the AI interaction. Splitting it into two classes (HTTP + logic) means you can test all the prompt engineering and response parsing without ever hitting the network.

**Key concepts to study:** OkHttp `RequestBody`, Jackson `ObjectNode`, Mockito `@Mock` + `when().thenReturn()`, prompt engineering (role/task/format).

---

### Phase 5 — Orchestration (batching loop)

**What to do next:**
Write the coordinator that splits all tweets into batches and sends each batch to the AI service.

- Implement the `splitIntoBatches` helper — a small, testable pure function.
- Add error recovery: if one batch fails, log it and continue.
- Add progress logging and a final summary.

**Files created in this phase:**
- `audit/TweetAuditor.java`
- `audit/TweetAuditorTest.java` ← verify batch count arithmetic

**Why fifth?**
At this point the AI service works correctly for a single batch. The orchestrator's only job is iteration and error recovery — simpler to reason about once the per-batch logic is proven.

**Key concepts to study:** `List.subList()`, `Math.min()`, `Thread.sleep()`, Mockito `verify(times(n))`.

---

### Phase 6 — Output writing

**What to do next:**
Write the CSV report writer.

- Write the header and one row per flagged tweet.
- Handle CSV quoting for reasons that contain commas.
- Filter out clean tweets — only write flagged ones.

**Files created in this phase:**
- `output/CsvReportWriter.java`
- `output/CsvReportWriterTest.java`

**Why sixth?**
This is the simplest class — pure file I/O with no external dependencies. Saving it for last means you can test it in total isolation with `AuditResult` objects you construct manually.

**Key concepts to study:** `BufferedWriter`, `Files.newBufferedWriter`, CSV quoting rules (`"` → `""`), `Stream.filter()`.

---

### Phase 7 — Wiring it all together

**What to do last:**
Write `Main.java` to instantiate all the components and call them in order.

- Validate command-line arguments.
- Load config.
- Create instances (manual dependency injection: pass dependencies through constructors).
- Run the pipeline.
- Map each exception type to a useful error message and exit code.

**Files created in this phase:**
- `Main.java`
- `README.md` (this file)
- `TRADEOFFS.md`
- `.gitignore`

**Why last?**
Main.java is just glue. Every component was built and tested independently before this point. The final assembly is straightforward because all the hard work is already done and verified.

**Key concepts to study:** Exit codes (`System.exit()`), try-catch for different exception types, dependency injection by constructor.

---

### Summary: the right order to build things

```
1. Data model (Tweet, AuditResult)         → defines the "shape" of data everywhere
2. Configuration                            → removes magic strings from all logic
3. Input parsing                            → testable without API access
4. AI service layer (HTTP + prompt logic)   → most complex; test with mocks
5. Orchestration (batching loop)            → iteration over a proven per-batch service
6. Output writing                           → pure I/O, simplest class, save for last
7. Main entry point                         → glue everything together once it all works
```

The principle: **build from the inside out**. Start with the data that flows through the system, build the transformations (parse → audit → write) in order, and only wire it all together at the end.
