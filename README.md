
# LLM Experiment Demo

Android demo application for profiling mobile LLM inference policies: **Always Local**, **Always Edge**, and **Always Hybrid**.

This project is part of the **Battery-Aware Routing for Mobile LLM Inference** experiment.  
The current version is not the final router implementation. Instead, it is a baseline profiling app used to collect latency, battery, network, accuracy, and fallback behavior data from different execution policies.

---

## 1. Project Overview

Modern mobile LLM applications can execute inference in several ways:

- **Local inference**: run a small model directly on the smartphone.
- **Edge inference**: send the query to an external edge/server model.
- **Hybrid inference**: run local inference first, then fall back to edge inference when local confidence is low.

Each approach has different trade-offs.

| Policy | Strength | Weakness |
|---|---|---|
| Always Local | Low network dependency, potentially low latency | Limited model capacity, local battery cost |
| Always Edge | Better model quality, handles harder queries | Network dependency, communication latency |
| Always Hybrid | Can combine local speed with edge fallback | May increase latency because local is tried first |

The final research goal is to build a **battery-aware router** that chooses the best mode based on battery, network, and query context.  
However, this app currently focuses on collecting baseline data first.

---

## 2. Current Scope

The current version supports three fixed execution policies:

```text
ALWAYS_LOCAL
ALWAYS_EDGE
ALWAYS_HYBRID
````

The router policy is intentionally not included yet.

The reason is that router rules should be designed after observing real profiling data from Local, Edge, and Hybrid executions.
If the router is implemented before collecting baseline data, the routing decision may become arbitrary.

Current workflow:

```text
1. Run the full dataset with Always Local
2. Run the full dataset with Always Edge
3. Run the full dataset with Always Hybrid
4. Export CSV logs
5. Analyze latency, battery, accuracy, network cost, and fallback behavior
6. Design router logic later based on the collected results
```

---

## 3. Main Features

This Android app provides the following experiment functions:

* Dataset loading
* Policy selection
* Single-query execution
* Batch execution over a dataset
* Local / Edge / Hybrid policy execution
* Battery snapshot logging
* Network snapshot logging
* Traffic byte measurement
* Latency measurement
* Confidence logging
* Hybrid fallback logging
* Correctness evaluation
* Trial logging
* CSV export
* Partial result saving during batch execution

---

## 4. Execution Policies

### 4.1 Always Local

In this mode, every query is processed by the local model on the smartphone.

Expected behavior:

```text
query -> local model -> final response
```

Main values logged:

```text
policy
query_id
dataset
response_text
extracted_answer
is_correct
client_latency_ms
local_latency_ms
battery_before
battery_after
network_before
network_after
```

---

### 4.2 Always Edge

In this mode, every query is sent to an external edge server.

Expected behavior:

```text
query -> edge server -> final response
```

Main values logged:

```text
policy
query_id
dataset
response_text
extracted_answer
is_correct
client_latency_ms
edge_client_latency_ms
server_latency_ms
rx_bytes_delta
tx_bytes_delta
battery_before
battery_after
```

The server URL should be configured according to the local experiment environment.

Example format:

```text
http://<YOUR_SERVER_IP>:8000
```

---

### 4.3 Always Hybrid

In this mode, the app first runs local inference.
If the local confidence is lower than the threshold, the app sends the query to the edge server.

Expected behavior:

```text
query -> local model -> confidence check
                       -> accept local response
                       -> or fallback to edge server
```

Main values logged:

```text
policy
query_id
dataset
local_response
final_response
confidence
confidence_threshold
fallback_used
final_answer_source
local_latency_ms
edge_client_latency_ms
client_latency_ms
battery_before
battery_after
rx_bytes_delta
tx_bytes_delta
```

Default confidence threshold:

```text
0.6
```

---

## 5. Project Structure

The project is organized as follows:

```text
app/
 ├── data/
 │    ├── DatasetItem.kt
 │    ├── DatasetLoader.kt
 │    ├── PromptBuilder.kt
 │    └── AnswerExtractor.kt
 │
 ├── inference/
 │    ├── InferenceEngine.kt
 │    ├── InferenceRequest.kt
 │    ├── InferenceResult.kt
 │    ├── DummyLocalEngine.kt
 │    ├── DummyEdgeEngine.kt
 │    └── DummyHybridEngine.kt
 │
 ├── monitor/
 │    ├── DeviceStateSnapshot.kt
 │    ├── BatteryMonitor.kt
 │    ├── NetworkMonitor.kt
 │    └── TrafficMonitor.kt
 │
 ├── logging/
 │    ├── TrialRecord.kt
 │    ├── TrialRepository.kt
 │    └── CsvExporter.kt
 │
 ├── runner/
 │    ├── ExecutionPolicy.kt
 │    ├── TrialExecutor.kt
 │    ├── BatchRunner.kt
 │    ├── TrialExecutionConfig.kt
 │    └── BatchRunConfig.kt
 │
 ├── ui/
 │    ├── SetupScreen.kt
 │    ├── BatchRunScreen.kt
 │    └── other UI components
 │
 └── MainActivity.kt
```

The exact structure may change as the app is extended, but the current design separates:

* dataset handling
* inference logic
* device monitoring
* trial execution
* batch execution
* result logging
* UI

---

## 6. Dataset Format

The app is designed to run single-turn query datasets such as GSM8K and MMLU.

Recommended JSONL format:

### GSM8K Example

```json
{
  "query_id": "gsm8k_000001",
  "dataset": "gsm8k",
  "question": "Natalia sold clips to 48 of her friends...",
  "choices": null,
  "gold_answer": "72",
  "task_type": "math"
}
```

### MMLU Example

```json
{
  "query_id": "mmlu_000001",
  "dataset": "mmlu",
  "question": "Which of the following best describes ...?",
  "choices": [
    "A. ...",
    "B. ...",
    "C. ...",
    "D. ..."
  ],
  "gold_answer": "C",
  "task_type": "multiple_choice"
}
```

For repository safety, large full datasets are not included by default.
Only small sample datasets should be committed if needed.

---

## 7. Logged Metrics

For each query trial, the app records experiment information such as:

```text
experiment_id
session_id
trial_id
policy
selected_mode
query_id
dataset
task_type
prompt
gold_answer
response_text
extracted_answer
is_correct
confidence
confidence_threshold
fallback_used
success
error_type
start_timestamp_ms
end_timestamp_ms
client_latency_ms
local_latency_ms
edge_client_latency_ms
server_latency_ms
battery_percent_before
battery_percent_after
battery_voltage_before_mv
battery_voltage_after_mv
battery_current_before_ua
battery_current_after_ua
battery_charge_before_uah
battery_charge_after_uah
estimated_energy_mwh
network_type_before
network_type_after
rx_bytes_before
rx_bytes_after
rx_bytes_delta
tx_bytes_before
tx_bytes_after
tx_bytes_delta
device_model
android_version
app_version
```

These logs are exported as CSV files for later analysis.

---

## 8. Build Instructions

### 8.1 Requirements

* Android Studio
* Android SDK
* Gradle wrapper included in this repository
* Android device or emulator

Recommended environment:

```text
Android Studio latest stable version
Kotlin
Jetpack Compose
Android device for real battery/network measurements
```

---

### 8.2 Clone the Repository

```bash
git clone https://github.com/<OWNER>/<REPOSITORY>.git
cd <REPOSITORY>
```

---

### 8.3 Open in Android Studio

1. Open Android Studio.
2. Select `Open`.
3. Choose the cloned project folder.
4. Wait for Gradle sync to finish.

---

### 8.4 Build the Project

From Android Studio:

```text
Build > Make Project
```

Or from terminal:

```bash
./gradlew build
```

On Windows PowerShell:

```powershell
.\gradlew.bat build
```

---

### 8.5 Run the App

1. Connect an Android smartphone.
2. Enable USB debugging.
3. Select the device in Android Studio.
4. Click `Run`.

---

## 9. Experiment Procedure

Recommended experiment procedure:

```text
1. Prepare the edge server if using Always Edge or Always Hybrid.
2. Connect the smartphone and install the app.
3. Open the app.
4. Select dataset.
5. Select execution policy.
6. Run a small sanity test first.
7. Run batch execution.
8. Export CSV.
9. Repeat for all three policies.
```

Recommended run order:

```text
Run 0: Small sanity test
Run 1: Always Local
Run 2: Always Edge
Run 3: Always Hybrid
```

To reduce measurement bias:

```text
- Use the same dataset order for every policy.
- Use the same Wi-Fi network.
- Fix screen brightness.
- Turn off battery saver mode.
- Close unnecessary background apps.
- Start each policy run from a similar battery level.
- Allow the device to cool down between long runs.
```

---

## 10. Edge Server Requirement

For Edge and Hybrid execution, the app expects an external server endpoint.

Expected endpoint:

```http
POST /generate
Content-Type: application/json
```

Example request:

```json
{
  "query_id": "gsm8k_000001",
  "dataset": "gsm8k",
  "prompt": "Question text...",
  "max_tokens": 128,
  "temperature": 0.0
}
```

Example response:

```json
{
  "text": "72",
  "confidence": 0.87,
  "server_model": "edge-llm",
  "server_latency_ms": 1520,
  "input_tokens": 64,
  "output_tokens": 8
}
```

The exact server implementation is not included in this repository.

---

## 11. CSV Output

The app can export trial logs as CSV files.

Example output files:

```text
result_always_local.csv
result_always_edge.csv
result_always_hybrid.csv
```

Full experiment CSV files are not committed to this repository by default because they may be large and environment-specific.

Recommended local output folders:

```text
results/
exports/
experiment_outputs/
```

These folders are ignored by Git.

---

## 12. Important Notes

This repository does not include:

```text
local.properties
Android Studio workspace files
APK files
AAB files
keystore files
full CSV experiment outputs
large model files
private API keys
private server URLs
```

The following files are intentionally ignored:

```text
.idea/
.gradle/
build/
app/build/
local.properties
*.apk
*.aab
*.csv
*.jks
models/
```

---

## 13. Future Work

Planned next steps:

```text
1. Run baseline profiling for Always Local, Always Edge, and Always Hybrid.
2. Analyze latency, battery, accuracy, network cost, and fallback rate.
3. Build a cost model for each execution mode.
4. Design a battery-aware router.
5. Add Router policy to the app.
6. Compare Router against the three baseline policies.
```

The final router may use features such as:

```text
battery level
battery current
estimated energy cost
network type
network traffic
query length
query difficulty
local confidence
previous latency statistics
fallback behavior
```

---

## 14. Current Status

Implemented or planned components include:

```text
- Dataset loading
- Prompt building
- Dummy local inference
- Dummy edge inference
- Trial execution
- Batch execution
- Battery monitoring
- Network monitoring
- Traffic monitoring
- Trial repository
- CSV export
- Local / Edge / Hybrid policy structure
```

The current version is suitable for demo-level profiling and future extension toward a battery-aware routing system.

---

## 15. Contributors

Team Charge

```text
Jiahn Kim
Jinwoo Seo
SeokHwa Hong
Eunho Koh
```
