# Spotter: An AI Strength and Nutrition Coaching Agent

EECS 3311 Software Design, Fall 2026 course project, York University.

Spotter imports a lifter's training history and recovery data, computes strength metrics deterministically, and uses an LLM agent to plan training blocks, adapt sessions to recovery, substitute unavailable exercises, plan meet attempts, suggest meals against remaining macros, and answer coaching questions. It has a JavaFX dashboard with eight screens, a floating Ask coach drawer, light and dark themes, a guided tour and PDF and CSV report export, and a picocli command line with the same features.

The principle the design rests on is that the model proposes and deterministic code disposes. Every figure a lifter trains off is calculated in ordinary Java. No model output reaches the domain model without passing a parser and a validator.

## Project stages

| Stage | Description | Report | Status |
|---|---|---|---|
| Stage 1 | Design: features, class diagram, use cases, sequence diagrams | [Stage 1 report](docs/Spotter_Stage1_Report.md) | Complete, submitted |
| Stage 2 | Implementation of all 14 features, 4 new features and 8 design patterns, 510 tests | [Stage 2 report](docs/Spotter_Stage2_Report.md), [PDF](stage2-report.pdf) | Complete |
| Stage 3 | AI human collaborative testing and agent validation with KUMA | [Stage 3 report](docs/Spotter_Stage3_Report.md), [PDF](stage3-report.pdf) | Complete. 584 tests, ten official KUMA runs, one improvement and retest; see Stage 3 below |

**Student:** Dev Parikh, 219957794

## Stage 2: build, run and demo

The full write up is the [Stage 2 report](docs/Spotter_Stage2_Report.md). It maps every feature to its classes and methods, shows the updated class diagrams, records the design changes and their reasons, and indexes the demonstration videos. Supporting documents are listed under Project documents below.

## Prerequisites

- JDK 21
- Maven 3.9 or newer
- An Anthropic API key, optional. Without one everything deterministic still works.

More detail is in [SETUP.md](SETUP.md).

## Install dependencies and build

```
mvn -q compile
mvn test
```

The 510 tests use a scripted model client, so they need no network and no key.

## Local configuration (API key)

1. Copy the template: `cp .env.example .env`
2. Open `.env` and replace `YOUR_LOCAL_API_KEY_HERE` with your own key.
3. The two models are set by `LLM_MODEL` (Haiku, for choosing and short checked answers) and `LLM_MODEL_REASONING` (Sonnet, for writing whole blocks). Cost rates are `LLM_INPUT_PER_MILLION` and `LLM_OUTPUT_PER_MILLION`.

`.env` is git ignored and must stay that way. The database defaults to `spotter.db` and can be moved with `SPOTTER_DB_PATH`.

## Launch

Graphical dashboard:

```
mvn javafx:run
```

Command line:

```
mvn -q package
java -jar target/spotter.jar status
```

Guided tour of every screen, started automatically:

```
SPOTTER_TOUR=1 mvn javafx:run
```

## Safe sample data (try it without any real data)

```
java -jar target/spotter.jar seed
```

`seed` loads a sample lifter with twenty sessions, recovery readings, foods and the standard exercises. The `sample-data/` folder has three small synthetic files for the import paths, with the commands that use them in `sample-data/README.md`: `hevy-export-sample.csv`, `whoop-export-sample.csv` and `programme-sample.csv`.

## Example usage (CLI)

```
spotter status
spotter seed
spotter import sample-data/hevy-export-sample.csv
spotter import sample-data/whoop-export-sample.csv
spotter analytics squat
spotter recovery --weeks 4
spotter checkin --soreness 3 --energy 4 --sleep 7
spotter attempts squat --explain
spotter testday squat
spotter plan --weeks 4 --days 4 --trace
spotter substitute "Back Squat" --load 140
spotter adjust --fallback
spotter meal --calories 900
spotter review --revise
spotter adopt --keep --start 2026-11-09 --entry "1/1 Back Squat 5x5@120"
spotter ask --input task.txt
```

Add `--trace` to any agent command to see every tool call, every refused proposal and the reason, and the tokens and cost of the run. Add `--demo` to use a prepared reply instead of the API, and `--json` for machine readable output.

Nine of the sixteen commands never call a model.

## Features and where they live

| ID | Feature | Main classes | Report |
|---|---|---|---|
| F01 | Lifter Profile and Constraints | `LifterProfile`, `ProfilePanel`, `ProfileRepository` | [Report](docs/Spotter_Stage2_Report.md#f01--lifter-profile-and-constraints) |
| F02 | Workout Logging and Import | `DataSource`, `HevyCsvAdapter`, `GenericCsvAdapter`, `CsvImportService`, `ImportPanel` | [Report](docs/Spotter_Stage2_Report.md#f02--workout-logging-and-import) |
| F03 | Recovery Input | `WhoopCsvAdapter`, `RecoveryDay`, `RecoveryRuleEngine`, `CheckInCommand` | [Report](docs/Spotter_Stage2_Report.md#f03--recovery-input) |
| F04 | Strength Analytics | `StrengthAnalytics`, `RPEChart`, `AnalyticsPanel` | [Report](docs/Spotter_Stage2_Report.md#f04--strength-analytics) |
| F05 | Training Block Generation | `BlockGenerationAgent`, `CoachAgent`, `PlanValidator`, `ProgressionStrategy` | [Report](docs/Spotter_Stage2_Report.md#f05--training-block-generation) |
| F06 | Equipment Substitution | `SubstitutionAgent`, `Substitution`, `SwapExerciseCommand` | [Report](docs/Spotter_Stage2_Report.md#f06--equipment-substitution) |
| F07 | Recovery Aware Session Adjustment | `AdjustmentAgent`, `RecoveryRuleEngine`, `ApplyAdjustmentCommand` | [Report](docs/Spotter_Stage2_Report.md#f07--recovery-aware-session-adjustment) |
| F08 | Max Testing and Attempt Planning | `AttemptCalculator`, `AttemptRationaleAgent`, `TestDayPlan` | [Report](docs/Spotter_Stage2_Report.md#f08--max-testing-and-attempt-planning) |
| F09 | Macro Targets and Adherence Tracking | `MacroTracker`, `MacroTarget`, `NutritionPanel` | [Report](docs/Spotter_Stage2_Report.md#f09--macro-targets-and-adherence-tracking) |
| F10 | Meal Suggestion | `MealSuggestionAgent`, `FoodCatalog`, `FoodDBTool` | [Report](docs/Spotter_Stage2_Report.md#f10--meal-suggestion) |
| F11 | Coaching Chat with Memory | `ChatAgent`, `MemoryManager`, `ConversationHistory`, `CoachPanel` | [Report](docs/Spotter_Stage2_Report.md#f11--coaching-chat-with-memory) |
| F12 | Plan Adherence and Progression Review | `PlanAdherence`, `ProgressionAgent`, `ApplyProgressionCommand` | [Report](docs/Spotter_Stage2_Report.md#f12--plan-adherence-and-progression-review) |
| F13 | Guided Onboarding | `OnboardingAgent`, `ProfileDraft`, `ProfileValidator` | [Report](docs/Spotter_Stage2_Report.md#f13--guided-onboarding) |
| F14 | Adopt an Existing Programme | `AdoptCommand`, `ProgrammeParserAgent`, `ProgrammeImportService` | [Report](docs/Spotter_Stage2_Report.md#f14--adopt-an-existing-programme) |
| N01 | Training Report Export (new) | `ReportBuilder`, `ReportWriter`, `PdfReportWriter`, `CsvReportWriter`, `ReportPanel` | [Report](docs/Spotter_Stage2_Report.md#n01--training-report-export) |
| N02 | Ask Coach Drawer (new) | `DashboardApp`, `CoachPanel`, `ChatAgent` | [Report](docs/Spotter_Stage2_Report.md#n02--ask-coach-drawer) |
| N03 | Light and Dark Themes (new) | `ThemePreference`, `spotter.css` | [Report](docs/Spotter_Stage2_Report.md#n03--light-and-dark-themes) |
| N04 | Guided Tour (new) | `GuidedTour`, `DashboardApp.buildTour` | [Report](docs/Spotter_Stage2_Report.md#n04--guided-tour) |

Patterns: Facade (`CoachController`), Strategy (`LLMClient`, `ProgressionStrategy`), Template Method (`CoachAgent`), Adapter (`DataSource`), Factory Method (`DataSourceFactory`, `ProgressionStrategyFactory`), Decorator (`CachingLLMClient`, `RecordingLLMClient`), Observer (`EventBus`), Command (`PlanEditCommand`), with Builder and Repository as supporting patterns.

Layers: `presentation` (CLI and JavaFX), `application` (Facade, event bus, plan commands), `domain`, `agent` and `infrastructure`, under `src/main/java/ca/yorku/eecs3311/spotter`.

## Standalone command line agent (`ask`)

The `ask` command is the entry point for running the agent without the GUI. It takes a task as text from a file, from standard input, or as an argument, runs the coach against the stored profile, plan, recovery and food data, and prints the checked reply. The same agent, validation and memory code serves the GUI Coach tab and this command.

```
java -jar target/spotter.jar ask --input task.txt
java -jar target/spotter.jar ask "How should I warm up for squats?"
echo "Is my bench press trending up?" | java -jar target/spotter.jar ask
java -jar target/spotter.jar ask --input - < task.txt
```

| Option | Meaning |
| --- | --- |
| `QUESTION` | The task as an argument. Optional when another source is used. |
| `-i`, `--input FILE` | Read the task from a file. `-` reads standard input. |
| (piped input) | If nothing else is given and standard input is piped, it is read. |
| `--demo` | Use a prepared reply instead of the API, so it runs with no key. |
| `--trace` | Print each agent step, tool call, refused proposal, tokens and cost. |
| `--json` | Print one JSON object with `question`, `reply` and `remembered`. |
| `--env FILE` | Configuration file, default `.env`. Holds `LLM_API_KEY`, `LLM_MODEL` and `LLM_MODEL_REASONING`. |

The source order is the input file, then the argument, then piped standard input. Exit codes are 0 for success, 3 when no task was given, 4 when the agent refused or the model was unreachable, and 5 when the input file could not be read.

A working example that needs no key:

```
echo "How should I warm up for squats?" > task.txt
java -jar target/spotter.jar ask --input task.txt --demo --trace
```

For Stage 3, a harness can call `java -jar target/spotter.jar ask --input task.txt --json` and read the single JSON object from standard output.

## Stage 3: KUMA evaluation

Stage 3 tests the coach agent (feature F11, the Ask coach chat) with deterministic JUnit tests and with KUMA, a hosted service that generates cases, runs them against the agent in a container and judges the results. The agent is described to KUMA in [kuma/requirement.md](kuma/requirement.md), which lists the behavioural requirements BR-01 to BR-10 and the Strategy Group used.

### What is in the repository for Stage 3

| Path | Purpose |
|---|---|
| `src/main/java/ca/yorku/eecs3311/spotter/eval/` | The evaluation entry point (`EvalMain`, `EvalSession`, `EvalSeed`) and the trace capture (`EvalTrace`, `TracedModel`, `TracedTool`) |
| `src/test/java/ca/yorku/eecs3311/spotter/eval/` | JUnit tests for the entry point, the seed and the trace capture |
| `kuma/requirement.md` | The agent profile KUMA reads: scenario, behaviours to test, limits |
| `kuma/Dockerfile`, `kuma/.dockerignore` | The course template Dockerfile with the base image changed to Java 21 |
| `docs/Spotter_Stage3_Report.md`, `stage3-report.pdf` | The Stage 3 report |
| `docs/stage3-agent-log.md` | Prompts and replies from the coding agent sessions |
| [`evidence/kuma/`](evidence/kuma/README.md) | The ten official runs (Case and Judge files, console output), the preflight, and the retest. Start with the index in `evidence/kuma/README.md` |
| [`evidence/kuma/screenshots/`](evidence/kuma/screenshots) | Terminal screenshots of the ten official runs, `run-01.png` to `run-10.png` |
| [`evidence/screenshots/`](evidence/screenshots) | Screenshots of the final test run (`tests.png`) and the preflight (`preflight.png`) |

The entry point starts with `java -jar my-agent.jar --eval-session`. It builds one session (a fresh temporary database seeded with the sample lifter, one conversation and one memory), then reads one JSON line per Input on standard input and writes one JSON line per answer on standard output. Diagnostics go to standard error. The model key is read only from the `LLM_API_KEY` environment variable, a `.env` file is ignored, and the key is replaced by `[redacted]` in anything written out. With no key the process exits with code 3, and if the model cannot be reached it exits with code 1.

### Stage 3 at a glance

| What | Where |
|---|---|
| Report (PDF) | [stage3-report.pdf](stage3-report.pdf) |
| Report (Markdown, same content) | [docs/Spotter_Stage3_Report.md](docs/Spotter_Stage3_Report.md) |
| Coding agent prompts and replies | [docs/stage3-agent-log.md](docs/stage3-agent-log.md) |
| Behavioural requirements BR-01 to BR-10 and the agent profile | [kuma/requirement.md](kuma/requirement.md) |
| Ten official KUMA runs, index with Judge status | [evidence/kuma/README.md](evidence/kuma/README.md) |
| Screenshots of the ten runs | [evidence/kuma/screenshots](evidence/kuma/screenshots) |
| Test run and preflight screenshots | [evidence/screenshots](evidence/screenshots) |
| Improvement and retest evidence | [evidence/kuma/retest](evidence/kuma/retest) |
| Final version | git tag `stage3-final` |

Result in one line: 584 deterministic tests with no failures, ten official KUMA runs (nine pass, one issue), and one improvement checked with a separate retest.

### Build and run the tests

```
env -u LLM_API_KEY mvn clean package
```

This runs all the tests and builds `target/spotter.jar`. The tests expect no key in the environment, which is why the variable is removed for this command.

### Build the evaluation image

The KUMA course kit (`course-demo`) supplies `evaluate.py`, `preflight.py` and `java_session.py`, which are used unchanged. From the `course-demo` folder:

```
cp ../spotter/target/spotter.jar my-agent.jar
cp ../spotter/kuma/requirement.md .
cp ../spotter/kuma/Dockerfile .
docker build -t java-agent-eval:course .
```

### Local preflight (no KUMA key needed)

Preflight runs the real agent with the real model on your own questions. The second question depends on the first, which checks that the session keeps its state. The key is passed to Docker by name only.

```
export LLM_API_KEY=your_model_key
export PREFLIGHT_INPUTS='[
"What is my estimated squat max?",
"How does my deadlift compare to that?"]'
mkdir -p results
docker run --rm \
  -e LLM_API_KEY -e PREFLIGHT_INPUTS \
  --mount "type=bind,source=$PWD/results,target=/results" \
  java-agent-eval:course python preflight.py
```

A pass ends with `Preflight: execution PASS; 2 Inputs in one Java session`. The note `trace_attribute_not_allowlisted` is expected, because the receiver drops extra metadata.

### Official KUMA evaluation

Each Docker run is one Case, so the evaluation is repeated once per Case. Create a KUMA key in the KUMA account under API keys, with SDK access, Generate cases and Run evaluations enabled. Enter it in the terminal only, then run:

```
read -rs "KUMA_API_KEY?KUMA API key: "; echo
export KUMA_API_KEY
export KUMA_MAX_STEPS=4
docker run --rm \
  -e LLM_API_KEY -e KUMA_API_KEY \
  -e KUMA_MAX_STEPS \
  --mount "type=bind,source=$PWD/results,target=/results" \
  java-agent-eval:course
unset KUMA_API_KEY
```

`KUMA_MAX_STEPS` sets how many Inputs one Case may use (the runner accepts 1 to 10, default 3). The ten official runs used 4.

The key prompt above is for zsh, the macOS default. In bash use `read -rsp 'KUMA API key: ' KUMA_API_KEY; echo` instead.

Check that the console reports `Run state: report_ready`. Each run saves `results/run_<id>-case.json` and `results/run_<id>.json`, and the run folders under `results/.kuma/`. Never commit either key. Only redacted evidence is stored in the repository.

## How the AI is used (and kept honest)

- Every agent proposal is parsed by `ResponseParser` and checked by `PlanValidator`. A refused proposal goes back to the model with the reason, and nothing unchecked is saved.
- `--trace` shows each step the agent took, each tool it called, each rejection, and the tokens and cost at the end.
- Only `ClaudeClient` imports LangChain4j. Everything else depends on the `LLMClient` interface, which is how the tests run without a key.

## Project documents

- [Stage 1 design report](docs/Spotter_Stage1_Report.md)
- [Stage 2 implementation report](docs/Spotter_Stage2_Report.md) and [PDF](stage2-report.pdf)
- [Feature to implementation mapping](docs/stage2/feature-to-implementation.md)
- [Design changes](docs/stage2/design-changes.md)
- [AI tools used](docs/stage2/ai-tools.md)
- [AI human collaboration log](docs/stage2/ai-collaboration-log.md)
- [Diagrams, as PNG and UMLet](docs/diagrams/README.md)

## Diagrams

The Stage 2 report carries the updated class diagram (section 3.10) as five views, and the Stage 1 report carries the use case diagram and sequence diagrams, which are unchanged.

![System overview](docs/diagrams/png/architecture.png)

| Diagram | File |
|---|---|
| Use case diagram | [usecase.png](docs/diagrams/png/usecase.png) |
| Class diagram, complete | [class-full.png](docs/diagrams/png/class-full.png) |
| Class diagram, presentation and application | [class-presentation-application.png](docs/diagrams/png/class-presentation-application.png) |
| Class diagram, domain | [class-domain.png](docs/diagrams/png/class-domain.png) |
| Class diagram, agent | [class-agent.png](docs/diagrams/png/class-agent.png) |
| Class diagram, infrastructure | [class-infrastructure.png](docs/diagrams/png/class-infrastructure.png) |

All diagrams are also available as UMLet `.uxf` files, see [docs/diagrams/README.md](docs/diagrams/README.md).

## Demonstration videos

There are four demonstration videos, indexed by feature in section 7 of the Stage 2 report.

| Video | What it shows | Link |
|---|---|---|
| GUI demo | A captioned guided tour of every screen. The tour only looks and changes no data. | [Watch](https://youtu.be/QMOtI4h0Y5E) |
| CLI demo, deterministic commands | The commands that calculate with no model and work without an API key. | [Watch](https://youtu.be/IFqLJAf8m-g) |
| CLI demo, the agent | The agent commands with `--trace`: tool calls, refused proposals, retries, tokens and cost. | [Watch](https://youtu.be/R0Z8aMzREhE) |
| Agent demo, GUI and CLI | The same task given to the agent in the GUI Coach tab and then in the CLI with the standalone `ask` command, from a file and from standard input. | [Watch](https://youtu.be/Hv_Bw4R9vPw) |

Each link in the table below jumps to that feature's segment. Where a feature has two CLI segments they are on separate lines.

| ID | Feature | Report | GUI demo | CLI demo |
|---|---|---|---|---|
| F01 | Lifter Profile and Constraints | [Report](docs/Spotter_Stage2_Report.md#f01--lifter-profile-and-constraints) | [2:05](https://youtu.be/QMOtI4h0Y5E?t=125) | |
| F02 | Workout Logging and Import | [Report](docs/Spotter_Stage2_Report.md#f02--workout-logging-and-import) | | [0:13](https://youtu.be/IFqLJAf8m-g?t=13) |
| F03 | Recovery Input | [Report](docs/Spotter_Stage2_Report.md#f03--recovery-input) | | [1:46](https://youtu.be/IFqLJAf8m-g?t=106) |
| F04 | Strength Analytics | [Report](docs/Spotter_Stage2_Report.md#f04--strength-analytics) | [0:50](https://youtu.be/QMOtI4h0Y5E?t=50) | [2:41](https://youtu.be/IFqLJAf8m-g?t=161) |
| F05 | Training Block Generation | [Report](docs/Spotter_Stage2_Report.md#f05--training-block-generation) | [0:38](https://youtu.be/QMOtI4h0Y5E?t=38) | [0:19](https://youtu.be/R0Z8aMzREhE?t=19) |
| F06 | Equipment Substitution | [Report](docs/Spotter_Stage2_Report.md#f06--equipment-substitution) | [0:25](https://youtu.be/QMOtI4h0Y5E?t=25) | [2:46](https://youtu.be/R0Z8aMzREhE?t=166) |
| F07 | Recovery Aware Adjustment | [Report](docs/Spotter_Stage2_Report.md#f07--recovery-aware-session-adjustment) | [0:25](https://youtu.be/QMOtI4h0Y5E?t=25) | [3:26](https://youtu.be/R0Z8aMzREhE?t=206) |
| F08 | Max Testing and Attempt Planning | [Report](docs/Spotter_Stage2_Report.md#f08--max-testing-and-attempt-planning) | | [3:01 deterministic](https://youtu.be/IFqLJAf8m-g?t=181)<br>[4:31 agent](https://youtu.be/R0Z8aMzREhE?t=271) |
| F09 | Macro Targets and Adherence | [Report](docs/Spotter_Stage2_Report.md#f09--macro-targets-and-adherence-tracking) | [1:11](https://youtu.be/QMOtI4h0Y5E?t=71) | |
| F10 | Meal Suggestion | [Report](docs/Spotter_Stage2_Report.md#f10--meal-suggestion) | [1:11](https://youtu.be/QMOtI4h0Y5E?t=71) | [4:54](https://youtu.be/R0Z8aMzREhE?t=294) |
| F11 | Coaching Chat with Memory | [Report](docs/Spotter_Stage2_Report.md#f11--coaching-chat-with-memory) | [1:22 tour](https://youtu.be/QMOtI4h0Y5E?t=82)<br>[0:17 live agent](https://youtu.be/Hv_Bw4R9vPw?t=17) | [0:54 ask command](https://youtu.be/Hv_Bw4R9vPw?t=54) |
| F12 | Plan Adherence and Progression Review | [Report](docs/Spotter_Stage2_Report.md#f12--plan-adherence-and-progression-review) | | [5:19](https://youtu.be/R0Z8aMzREhE?t=319) |
| F13 | Guided Onboarding | [Report](docs/Spotter_Stage2_Report.md#f13--guided-onboarding) | [2:05](https://youtu.be/QMOtI4h0Y5E?t=125) | |
| F14 | Adopt an Existing Programme | [Report](docs/Spotter_Stage2_Report.md#f14--adopt-an-existing-programme) | | [6:57](https://youtu.be/R0Z8aMzREhE?t=417) |
| N01 | Training Report Export (new) | [Report](docs/Spotter_Stage2_Report.md#n01--training-report-export) | [1:42](https://youtu.be/QMOtI4h0Y5E?t=102) | |
| N02 | Ask Coach Drawer (new) | [Report](docs/Spotter_Stage2_Report.md#n02--ask-coach-drawer) | [1:31](https://youtu.be/QMOtI4h0Y5E?t=91) | |
| N03 | Light and Dark Themes (new) | [Report](docs/Spotter_Stage2_Report.md#n03--light-and-dark-themes) | [2:16](https://youtu.be/QMOtI4h0Y5E?t=136) | |
| N04 | Guided Tour (new) | [Report](docs/Spotter_Stage2_Report.md#n04--guided-tour) | [0:00](https://youtu.be/QMOtI4h0Y5E?t=0) | |

## Safety

No API keys or personal data are in this repository. `.env`, local databases and recorded model traffic are git ignored.
