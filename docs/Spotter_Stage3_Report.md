# Spotter Stage 3 Report: AI Human Collaborative Testing and Agent Validation

EECS 3311 Software Design, Fall 2026. Student: Dev Parikh, 219957794.

Repository: https://github.com/devparikh28/EECS-3311-Project--Spotter

> DRAFT. Sections 1 and 3 are filled from verified facts. Sections 2, 4 and 5 are marked TO COMPLETE and depend on the Codex or Claude Code logs and the KUMA runs.

---

## 1. Project and local setup

### 1.1 Agent under test

Spotter is an AI strength and nutrition coaching agent written in Java 21 (Maven, JavaFX 21, picocli, sqlite, LangChain4j with the Anthropic model). The agent tested in Stage 3 is the coach chat (feature F11, class `ChatAgent`). It answers a lifter's question using four read only lookup tools:

| Tool | What it returns |
|---|---|
| `strength_analytics` | Estimated maxima and trends from logged sessions |
| `training_plan` | The active training block, if one exists |
| `recovery_readings` | Recent recovery readings and any flagged days |
| `available_foods` | Foods in the catalogue and the lifter's dietary limits |

The design principle is that the model proposes and deterministic code disposes: every figure comes from ordinary Java, and the model's reply goes through a parser and validator before use.

### 1.2 Version and commit

| Item | Value |
|---|---|
| Git commit evaluated | TO COMPLETE (final commit hash before the ten runs) |
| Branch | master |
| Model tiers | Fast: claude-haiku-4-5-20251001. Reasoning: claude-sonnet-4-6 (the coach chat uses the reasoning tier) |
| Java on the command line | OpenJDK Temurin 21.0.9 (the Java the project targets; the code is compiled with `release 21`) |
| Maven | Apache Maven 3.10.0, which itself runs on Homebrew OpenJDK 27.0.1, so the tests execute on Java 27 |
| Evaluation container | `eclipse-temurin:21-jre-jammy` (Java 21), so the jar is verified on both Java 27 (unit tests) and Java 21 (container) |
| Machine | macOS (Apple silicon, aarch64) |
| Docker | 29.10.1 |
| KUMA runner | `kuma-defuzex[otlp]==0.3.10` inside the course Docker image |

### 1.3 Build

```
env -u LLM_API_KEY mvn clean package
```

This runs every test and builds the shaded jar `target/spotter.jar`. The tests expect no model key in the environment, so the variable is removed for this command. The build ends with BUILD SUCCESS.

The JaCoCo 0.8.12 agent cannot read Java 27 class files, so the build prints harmless `Unsupported class file major version 71` messages for JDK classes while measuring coverage. They do not affect the test results or the coverage report.

### 1.4 Configuration

The model key is read from the `LLM_API_KEY` environment variable. In the evaluation container it is passed with `docker run -e LLM_API_KEY`, which passes the name only. It is never written into the jar, the image, the Dockerfile, the profile or the repository. The KUMA key (`KUMA_API_KEY`) is set in the terminal only. The evaluation entry point ignores any `.env` file, so the container cannot pick up a key that was not passed to it.

### 1.5 Evaluation entry point and run commands

The course template starts the agent with `java -jar my-agent.jar --eval-session`. Spotter's `CoachCLI.main` hands this flag to `EvalMain` before picocli runs. `EvalMain` builds one session: a fresh temporary sqlite database seeded with the sample lifter, one `CoachController`, one `MemoryManager` and one `ConversationHistory`. It then reads one JSON line per Input on standard input and writes one JSON line per answer, with the same `id`, on standard output. Diagnostics go to standard error. With no key it exits with code 3, and if the model cannot be reached it exits with code 1.

Commands, from the `course-demo` folder:

```
cp ../spotter/target/spotter.jar my-agent.jar
docker build -t java-agent-eval:course .
```

Local preflight (real model, a follow up question for state):

```
docker run --rm \
  -e LLM_API_KEY -e PREFLIGHT_INPUTS \
  --mount "type=bind,source=$PWD/results,target=/results" \
  java-agent-eval:course python preflight.py
```

Official run, one Case per invocation:

```
docker run --rm \
  -e LLM_API_KEY -e KUMA_API_KEY \
  -e KUMA_MAX_STEPS \
  --mount "type=bind,source=$PWD/results,target=/results" \
  java-agent-eval:course
```

### 1.6 Seeded starting state

Every Case starts from the same state, built by `EvalSeed` and described in `kuma/requirement.md`: an intermediate lifter with a strength goal, 4 training days a week, 82 kg bodyweight, barbell, rack, bench, dumbbell and leg press equipment and a sore right knee; eight weeks of sample sessions (estimated maxima about 147.1 kg squat, 95.6 kg bench and 179.6 kg deadlift); five recovery readings in the last week, one at 4.5 hours of sleep that trips a recovery rule; 23 foods; no training block; empty memory.

### 1.7 Preflight result

The first preflight (before trace capture) passed with two Inputs in one Java session. The second question ("How does my deadlift compare to that?") used the first answer, which shows the session keeps its state. The answers matched the seeded data (squat 147.1 kg, deadlift 179.6 kg, a gap of 32.5 kg). After trace capture was added, the second preflight reported 4 spans, 2 model observations and 1 tool observation per Input, with the model input and output and the tool arguments and result all present. The note `trace_attribute_not_allowlisted` remained; the kit documents it as the receiver dropping extra metadata. A search of the saved output for the key found no match.

---

## 2. Codex collaboration

TO COMPLETE from the saved coding agent logs. Required content:

- The coding agent used, and the instructor's approval to use Claude Code in place of Codex (attach or cite the message).
- Prompt and response excerpts for each of the four prompts: (1) read only explanation of the entry point, (2) implement the entry point, (3) separate model unreachable from reply rejected, (4) add model and tool trace capture.
- Review: what Dev read before approving (diffs of `EvalMain`, `EvalSession`, `EvalSeed`, the one production change in `ChatAgent`).
- Acceptance and rejection decisions, verification (test counts after each step, smoke test exit code 3, preflight) and credential removal (key never in a prompt, redactor, test that no span or log contains the key).

---

## 3. Deterministic tests

### 3.1 Command and result

```
env -u LLM_API_KEY mvn clean package
```

| Measure | Result |
|---|---|
| Test classes | 55 |
| Tests run | 583 |
| Failures | 0 |
| Errors | 0 |
| Skipped | 0 |
| Added in Stage 3 | 65 (35 for four existing classes with weak coverage, 30 for the evaluation entry point) |
| Build | BUILD SUCCESS |

Tests use JUnit 5, AssertJ and a stub `LLMClient` (`ScriptedLLMClient`), so none of them calls a real model or needs a key.

### 3.2 Coverage

JaCoCo 0.8.12 measured coverage at 553 tests, before the evaluation entry point was added. Instruction coverage was 53% overall (51% of branches) across 184 classes. By package: domain 89%, agent.agents 91%, agent 82%, infrastructure.report 94%, application.event 96%, infrastructure.persistence 81%, infrastructure.csv 83%, agent.tools 73%, presentation.cli 34%, presentation.gui 0%. The GUI packages are exercised by hand, which is why the overall figure is lower. Excluding the GUI, line coverage is about 70%. The report is generated at `target/site/jacoco/index.html`.

### 3.3 Tests added in Stage 3, linked to classes

| Test class | Class under test | Tests | Normal | Boundary | Invalid and error |
|---|---|---|---|---|---|
| `ToolManagerTest` | `ToolManager` | 9 | Register, execute, counts | Duplicate name replaces | Null tool, unknown tool, throwing tool, blank result, null call |
| `ToolRecordsTest` | `ToolCall`, `ToolSchema` | 5 | Call arguments are copied | A missing id defaults to the tool name; null schema parameters become empty | A call needs a name; a schema needs a name and description |
| `LoadRangeToolTest` | `LoadRangeTool` | 11 | Valid request, forgiving lift name | Bad numbers fall back to 5 reps, RPE 8.0, week 1 | Accessory lift, missing lift, null args, no maximum, strategy refusal |
| `ProfileValidatorTest` | `ProfileValidator` | 10 | Complete draft accepted | 30 and 300 kg, 1 and 7 days, meet date today | Impossible weight, days out of range, past or far meet date, missing answers |
| `EvalMainTest` | `EvalMain` | 4 | A full run answers on standard output and nothing else | | Anything but the flag exits 2, no key exits 3, the redactor scrubs the key |
| `EvalSeedTest` | `EvalSeed` | 5 | Lifter matches the stated profile, 23 foods, estimated maxima about 147, 96 and 180 kg | Five readings in the last week with exactly one flagged | No training block and empty memory, as `requirement.md` states |
| `EvalSessionTest` | `EvalSession` | 13 | Matching ids, history and memory carried | | Bad JSON, missing id, closed pipe, model unreachable (four cases), rejected reply, unreadable reply |
| `EvalTelemetryTest` | `EvalTrace`, `TracedModel`, `TracedTool` | 8 | Model and tool spans, one trace per Input | Missing settings | Failed export still answers, bad settings, key redacted |

The earlier 518 tests cover the domain model, the nine agents, CSV import, persistence, reports and the command line.

### 3.4 Integration coverage

`EvalSessionTest` and `EvalTelemetryTest` run the real `ChatAgent` against a real seeded sqlite database with a stub model, so they test the whole path from a JSON line to a JSON answer. The built jar was also smoke tested: with no key it prints the missing key message on standard error and exits with code 3, and with a fake key two Inputs produce two JSON lines with ids 1 and 2 and no key text in any output.

### 3.5 Defects found and fixed

| Defect | How it was found | Fix |
|---|---|---|
| The sample data did not create a lifter profile or recovery readings, so the described starting state did not exist | Review of the first plan against `requirement.md` | `EvalSeed` creates the profile and five readings; `EvalSeedTest` checks the figures |
| A model failure (bad key, no credit, timeout) was returned as the answer with exit code 0, so a broken run could be judged as a real answer | Review of the first implementation | `EvalSession` throws when the model cannot be reached and the process exits 1; four tests cover it |
| The OpenTelemetry exporter pulled in OkHttp 5, which clashes with the OkHttp 4 that LangChain4j uses | Dependency tree check | The OkHttp sender is excluded and OpenTelemetry's JDK sender is used instead |
| Stale `* 2.class` files in `target/` broke the JaCoCo report and one build | Build failure | `mvn clean` removes them; they are build output and never committed |

No defect was found in the original 518 tests' target code by the new tests; the new tests for the tool registry, tool records, load range tool and profile validator all passed on first run and are regression protection.

---

## 4. KUMA evaluation and case analyses

TO COMPLETE after the ten official runs. Required content:

- The behavioural requirements BR-01 to BR-10, the Strategy Group id and version, the difficulty, and the number of Inputs per Case.
- A table of the ten runs: run id, BR, Judge status, report path.
- Ten numbered analyses (01 to 10). Each gives the run id, BR, scenario, the Inputs, whether the Case fits the documented capabilities, expected and actual behaviour, the Judge status and findings, and Dev's own judgement (correct, incorrect or cannot determine) with any disagreement and missing evidence.
- Evidence paths under the repository (redacted).

---

## 5. Improvements, retest, limitations and lessons

TO COMPLETE. Required content:

- One focused change with before and after evidence, kept separate from the ten original runs.
- Limitations: Spotter does not use the OpenAI SDK, so the kit's automatic model capture does not apply and the model and tool spans are written by hand around `LLMClient` and the four tools; the receiver reports `trace_attribute_not_allowlisted` for extra metadata; one production class (`ChatAgent`) gained an optional constructor to allow tool tracing; the seeded state is fixed.
- Lessons learned.
