# Mobile Edge Routing App Demo

Android 기반 LLM 추론 실험 앱입니다. 현재 브랜치의 목적은 **Gemini Cloud 경로와 Edge Server 경로를 같은 데이터셋으로 실행하고**, 지연 시간, 배터리, 네트워크, 정답 여부, CSV 로그를 비교할 수 있게 만드는 것입니다.

이 버전은 최종 라우터 구현이 아닙니다. `ALWAYS_HYBRID`와 자동 라우팅은 현재 실험 범위에서 비활성화되어 있으며, 우선 Cloud vs Edge 기준 데이터를 수집하는 데 초점을 둡니다.

## Current Scope

현재 UI와 실행기는 다음 정책을 표시합니다.

```text
ALWAYS_CLOUD
ALWAYS_EDGE
ALWAYS_HYBRID
```

실제 동작은 다음과 같습니다.

| Policy | Current behavior | Engine | Status |
| --- | --- | --- | --- |
| `ALWAYS_CLOUD` | Gemini API로 직접 요청 | `GeminiCloudLocalEngine` | Active |
| `ALWAYS_EDGE` | 외부 Edge 서버의 `/v1/infer`로 요청 | `HttpEdgeEngine` | Active |
| `ALWAYS_HYBRID` | 지원하지 않는 정책으로 실패 결과 반환 | Disabled | Unsupported |

`ALWAYS_CLOUD`는 이름 그대로 Cloud 경로입니다. 예전 Local 정책 이름은 제거되었고, Gemini 결과의 `finalAnswerSource`도 `"CLOUD"`로 기록됩니다.

## Main Features

- 데이터셋 선택 및 로드
- 실행 정책 선택
- 단일 질의 실행
- 전체 데이터셋 배치 실행
- Gemini Cloud 추론
- Edge 서버 추론
- 배터리 상태 기록
- 네트워크 상태 및 RX/TX 바이트 기록
- 클라이언트 지연 시간, 서버 지연 시간, 네트워크 오버헤드 기록
- 답변 추출 및 정답 여부 평가
- Trial 로그 저장
- CSV 내보내기
- 배치 실행 중 partial CSV 저장

## Execution Flow

### ALWAYS_CLOUD

`ALWAYS_CLOUD`는 앱에서 Gemini API를 직접 호출합니다.

```text
Dataset item
  -> PromptBuilder
  -> GeminiCloudLocalEngine
  -> Gemini API
  -> InferenceResult(finalAnswerSource = "CLOUD")
  -> TrialRecord
  -> CSV export
```

주요 기록 값:

```text
policy = ALWAYS_CLOUD
selected_mode = CLOUD
final_answer_source = CLOUD
server_model = gemini-2.5-flash
local_latency_ms = Gemini request latency
edge_client_latency_ms = empty
server_latency_ms = empty
```

참고: 기존 스키마 호환성을 위해 필드 이름 `local_latency_ms`는 그대로 유지됩니다. Cloud 요청 지연 시간이 이 필드에 기록됩니다.

### ALWAYS_EDGE

`ALWAYS_EDGE`는 사용자가 입력한 Edge 서버 URL로 요청을 보냅니다.

```text
Dataset item
  -> PromptBuilder
  -> HttpEdgeEngine
  -> POST {server_url}/v1/infer
  -> InferenceResult(finalAnswerSource = "EDGE")
  -> TrialRecord
  -> CSV export
```

주요 기록 값:

```text
policy = ALWAYS_EDGE
selected_mode = EDGE
final_answer_source = EDGE
edge_client_latency_ms = Android client observed latency
server_latency_ms = response timing.inference_ms
network_overhead_ms = edge_client_latency_ms - server_latency_ms
```

### ALWAYS_HYBRID

`ALWAYS_HYBRID`는 현재 Cloud vs Edge 실험 범위에서 비활성화되어 있습니다. 선택 시 실제 Hybrid 추론을 수행하지 않고 unsupported 결과를 기록합니다.

```text
success = false
error_type = UNSUPPORTED_POLICY: ALWAYS_HYBRID is disabled for the current Cloud vs Edge experiment scope.
final_answer_source = UNSUPPORTED
```

## Project Structure

```text
app/src/main/java/com/kimjiahn/llmexperimentdemo/
  data/
    DatasetItem.kt
    DatasetLoader.kt
    PromptBuilder.kt
    AnswerExtractor.kt

  inference/
    InferenceEngine.kt
    InferenceRequest.kt
    InferenceResult.kt
    GeminiCloudLocalEngine.kt
    HttpEdgeEngine.kt
    CloudModelServerClient.kt

  monitor/
    DeviceStateSnapshot.kt
    BatteryMonitor.kt
    NetworkMonitor.kt
    TrafficMonitor.kt

  logging/
    TrialRecord.kt
    TrialRepository.kt
    CsvExporter.kt

  runner/
    ExecutionPolicy.kt
    TrialExecutor.kt
    BatchRunner.kt
    TrialExecutionConfig.kt
    BatchRunConfig.kt

  ui/
    SetupScreen.kt
    BatchRunScreen.kt
    AppScreen.kt

  MainActivity.kt
```

## Configuration

### Gemini API Key

`ALWAYS_CLOUD`를 실행하려면 루트 프로젝트의 `local.properties`에 Gemini API key를 추가합니다.

```properties
GEMINI_API_KEY=your_gemini_api_key_here
```

Gradle은 이 값을 `BuildConfig.GEMINI_API_KEY`로 주입합니다. 값이 비어 있으면 Gemini 경로는 실패 결과를 반환하며, `errorType`은 `GEMINI_API_KEY_MISSING`이 됩니다.

### Edge Server URL and API Key

`ALWAYS_EDGE`를 실행하려면 앱의 Setup 화면에서 다음 값을 입력합니다.

```text
server_url = https://your-edge-server.example.com
api_key = your_edge_server_api_key
```

앱은 `server_url`을 정규화한 뒤 다음 엔드포인트로 요청합니다.

```http
POST /v1/infer
Accept: application/json
Content-Type: application/json; charset=utf-8
X-API-Key: <api_key>
```

요청 본문 예시:

```json
{
  "request_id": "gsm8k-test-0",
  "query": "Prompt text...",
  "route_source": "benchmark",
  "eval_context": {
    "run_id": "demo_session",
    "dataset": "gsm8k",
    "sample_id": "gsm8k-test-0"
  },
  "options": {
    "max_tokens": 128,
    "temperature": 0.0,
    "num_ctx": 4096,
    "think": false
  }
}
```

응답에서 앱이 사용하는 주요 필드:

```json
{
  "status": "success",
  "request_id": "gsm8k-test-0",
  "answer": "42",
  "model": {
    "id": "edge-model-id"
  },
  "usage": {
    "input_tokens": 100,
    "output_tokens": 20
  },
  "timing": {
    "inference_ms": 1234
  }
}
```

## Dataset

앱은 `app/src/main/assets/datasets/` 아래의 JSONL 데이터셋을 사용합니다. 현재 UI에서 선택 가능한 기본 파일은 다음과 같습니다.

```text
datasets/gsm8k_test.jsonl
datasets/mmlu_test.jsonl
datasets/test.jsonl
```

각 줄은 하나의 샘플입니다. `DatasetLoader`가 데이터셋별 형식을 앱 내부의 `DatasetItem`으로 변환합니다.

GSM8K 스타일 예시:

```json
{"id":"gsm8k-test-0","question":"Question text...","answer":"#### 42"}
```

MMLU 스타일 예시:

```json
{"id":"mmlu-test-0","question":"Question text...","choices":["A","B","C","D"],"answer":"C","subject":"business_ethics"}
```

## Logged Metrics

각 실행 결과는 `TrialRecord`로 저장되고 CSV로 내보낼 수 있습니다. 주요 컬럼은 다음과 같습니다.

```text
experiment_id
session_id
trial_id
policy
selected_mode
final_answer_source
edge_request_id
server_model
input_tokens
output_tokens
http_status_code
server_timing_json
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

CSV 파일은 앱 내부 files directory에 저장됩니다. UI에서 전체 CSV export와 partial CSV 저장을 실행할 수 있습니다.

## Build and Run

### Requirements

- Android Studio
- Android SDK
- JDK 11 compatible environment
- Android device or emulator
- Network access for Gemini or Edge server experiments

### Build

Windows PowerShell:

```powershell
.\gradlew.bat assembleDebug
```

macOS/Linux:

```bash
./gradlew assembleDebug
```

Android Studio에서는 프로젝트를 열고 Gradle sync 후 Run 버튼으로 실행할 수 있습니다.

## Experiment Procedure

권장 실행 절차:

```text
1. local.properties에 GEMINI_API_KEY를 설정한다.
2. Edge 실험을 할 경우 Edge server_url과 api_key를 준비한다.
3. Android 기기 또는 에뮬레이터에 앱을 설치한다.
4. Setup 화면에서 dataset, policy, server_url, api_key를 설정한다.
5. Test Server로 Edge 서버 연결을 확인한다.
6. Go to Batch Run으로 이동한다.
7. Run Single Dataset Query로 단일 샘플을 먼저 확인한다.
8. Run One Full Trial 또는 Start Batch를 실행한다.
9. Export CSV 또는 Save Partial CSV로 결과를 저장한다.
10. ALWAYS_CLOUD와 ALWAYS_EDGE 결과를 비교 분석한다.
```

측정 편차를 줄이려면 같은 데이터셋 순서, 같은 네트워크, 비슷한 배터리 상태, 고정된 화면 밝기, 백그라운드 앱 최소화를 유지하는 것이 좋습니다.

## Current Status

현재 구현 완료:

- `ALWAYS_CLOUD` 정책
- Gemini API 기반 Cloud 추론
- `finalAnswerSource = "CLOUD"` 기록
- `ALWAYS_EDGE` 정책
- Edge 서버 `/v1/infer` 연동
- `finalAnswerSource = "EDGE"` 기록
- `ALWAYS_HYBRID` unsupported 처리
- Setup / Batch Run UI
- 단일 실행 및 배치 실행
- 배터리, 네트워크, 트래픽 로깅
- Trial 저장 및 CSV export

현재 의도적으로 하지 않는 것:

- 자동 라우터 정책
- Hybrid fallback 실행
- `TrialRecord` 스키마 변경
- 결과 저장 스키마 변경
- 데이터셋 로딩 방식 변경
- 배터리 로깅 방식 변경

## Notes

- `HttpEdgeEngine`, `InferenceRequest`, `InferenceResult`, `TrialRecord` 스키마는 Cloud 정책명 변경 작업에서 유지되었습니다.
- 과거 실험 CSV에 `ALWAYS_LOCAL` 또는 `final_answer_source = LOCAL` 값이 있을 수 있습니다. 새 실행 결과는 Cloud 경로에서 `ALWAYS_CLOUD`와 `CLOUD`를 사용합니다.
- `local_latency_ms` 필드명은 기존 CSV 호환성을 위해 유지됩니다.

## Contributors

Team Charge

```text
Jiahn Kim
Jinwoo Seo
SeokHwa Hong
Eunho Koh
```
