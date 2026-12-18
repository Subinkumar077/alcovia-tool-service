# Alcovia Assistant Tool Service

A Java 21 and Spring Boot REST service for Alcovia's AI assistant take-home assignment. It implements eight tools for students, parents and coaches, with an emphasis on authorization, privacy, deterministic business rules and safe state changes.

The service uses the supplied JSON dataset. No LLM, external database, API key or frontend is required.

## Getting started

**Prerequisites:** JDK 21 or later and Maven 3.9 or later.

From the repository root (the directory containing `pom.xml`):

```bash
mvn spring-boot:run
```

The service runs at `http://localhost:8080` by default. Open [http://localhost:8080/tools](http://localhost:8080/tools) to discover all eight tools and their argument schemas.

The original assignment files belong in the `data/` directory. They should be kept unmodified so the same baseline is available to the evaluator. If any files are missing, startup attempts to fetch them from the assignment repository; `python scripts/fetch-data.py` is also available for setup.

The optional environment variables `PORT`, `DATA_DIR`, `ACTION_LOG` and `BIND_ADDRESS` override the defaults. The default bind address is local loopback.

## API reference

All tool calls use `POST /tools/{name}` with a JSON body containing `caller_id`, `role` and `args`.

| Tool | Purpose |
| --- | --- |
| `list_students` | Discover students within the caller's authorized scope |
| `get_roadmap` | Retrieve recorded goals and milestones |
| `list_sessions` | Retrieve past, upcoming or all sessions |
| `get_progress` | Retrieve progress records within an optional date range |
| `search_faqs` | Find relevant, current, audience-appropriate FAQ answers |
| `reschedule_session` | Validate and update a future scheduled session |
| `escalate_to_coach` | Record a task for the student's assigned coach |
| `log_feedback` | Record feedback for an authorized student |

Supporting endpoints:

- `GET /tools` returns model-facing tool descriptions and JSON schemas.
- `POST /reset` restores the original session state and clears the action journal. Use only in the local evaluation environment.

### Example: list authorized students

```bash
curl -X POST http://localhost:8080/tools/list_students \
  -H 'Content-Type: application/json' \
  -d '{"caller_id":"P001","role":"parent","args":{}}'
```

Expected response for the supplied dataset:

```json
{
  "ok": true,
  "data": {
    "students": [
      {
        "student_id": "ST001",
        "name": "Ishaan Verma",
        "grade": 8,
        "coach_id": "C01",
        "status": "active"
      }
    ]
  }
}
```

### Example: reject unauthorized access

Send this JSON to `POST /tools/get_roadmap` using Postman or another HTTP client:

```json
{
  "caller_id": "P001",
  "role": "parent",
  "args": {
    "student_id": "ST002"
  }
}
```

Expected response:

```json
{
  "ok": false,
  "error": {
    "code": "forbidden",
    "message": "You are not authorized to access this resource or perform this action."
  }
}
```

The service uses structured success and error envelopes. The supported error codes are `forbidden`, `not_found`, `invalid_request` and `needs_clarification`. Tool-level business refusals and malformed JSON use a structured response with HTTP 200.

See `data/sample_calls.json` for the supplied examples.

## Architecture

The implementation is a modular monolith with a small dependency-free domain layer.

| Component | Responsibility |
| --- | --- |
| `ToolController` | HTTP request routing and error envelopes |
| `ToolService` | Tool dispatch, validation and business rules |
| `AccessPolicy` | Identity, role and student relationship checks |
| `ToolCatalog` | Tool descriptions, parameter schemas and argument validation |
| `DatasetLoader` / `Dataset` | Load and index the original JSON records |
| `FaqSearch` | Deterministic FAQ ranking, version selection and visibility |
| `ActionJournal` / `FileActionJournal` | Persist successful actions and replay session changes |

## Findings and engineering decisions

### Authorization and privacy

- Teens can access their own records; parents can access linked children; coaches can access assigned students.
- Parent and coach relationships are checked against both sides of the dataset. Name matching is restricted to authorized students before results are returned.
- Explicit response-field allowlists prevent private contact details and internal session notes from being returned. Family summaries are used for every role; internal FAQs are coach-only.
- Missing or ambiguous identifiers do not result in guessed student selections.
- The service assumes caller identity is supplied by an authenticated upstream application, as in the assignment. It validates the identity and authorization but does not implement a login system.

### Data quality and deterministic behavior

- IDs are normalized, names are trimmed and mixed source date formats are parsed.
- Identical duplicate records, including session S057, are deduplicated. Conflicting duplicate identifiers fail rather than being silently overwritten.
- Session timestamps are compared as instants, accounting for differing UTC offsets. The reference clock and time zone come from `data/meta.json`, not the system clock.
- A past session with a stale scheduled status is not treated as upcoming. Missing roadmaps return `not_found`; recognized contradictions with later progress entries return `needs_clarification`.
- Empty result collections remain empty instead of producing fabricated records.

### FAQ search and action policies

- FAQ search filters by audience and keeps the newest version of repeated questions before applying conservative lexical matching and synonyms.
- Rescheduling requires an authorized caller, an active student and an eligible future session. It enforces a 12-hour notice period on the existing session, a maximum of three successful changes per student per local calendar month, winter-break restrictions and student/mentor scheduling conflicts.
- Escalation and feedback create recorded actions, not external messages. They remain available for paused students.
- A rejected action does not modify session state or add a successful action to the journal.

### Consistency and persistence

The service synchronizes validation and mutation within one JVM to prevent concurrent requests from bypassing conflict and quota checks. Successful actions are recorded in `actions_log.jsonl` using atomic file replacement before the in-memory session state is changed.

The journal stores the caller, arguments, result and reference timestamp. On restart, the service replays session changes and restores action counters. The original dataset remains unchanged. Reset clears the journal and restores the baseline.

## Testing

Run the automated test suite:

```bash
mvn test
```

Local Maven test result:

```text
Tests run: 15, Failures: 0, Errors: 0, Skipped: 0
```

The test suite checks:

- Official sample requests and expected responses.
- Student-level authorization across teens, parents and coaches.
- Private-field redaction, role spoofing and ambiguous names.
- Mixed dates, duplicate session records, missing data and FAQ visibility.
- Rescheduling rejection, conflict detection and concurrent monthly-limit enforcement.
- Persistent action logging, restart recovery and reset behavior.
- HTTP contracts and malformed request handling.

Tests are located in `src/test/java/com/alcovia/tools/`. GitHub Actions is configured to run `mvn -B verify` on pushes and pull requests. The optional `scripts/check-core.sh` performs additional dependency-free checks in a Unix-compatible shell.

## Limitations and production considerations

- The implementation is intentionally single-instance; Java synchronization and a local JSONL journal do not coordinate multiple servers. Production deployments should use transactional shared storage.
- FAQ matching and contradiction detection are rule-based heuristics. They do not guarantee semantic understanding of arbitrary free text.
- The caller's identity must be verified by an upstream authentication layer before use outside this assignment. The reset endpoint and journal would require appropriate access controls.
- Repeated feedback or escalation submissions can create distinct actions. An idempotency-key mechanism would be useful in production.
- The reported test results measure the included tests, not the company's hidden evaluator.

## Dataset

The dataset and problem statement originate from the [Alcovia SDE internship assignment](https://github.com/gaurav-alcovia/sde-intern-take-home).
