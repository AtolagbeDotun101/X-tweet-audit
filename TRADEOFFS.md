# TRADEOFFS.md

Design decisions and their trade-offs for the tweet-audit Java implementation.

---

## Language & Framework

**Java 17 + Maven**

Java was chosen because it is widely taught in CS curricula, making this
codebase accessible to learners. The strong static typing makes every
class and method's contract explicit — useful when reading unfamiliar code.

Maven was chosen over Gradle for its conventional, predictable structure.

---

## Architecture

**Pipeline with separated layers**

```
AppConfig → TweetArchiveParser → TweetAuditor → GeminiAuditService → CsvReportWriter
```

Each class has exactly one responsibility (Single Responsibility Principle).
This makes the code easy to read and easy to test in isolation.

Trade-off: more files than a single-class script. Worth it for clarity.

---

## Concurrency Strategy

**Sequential batching (chosen)**

Tweets are processed one batch at a time with a 1-second pause between
batches to stay within Gemini's free-tier rate limits (60 req/min).

Alternative considered: Thread pool / parallel batching.
Rejected because: adds significant complexity (thread safety, error
collection, rate limit coordination) for minimal gain on a one-off task.

---

## Error Handling

**Log and continue** at the batch level; fail fast on configuration errors.

- Missing config fields → throw immediately with a clear message.
- A failed batch → log the error, fill in safe "not flagged" fallback
  results, and continue with the rest of the archive.
- Malformed Gemini JSON → parse-error fallback results for that batch.

Trade-off: under-flagging is safer than crashing. A second run can always
be done after fixing the root cause. Crashing mid-archive would lose work.

---

## Batching Strategy

**10–20 tweets per Gemini API call**

Reduces API calls by an order of magnitude vs one-per-tweet.
Keeps prompt length manageable (very long prompts degrade model quality).
Batch size is configurable in config.json.

---

## Output Format

**CSV with only flagged tweets**

Simple to open in Excel/Sheets for manual review. Including clean tweets
would add noise to the deletion workflow. The reason column aids judgment
when deciding whether to actually delete a borderline tweet.

---

## Testing

**Unit tests with Mockito mocks (no real API calls)**

Tests cover: archive parsing edge cases, prompt building, response parsing
(including malformed JSON and markdown code fences), batching logic, and
CSV output correctness.

Integration tests with real Gemini calls were intentionally omitted — they
cost money, require credentials, and are slow in CI.
