# Edge Server Integration Handoff

이 문서는 Android 앱 `LLMExperimentDemo`와 연결될 edge server를 구현/운영하는 AI 또는 개발자에게 전달하기 위한 핸드오프 문서입니다.

현재 Android 앱은 **Mobile LLM inference 정책 실험용 데모 앱**입니다. 최종 battery-aware router는 아직 구현되어 있지 않고, 현재는 아래 세 정책의 baseline 데이터를 수집하는 구조입니다.

- `ALWAYS_CLOUD`
- `ALWAYS_EDGE`
- `ALWAYS_HYBRID`

중요: 현재 앱의 edge 실행은 실제 HTTP 서버 호출이 아니라 `DummyEdgeEngine`으로 mock 처리되어 있습니다. edge server가 준비되면 Android 앱 쪽에 실제 HTTP client 기반 `EdgeEngine`을 추가해 `DummyEdgeEngine`을 대체해야 합니다.

---

## 1. Android App Summary

앱 패키지:

```text
com.kimjiahn.llmexperimentdemo
```

주요 목적:

```text
Local / Edge / Hybrid LLM inference 정책별로
latency, battery, network traffic, confidence, fallback, correctness 데이터를 수집하고 CSV로 export한다.
```

현재 데이터셋 위치:

```text
app/src/main/assets/datasets/test.jsonl
```

현재 샘플 데이터:

```json
{"query_id":"test_001","dataset":"gsm8k","question":"What is 1+1?","choices":null,"gold_answer":"2","task_type":"math"}
{"query_id":"test_002","dataset":"mmlu","question":"Which option is correct?","choices":["A. Apple","B. Banana","C. Cat","D. Dog"],"gold_answer":"A","task_type":"multiple_choice"}
```

---

## 2. Current Android Code Structure Related To Edge

Relevant files:

```text
app/src/main/java/com/kimjiahn/llmexperimentdemo/inference/InferenceEngine.kt
app/src/main/java/com/kimjiahn/llmexperimentdemo/inference/InferenceRequest.kt
app/src/main/java/com/kimjiahn/llmexperimentdemo/inference/InferenceResult.kt
app/src/main/java/com/kimjiahn/llmexperimentdemo/inference/DummyEdgeEngine.kt
app/src/main/java/com/kimjiahn/llmexperimentdemo/inference/DummyHybridEngine.kt
app/src/main/java/com/kimjiahn/llmexperimentdemo/runner/TrialExecutor.kt
app/src/main/java/com/kimjiahn/llmexperimentdemo/ui/SetupScreen.kt
app/src/main/java/com/kimjiahn/llmexperimentdemo/ui/BatchRunScreen.kt
```

Current inference interface:

```kotlin
interface InferenceEngine {
    suspend fun generate(request: InferenceRequest): InferenceResult
}
```

Current Android request model:

```kotlin
data class InferenceRequest(
    val queryId: String,
    val dataset: String,
    val prompt: String,
    val maxTokens: Int,
    val temperature: Float
)
```

Current Android result model:

```kotlin
data class InferenceResult(
    val text: String?,
    val confidence: Float?,
    val success: Boolean,
    val errorType: String?,
    val modelName: String?,
    val localLatencyMs: Long?,
    val edgeClientLatencyMs: Long?,
    val serverLatencyMs: Long?,
    val inputTokens: Int?,
    val outputTokens: Int?,
    val fallbackUsed: Boolean?,
    val finalAnswerSource: String?
)
```

---

## 3. Required Edge Server API

The Android app should call the edge server with:

```http
POST /generate
Content-Type: application/json
Accept: application/json
```

Recommended server base URL examples:

```text
Physical Android device on same Wi-Fi: http://<SERVER_LAN_IP>:8000
Android emulator calling host machine: http://10.0.2.2:8000
```

Do not assume `localhost` on a physical phone points to the development PC. On a real device, `localhost` means the Android device itself.

---

## 4. Detailed Connection Requirements

The connection between the Android app and the edge server should be designed as a simple request-response HTTP API. The Android app sends one inference request per query and waits for one JSON response.

### 4.1 Server Address Configuration

The Android app must be able to configure the edge server base URL at runtime or from a saved experiment config.

Required config value:

```text
server_url
```

Example values:

```text
http://192.168.0.2:8000
http://10.0.2.2:8000
https://edge.example.com
```

Expected Android behavior:

```text
1. User enters or selects server_url in SetupScreen.
2. Android validates that server_url is non-empty and starts with http:// or https://.
3. Android stores server_url as part of the current experiment config.
4. ALWAYS_EDGE uses server_url for every query.
5. ALWAYS_HYBRID uses server_url only when fallback to edge is needed.
```

Current app limitation:

```text
SetupScreen currently displays http://192.168.0.2:8000 as static text only.
It does not yet persist or pass server_url into the inference layer.
```

### 4.2 Android Network Permissions

Current manifest has only:

```xml
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
```

For real HTTP calls, Android must add:

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

If using plain HTTP instead of HTTPS, Android may also need cleartext traffic configuration because the app targets recent Android SDK versions.

Development-only option:

```xml
<application
    android:usesCleartextTraffic="true"
    ...>
```

Preferred production-style option:

```text
Use HTTPS, or define a network security config that allows cleartext only for local experiment IP ranges.
```

### 4.3 Connection Timeout Requirements

Recommended Android HTTP timeout settings:

```text
connect_timeout_ms: 5000
read_timeout_ms: 60000
write_timeout_ms: 10000
call_timeout_ms: 70000
```

Reasoning:

```text
connect_timeout_ms should fail quickly when the server is unreachable.
read_timeout_ms should allow slow LLM generation.
call_timeout_ms should cap total per-query delay during batch runs.
```

The server should be able to handle one request taking tens of seconds without closing the connection unexpectedly.

### 4.4 Retry Requirements

Recommended Android retry behavior:

```text
Do not retry successful HTTP 2xx responses.
Do not retry 400-level validation errors.
Retry at most once for transient network failures or 503 responses.
Use a short backoff, for example 500 ms to 1000 ms.
Record retry count if retry logic is added later.
```

For experiment integrity, aggressive retries are not recommended because they distort latency and network traffic measurements.

### 4.5 Batch Execution Connection Behavior

During batch execution:

```text
1. Android sends requests sequentially in the current BatchRunner.
2. Each query should complete before the next query starts.
3. Pause should stop before starting the next query, not interrupt an in-flight HTTP request.
4. Stop should prevent future requests. It may allow the current in-flight request to finish unless cancellation is implemented.
5. Partial CSV export should export all TrialRecords collected so far.
```

The server does not need batch-specific endpoints. It only needs `POST /generate`.

### 4.6 Request Correlation

Every request includes:

```text
query_id
dataset
```

The server should log these fields for traceability. Recommended server log fields:

```text
timestamp
query_id
dataset
request_received_at_ms
response_finished_at_ms
server_latency_ms
model
success
error_type
```

If the server adds a request id, it can return it as:

```json
{
  "request_id": "edge_req_123",
  "text": "2",
  "confidence": 0.87,
  "server_model": "edge-llm",
  "server_latency_ms": 1520
}
```

The current Android `InferenceResult` does not yet have a `requestId` field, so this would require a small Android model/logging extension if needed.

---

## 5. Request Contract

The edge server should accept this JSON body:

```json
{
  "query_id": "test_001",
  "dataset": "gsm8k",
  "prompt": "You are solving a grade-school math problem.\nReturn only the final numeric answer.\n\nQuestion:\nWhat is 1+1?\n\nFinal answer:",
  "max_tokens": 128,
  "temperature": 0.0
}
```

Field meanings:

| Field | Type | Required | Meaning |
|---|---:|---:|---|
| `query_id` | string | yes | Dataset query id. Used for logging and traceability. |
| `dataset` | string | yes | Dataset name, e.g. `gsm8k`, `mmlu`. |
| `prompt` | string | yes | Fully built prompt from Android app. Server should send this to the model as-is. |
| `max_tokens` | integer | yes | Maximum generation tokens. |
| `temperature` | number | yes | Sampling temperature. Current app uses `0.0`. |

The Android app currently builds prompts itself. The server should not need to reconstruct the prompt from the raw question.

### 5.1 Request Field Validation

The server should validate incoming requests before running inference.

Required validation:

```text
query_id: non-empty string
dataset: non-empty string
prompt: non-empty string
max_tokens: integer, recommended range 1 to 4096
temperature: number, recommended range 0.0 to 2.0
```

If validation fails, return:

```http
400 Bad Request
Content-Type: application/json
```

Example:

```json
{
  "error_type": "VALIDATION_ERROR",
  "message": "prompt must be a non-empty string"
}
```

### 5.2 Request Encoding Requirements

The Android app and server should use:

```text
UTF-8 JSON
Content-Type: application/json; charset=utf-8
```

The prompt may contain:

```text
newlines
commas
quotes
multiple-choice labels
math symbols
Korean or English text in future datasets
```

The server must parse JSON structurally. Do not parse the request body with manual string splitting.

### 5.3 Prompt Ownership

Prompt construction is owned by Android for the current app version.

Server responsibility:

```text
Use the received prompt as-is.
Do not prepend hidden task instructions unless the experiment explicitly requires it.
Do not rewrite GSM8K or MMLU prompts based on dataset name.
Do not include server-side metadata inside the response text.
```

Reason:

```text
The Android app logs the exact prompt and uses simple answer extraction.
Server-side prompt rewriting can make experiment results harder to compare across policies.
```

---

## 6. Response Contract

The edge server should return:

```json
{
  "text": "2",
  "confidence": 0.87,
  "server_model": "edge-llm",
  "server_latency_ms": 1520,
  "input_tokens": 64,
  "output_tokens": 8
}
```

Recommended response fields:

| Field | Type | Required | Meaning |
|---|---:|---:|---|
| `text` | string | yes | Final model output text. For current evaluation, concise answers are preferred. |
| `confidence` | number or null | recommended | Model confidence from `0.0` to `1.0`. Used by Hybrid fallback analysis. |
| `server_model` | string or null | recommended | Server-side model name. Maps to Android `modelName`. |
| `server_latency_ms` | integer or null | recommended | Server-side inference time only, excluding Android-to-server network time if possible. |
| `input_tokens` | integer or null | optional | Number of input tokens. |
| `output_tokens` | integer or null | optional | Number of output tokens. |

Recommended success HTTP status:

```text
200 OK
```

Recommended error response:

```json
{
  "error_type": "MODEL_ERROR",
  "message": "Failed to generate response"
}
```

For server-side errors, return an appropriate non-2xx status such as `400`, `408`, `500`, or `503`. Android can map this into `InferenceResult(success=false, errorType=...)`.

### 6.1 Response Field Mapping To Android

The real Android `HttpEdgeEngine` should map server response fields into `InferenceResult` like this:

| Server field | Android field | Notes |
|---|---|---|
| `text` | `text` | Required for correctness evaluation. |
| `confidence` | `confidence` | Nullable. Used in logging and Hybrid analysis. |
| `server_model` | `modelName` | Nullable. |
| `server_latency_ms` | `serverLatencyMs` | Nullable, server inference time only. |
| `input_tokens` | `inputTokens` | Nullable. |
| `output_tokens` | `outputTokens` | Nullable. |
| HTTP success | `success` | `true` for valid 2xx with parsed response. |
| Error type | `errorType` | Set for network, timeout, validation, or server errors. |

Android should set these edge-specific fields itself:

```text
edgeClientLatencyMs: measured around the full HTTP call on Android
localLatencyMs: null for ALWAYS_EDGE
fallbackUsed: false for ALWAYS_EDGE
finalAnswerSource: EDGE for successful edge result
```

For Hybrid fallback, Android should preserve local latency and set:

```text
localLatencyMs: latency from local attempt
edgeClientLatencyMs: latency from edge HTTP call
fallbackUsed: true
finalAnswerSource: EDGE
```

### 6.2 Error Mapping Requirements

Recommended Android `errorType` values:

```text
NETWORK_ERROR
TIMEOUT
HTTP_400
HTTP_408
HTTP_500
HTTP_503
PARSE_ERROR
VALIDATION_ERROR
MODEL_ERROR
UNKNOWN_ERROR
```

Recommended server `error_type` values:

```text
VALIDATION_ERROR
MODEL_LOAD_ERROR
MODEL_ERROR
OUT_OF_MEMORY
TIMEOUT
SERVER_BUSY
UNKNOWN_ERROR
```

For non-2xx responses, the server should still return JSON if possible:

```json
{
  "error_type": "SERVER_BUSY",
  "message": "Model worker is busy"
}
```

Android should log:

```text
success=false
error_type=<mapped error>
response_text=null or empty
confidence=null
server_latency_ms=null unless provided
```

### 6.3 Response Text Requirements

The `text` field must contain only the answer intended for evaluation.

Do not put these inside `text`:

```text
confidence score
latency
token counts
JSON fragments
model name
debug messages
```

Put metadata in separate JSON fields.

---

## 7. End-To-End Data Flow

### 7.1 ALWAYS_EDGE Flow

```text
Android DatasetItem
-> Android PromptBuilder
-> InferenceRequest
-> HTTP POST /generate
-> Edge server model inference
-> JSON response
-> Android InferenceResult
-> AnswerExtractor
-> TrialRecord
-> TrialRepository
-> optional CSV export
```

Required data passed from Android to server:

```text
query_id
dataset
prompt
max_tokens
temperature
```

Required data passed from server to Android:

```text
text
confidence
server_model
server_latency_ms
input_tokens
output_tokens
```

### 7.2 ALWAYS_HYBRID Flow With Fallback

```text
Android DatasetItem
-> Android PromptBuilder
-> Local inference
-> local confidence check
-> if confidence < threshold:
       HTTP POST /generate
       edge response becomes final answer
   else:
       local response becomes final answer
-> AnswerExtractor
-> TrialRecord
-> optional CSV export
```

The edge server is only called when fallback is needed.

### 7.3 Data That Must Not Be Sent To The Server

The current server does not need:

```text
gold_answer
battery_percent_before
battery_current_before_ua
network_type_before
rx_bytes_before
tx_bytes_before
device_model
android_version
experiment_id
session_id
```

These are measured and logged on Android. Avoid sending them unless a future router/server-side policy explicitly requires them.

### 7.4 Data Privacy And Experiment Integrity

For the current research app:

```text
The server should not store full prompts or responses permanently unless experiment logging requires it.
The server should at least log query_id and aggregate timing.
If prompts are logged, keep logs local to the experiment environment.
Do not add random sampling unless temperature requests it.
For reproducible baseline runs, temperature should normally remain 0.0.
```

---

## 8. Output Format Expectations By Dataset

The Android app evaluates correctness with simple extraction rules.

### GSM8K / Math

The app extracts the **last number** from `text` and compares it with `gold_answer`.

Good response:

```json
{
  "text": "2",
  "confidence": 0.95,
  "server_model": "edge-llm",
  "server_latency_ms": 900
}
```

Also acceptable:

```json
{
  "text": "The answer is 2.",
  "confidence": 0.95,
  "server_model": "edge-llm",
  "server_latency_ms": 900
}
```

Risky response:

```json
{
  "text": "1 + 1 = 2, so the final answer is 2.0. Confidence: 0.95"
}
```

Because the evaluator extracts the last number, extra numeric metadata inside `text` can break correctness. Keep `text` answer-only.

### MMLU / Multiple Choice

The app extracts `A`, `B`, `C`, or `D`.

Good response:

```json
{
  "text": "A",
  "confidence": 0.88,
  "server_model": "edge-llm",
  "server_latency_ms": 1100
}
```

Also acceptable:

```json
{
  "text": "Answer: A",
  "confidence": 0.88,
  "server_model": "edge-llm",
  "server_latency_ms": 1100
}
```

---

## 9. Hybrid Policy Behavior

Current Hybrid logic:

```text
1. Android runs local inference first.
2. If local confidence is null or below confidence_threshold, Android calls edge inference.
3. If local confidence is high enough, Android keeps local result.
```

Current default threshold:

```text
0.6
```

For edge server integration, the server only needs to implement `/generate`. The routing decision remains on Android for now.

---

## 10. Metrics The App Logs

For every trial, Android records:

```text
experiment_id
session_id
trial_id
policy
selected_mode
final_answer_source
query_order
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
network_overhead_ms
battery_percent_before
battery_percent_after
battery_percent_delta
battery_voltage_before_mv
battery_voltage_after_mv
battery_current_before_ua
battery_current_after_ua
battery_charge_before_uah
battery_charge_after_uah
battery_charge_delta_uah
battery_temperature_before_c
battery_temperature_after_c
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

`edge_client_latency_ms` should be measured on Android around the full HTTP request. `server_latency_ms` should come from the edge server. The app can compute:

```text
network_overhead_ms = edge_client_latency_ms - server_latency_ms
```

This value is only meaningful if `server_latency_ms` excludes network transfer time.

---

## 11. Android-Side Changes Still Needed

The current app does not yet contain the real HTTP client implementation. To connect the server, Android needs these changes:

1. Add Internet permission:

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

Current manifest only has:

```xml
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
```

2. Add an HTTP client dependency, for example OkHttp or Retrofit.

3. Implement a real edge engine, for example:

```text
app/src/main/java/com/kimjiahn/llmexperimentdemo/inference/HttpEdgeEngine.kt
```

4. Replace `DummyEdgeEngine` usage in:

```text
TrialExecutor.kt
BatchRunScreen.kt
```

5. Make `server_url` configurable from `SetupScreen`.

Current UI displays this hardcoded example:

```text
http://192.168.0.2:8000
```

but it is not currently used for real networking.

### 11.1 Required Android HttpEdgeEngine Behavior

The future Android HTTP engine should:

```text
1. Receive InferenceRequest.
2. Serialize it to JSON using the exact lower_snake_case server field names.
3. Start edgeClientLatencyMs timer immediately before the HTTP call.
4. POST to server_url + /generate.
5. Stop edgeClientLatencyMs timer after response body is fully received or after failure.
6. Parse JSON response.
7. Return InferenceResult.
8. Never throw network exceptions out to TrialExecutor if they can be converted into failed InferenceResult.
```

Recommended request JSON field names:

```text
query_id
dataset
prompt
max_tokens
temperature
```

Recommended response JSON field names:

```text
text
confidence
server_model
server_latency_ms
input_tokens
output_tokens
error_type
message
```

### 11.2 Required Config Changes

Current config classes:

```text
TrialExecutionConfig
BatchRunConfig
```

should eventually include:

```kotlin
val serverUrl: String
```

so the runner does not depend on hardcoded UI text.

### 11.3 Suggested Test Server Button Behavior

The `Test Server` button should eventually:

```text
1. Call GET /health.
2. Show reachable or failed status.
3. Display server model name if returned.
4. Display response latency.
5. Not create a TrialRecord.
```

Expected success display:

```text
Server: reachable, model=edge-llm, latency=35 ms
```

Expected failure display:

```text
Server: failed, error=TIMEOUT
```

---

## 12. Suggested Server Health Endpoint

Recommended optional endpoint:

```http
GET /health
```

Recommended response:

```json
{
  "status": "ok",
  "model": "edge-llm",
  "device": "cuda",
  "version": "0.1.0"
}
```

This can be used by the Android `Test Server` button later.

---

## 13. Suggested Curl Tests

Health check:

```bash
curl http://<SERVER_IP>:8000/health
```

GSM8K-style request:

```bash
curl -X POST http://<SERVER_IP>:8000/generate \
  -H "Content-Type: application/json" \
  -d '{
    "query_id": "test_001",
    "dataset": "gsm8k",
    "prompt": "You are solving a grade-school math problem.\nReturn only the final numeric answer.\n\nQuestion:\nWhat is 1+1?\n\nFinal answer:",
    "max_tokens": 128,
    "temperature": 0.0
  }'
```

MMLU-style request:

```bash
curl -X POST http://<SERVER_IP>:8000/generate \
  -H "Content-Type: application/json" \
  -d '{
    "query_id": "test_002",
    "dataset": "mmlu",
    "prompt": "Answer the following multiple-choice question.\nReturn only one option: A, B, C, or D.\n\nQuestion:\nWhich option is correct?\n\nChoices:\nA. Apple\nB. Banana\nC. Cat\nD. Dog\n\nAnswer:",
    "max_tokens": 128,
    "temperature": 0.0
  }'
```

Expected sanity outputs:

```text
test_001 -> text should be "2"
test_002 -> text should be "A"
```

---

## 14. Operational Notes

- The Android device and edge server must be reachable on the same network unless using emulator-specific routing.
- Physical Android device should use the server machine's LAN IP, not `localhost`.
- If the server runs on a laptop, check firewall rules for port `8000`.
- Keep responses compact because Android correctness extraction expects answer-focused text.
- Include `server_latency_ms` from the server for network overhead analysis.
- Return confidence when possible, especially for Hybrid experiments.
- Avoid placing extra numbers inside `text` for math tasks because the Android evaluator extracts the last number.

---

## 15. Minimal Server Responsibilities

The edge server implementer should provide:

```text
1. POST /generate
2. JSON request parsing
3. LLM inference using the provided prompt
4. Compact answer text
5. Confidence score if available
6. Server-side latency measurement
7. Stable error JSON format
8. Optional GET /health
```

The Android app remains responsible for:

```text
1. Dataset loading
2. Prompt building
3. Policy selection
4. Hybrid fallback decision
5. Device battery/network/traffic measurement
6. Correctness evaluation
7. Trial logging
8. CSV export
```
