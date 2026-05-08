# Android 앱 구현 담당 AI에게 전달할 질문 및 요청사항

작성일: 2026-05-06

이 문서는 현재 구현된 FastAPI 클라우드 모델 서버와 Android 앱 `LLMExperimentDemo`를 연결하기 전에, Android 앱 구현 담당 AI에게 확인하거나 요청해야 할 내용을 정리한 것이다.

현재 서버는 이미 Ollama `qwen3:14b` 기반 추론 서버로 구현되어 있으며, 기본 API 계약은 `EDGE_SERVER_INTEGRATION.md`의 `/generate` 계약이 아니라 기존 클라우드 서버 계약인 `/v1/infer`이다.

따라서 Android 앱 쪽이 현재 서버 계약에 맞춰 수정될지, 아니면 서버 쪽에 Android 앱 호환용 `/generate` 어댑터를 추가할지 먼저 결정해야 한다.

## 1. 현재 서버 API 계약 확인

현재 서버에서 구현된 주요 엔드포인트는 다음과 같다.

```text
GET  /health
GET  /v1/models
POST /v1/infer
```

인증 정책:

```text
/health      인증 없음
/v1/models   X-API-Key 필요
/v1/infer    X-API-Key 필요
```

Android 앱 구현 담당 AI에게 다음을 확인해 달라고 요청한다.

1. 현재 앱의 edge 호출부를 `/generate` 대신 `/v1/infer`로 변경할 수 있는가?
2. 모든 edge 요청에 `X-API-Key` 헤더를 추가할 수 있는가?
3. 앱 설정 화면 또는 실험 설정에 서버 URL뿐 아니라 API 키도 저장하고 전달할 수 있는가?
4. 현재 앱의 `InferenceRequest` / `InferenceResult` 모델을 서버 응답 구조에 맞게 확장할 수 있는가?
5. 앱이 서버 응답의 `request_id`, `model.id`, `usage`, `timing` 필드를 받아 로그에 저장할 수 있는가?

## 2. API 경로 선택 관련 질문

현재 Android 앱 문서인 `EDGE_SERVER_INTEGRATION.md`는 다음 API를 기대한다.

```text
POST /generate
```

요청 예시:

```json
{
  "query_id": "test_001",
  "dataset": "gsm8k",
  "prompt": "Question...\nFinal answer:",
  "max_tokens": 128,
  "temperature": 0.0
}
```

하지만 현재 서버는 다음 API를 구현한다.

```text
POST /v1/infer
```

요청 예시:

```json
{
  "request_id": "test_001",
  "query": "Question...\nFinal answer:",
  "route_source": "benchmark",
  "eval_context": {
    "dataset": "gsm8k",
    "sample_id": "test_001"
  },
  "options": {
    "max_tokens": 128,
    "temperature": 0.0,
    "num_ctx": 4096,
    "think": false
  }
}
```

Android 앱 구현 담당 AI에게 다음 중 어느 방향이 더 적합한지 확인해야 한다.

### 선택지 A: Android 앱을 현재 서버 계약에 맞춘다

요청:

- `HttpEdgeEngine` 또는 이에 해당하는 실제 edge client가 `/v1/infer`를 호출하도록 구현한다.
- 기존 `query_id`는 서버의 `request_id`로 매핑한다.
- 기존 `prompt`는 서버의 `query`로 매핑한다.
- 기존 `dataset`은 `eval_context.dataset`에 넣는다.
- `route_source`는 baseline 평가 호출이므로 `"benchmark"`로 보낸다.
- `max_tokens`, `temperature`는 `options` 안에 넣는다.
- `think`는 기본적으로 `false`로 보낸다.
- `X-API-Key` 헤더를 추가한다.

장점:

- 서버 코드를 크게 바꾸지 않아도 된다.
- 서버의 기존 인증, 로깅, 에러 처리, Ollama metric 구조를 그대로 사용할 수 있다.
- `docs/09-android-integration-ai-prompt.md`와 서버 운영 가이드의 계약을 유지할 수 있다.

주의:

- Android 앱의 기존 `/generate` 전제와 DTO를 수정해야 한다.
- 앱의 `InferenceResult` 매핑 로직이 현재 서버 응답 구조를 이해해야 한다.

### 선택지 B: 서버에 `/generate` 호환 어댑터를 추가한다

요청:

- Android 앱은 기존 `EDGE_SERVER_INTEGRATION.md` 계약을 최대한 유지한다.
- 서버가 `POST /generate`를 추가 구현한다.
- 서버 내부에서는 `/generate` 요청을 기존 Ollama 호출 흐름으로 변환한다.
- 서버 응답은 Android 앱이 기대하는 `text`, `confidence`, `server_model`, `server_latency_ms`, `input_tokens`, `output_tokens` 형태로 반환한다.

장점:

- Android 앱의 기존 edge contract 변경이 적다.
- `DummyEdgeEngine`을 실제 `HttpEdgeEngine`으로 교체하기 쉽다.

주의:

- 서버에 `/v1/infer`와 `/generate` 두 계약이 공존한다.
- `/generate`의 인증 정책과 에러 응답 형식을 별도로 정해야 한다.
- 서버 요청 로그에서 `query_id`와 `dataset`을 어떻게 남길지 추가 설계가 필요하다.

## 3. Android 앱 쪽에 요청할 필수 변경사항

현재 Android 앱이 실제 서버를 호출하려면 다음 변경이 필요하다.

1. `INTERNET` 권한 추가

```xml
<uses-permission android:name="android.permission.INTERNET" />
```

2. 실제 HTTP client 구현

요청:

- `DummyEdgeEngine` 대신 실제 서버를 호출하는 `HttpEdgeEngine`을 구현한다.
- OkHttp 또는 Retrofit 중 하나를 사용한다.
- 네트워크 예외를 앱 바깥으로 throw하지 말고 실패한 `InferenceResult`로 변환한다.

3. 서버 URL 설정값 연결

요청:

- `SetupScreen`의 서버 URL 입력값이 실제 `TrialExecutionConfig` 또는 `BatchRunConfig`를 통해 inference layer까지 전달되게 한다.
- 물리 Android 기기에서는 `localhost`가 PC가 아니라 Android 기기 자신을 의미한다는 점을 반영한다.
- Cloudflare Tunnel을 쓸 경우 `https://<random>.trycloudflare.com`을 입력할 수 있어야 한다.

4. API 키 설정값 추가

요청:

- 서버가 `/v1/infer` 또는 인증이 걸린 `/generate`를 사용할 경우 `X-API-Key`를 요청 헤더에 넣는다.
- API 키를 코드 상수로 박지 말고 설정값으로 관리한다.
- 실험 설정 또는 앱 내부 설정에서 API 키를 바꿀 수 있게 한다.

5. timeout 설정

요청:

- 첫 모델 호출은 VRAM 로딩 때문에 오래 걸릴 수 있으므로 read/call timeout을 너무 짧게 잡지 않는다.
- 권장값:

```text
connect_timeout_ms: 10000
read_timeout_ms: 90000
write_timeout_ms: 10000
call_timeout_ms: 120000
```

6. 응답 매핑

`/v1/infer`를 호출하는 경우 Android `InferenceResult`에는 다음처럼 매핑한다.

| 서버 응답 필드 | Android 필드 |
| --- | --- |
| `answer` | `text` |
| `model.id` | `modelName` |
| `timing.inference_ms` | `serverLatencyMs` |
| `usage.input_tokens` | `inputTokens` |
| `usage.output_tokens` | `outputTokens` |
| HTTP 요청 전체 소요 시간 | `edgeClientLatencyMs` |
| 성공 여부 | `success` |
| 서버 `error.code` | `errorType` |

7. compact answer 처리

요청:

- GSM8K, MMLU 평가에서는 서버 응답 `text` 안에 불필요한 숫자나 메타데이터가 들어가면 기존 answer extractor가 흔들릴 수 있다.
- Android 프롬프트에서 "정답만 출력"을 강하게 지시한다.
- 서버가 반환하는 메타데이터는 `text`가 아니라 별도 JSON 필드에서만 읽는다.

## 4. 서버 담당자에게 Android AI가 알려줘야 할 정보

Android 앱 구현 담당 AI에게 다음 정보를 서버 담당자에게 알려 달라고 요청한다.

1. 앱 쪽에서 최종적으로 사용할 API 경로

```text
/v1/infer
또는
/generate
```

2. 앱 쪽에서 API 키 헤더를 넣을 수 있는지 여부

```text
X-API-Key: <server-api-key>
```

3. 앱의 현재 `InferenceRequest`와 `InferenceResult`를 수정해도 되는지 여부

4. `server_url`과 `api_key`를 어떤 설정 객체에 저장할 것인지

5. 실제 앱에서 사용할 timeout 값

6. Android 로그에 저장할 서버 응답 필드 목록

7. `query_id`와 서버 `request_id`를 동일하게 사용할 수 있는지 여부

8. Hybrid fallback에서 edge 요청이 발생한 경우 기존 local latency와 edge latency를 어떻게 함께 기록할지

9. plain HTTP가 필요한지, Cloudflare HTTPS만 사용할지

10. 실험에서 질문 원문과 모델 응답 원문을 CSV 또는 앱 로그에 저장할지 여부

## 5. 서버 쪽에서 추가 구현 가능성이 있는 항목

Android 앱 구현 담당 AI의 답변에 따라 서버 쪽에서 다음 작업이 필요할 수 있다.

### `/v1/infer`를 그대로 쓰기로 한 경우

서버 수정은 최소화된다.

필요할 수 있는 작업:

- `/health` 응답에 현재 모델명 필드 추가
- Android smoke test용 curl 예시 문서 보강
- 필요하면 CORS 설정 추가
- 서버 로그에서 `eval_context.dataset`, `eval_context.sample_id`가 잘 남는지 재확인

### `/generate`를 추가하기로 한 경우

서버에 다음 구현이 필요하다.

- `GenerateRequest` 스키마 추가
- `GenerateResponse` 스키마 추가
- `POST /generate` 라우트 추가
- `/generate` 요청을 기존 Ollama client 호출로 변환
- `query_id`를 내부 `request_id`로 사용
- `dataset`을 로그에 남김
- Android 앱이 기대하는 응답 필드 반환
- `/generate` 에러 응답 형식 결정
- `/generate` 인증 여부 결정
- `/generate` 테스트 추가

## 6. Android 앱 구현 담당 AI에게 보낼 요약 요청문

아래 문장을 Android 앱 구현 담당 AI에게 그대로 전달할 수 있다.

```text
현재 FastAPI 서버는 /generate가 아니라 /v1/infer 계약으로 구현되어 있습니다.

서버 엔드포인트:
- GET /health: 인증 없음
- GET /v1/models: X-API-Key 필요
- POST /v1/infer: X-API-Key 필요

기본 모델은 Ollama qwen3:14b이고, /v1/infer 응답에는 answer, model.id, usage, timing 필드가 포함됩니다.

질문:
1. Android 앱의 HttpEdgeEngine을 /v1/infer 계약에 맞춰 구현할 수 있나요?
2. query_id를 request_id로, prompt를 query로, dataset을 eval_context.dataset으로 매핑할 수 있나요?
3. 모든 edge 요청에 X-API-Key 헤더를 추가할 수 있나요?
4. 서버 URL과 API 키를 SetupScreen 또는 실험 설정에서 입력/저장/전달할 수 있나요?
5. InferenceResult에 server model, input/output tokens, server latency, edge client latency, error code를 매핑할 수 있나요?
6. 만약 앱 구조상 /generate 계약을 유지해야 한다면 알려주세요. 그 경우 서버에 /generate 호환 어댑터를 추가하겠습니다.

우선 어느 쪽이 더 적합한지 결정해 주세요:
- A: Android 앱을 /v1/infer에 맞춘다.
- B: 서버에 /generate 호환 엔드포인트를 추가한다.
```

## 7. 권장 방향

현재 단계의 권장 방향은 선택지 A, 즉 Android 앱의 실제 HTTP edge client를 `/v1/infer` 계약에 맞추는 것이다.

이유:

- 현재 서버의 인증, 로깅, 에러 처리, Ollama metric 수집이 모두 `/v1/infer` 중심으로 완성되어 있다.
- Android 라우터와 서버 로그를 `request_id` 기준으로 결합한다는 기존 프로젝트 문서 흐름과 맞다.
- `/generate`를 추가하면 계약이 두 개가 되어 이후 문서와 테스트 관리 비용이 늘어난다.

단, Android 앱 구조상 `/generate` 계약을 유지하는 편이 구현 비용이 훨씬 낮다면 서버에 호환 어댑터를 추가하는 방향도 가능하다.
