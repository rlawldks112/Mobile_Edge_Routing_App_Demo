# Server Attach Fix Plan

## Goal

현재 통합 브랜치는 서버 연결 코드를 테스트해야 하지만, 동료가 만든 local backend의 native 파일이 아직 포함되어 있지 않다.

목표는 다음과 같다.

- Android 앱이 빌드되고 실행되어야 한다.
- 앱에서는 server only, 즉 `ALWAYS_EDGE` 경로만 테스트한다.
- 실제 서버 호출은 `/health`, `/v1/models`, `/v1/infer` 계약을 사용한다.
- `/generate` endpoint는 사용하지 않는다.
- 동료의 local 구현 파일은 삭제하거나 임의로 고치지 않는다.
- local backend가 없는 현재 상태에서는 local 호출만 명확한 실패 결과를 내고 앱 전체는 크래시하지 않게 한다.

## Current Problem

`origin/Local` 브랜치의 local model 구조는 다음 파일들을 기대한다.

- `app/src/main/cpp/CMakeLists.txt`
- `app/src/main/cpp/...` JNI/C++ bridge
- `LlamaNative` Kotlin bridge
- llama.cpp 또는 prebuilt native library

하지만 현재 워크트리에는 위 native backend 파일이 없다.

그 결과:

- `app/build.gradle.kts`가 없는 `src/main/cpp/CMakeLists.txt`를 항상 참조한다.
- `DummyLocalEngine.kt`가 없는 `LlamaNative`를 참조한다.
- 따라서 서버 코드가 정상이어도 Android 앱 빌드가 실패한다.

## Temporary Server-Only Policy

현재 단계에서는 local backend를 실제 실행 대상으로 보지 않는다.

정책:

- 기본 실행 정책은 `ALWAYS_EDGE`로 둔다.
- 사용자는 `ALWAYS_CLOUD`, `ALWAYS_HYBRID`를 선택하지 않고 server only만 테스트한다.
- local 관련 UI와 `DummyLocalEngine.kt`는 유지한다.
- local native backend가 없을 때만 stub `LlamaNative`를 컴파일한다.
- stub은 local 모델 로딩과 생성을 성공처럼 위장하지 않고 `LOCAL_BACKEND_UNAVAILABLE` 오류를 반환한다.

## Code Changes

### 1. Conditional Native Build

`app/build.gradle.kts`에서 다음 조건을 둔다.

- `app/src/main/cpp/CMakeLists.txt`가 있으면 기존 CMake native build를 활성화한다.
- 해당 파일이 없으면 CMake native build를 비활성화한다.

이렇게 하면 실제 local backend 파일이 들어오기 전에는 앱이 server-only 용도로 빌드될 수 있다.

### 2. Local Stub Source Set

`app/src/localStub/java` source set을 추가한다.

조건:

- `app/src/main/cpp/CMakeLists.txt`가 없을 때만 `src/localStub/java`를 main source set에 포함한다.

추가 파일:

- `app/src/localStub/java/com/kimjiahn/llmexperimentdemo/inference/LlamaNative.kt`

stub 동작:

- `init()`, `shutdown()`, `unload()`은 no-op
- `loadModel()`은 `LOCAL_BACKEND_UNAVAILABLE` 오류 문자열 반환
- `generate()`는 `ERROR: LOCAL_BACKEND_UNAVAILABLE` 문자열 반환

### 3. Default Policy

기본 정책을 `ALWAYS_EDGE`로 변경한다.

수정 위치:

- `MainActivity.kt`
- `SetupScreen.kt`

local/hybrid 선택지는 유지하지만, 현재 테스트 절차에서는 선택하지 않는다.

## Future Local + Server Integration Reset

동료의 local backend 구현 파일이 들어오면 다음 상태를 확인한다.

1. `app/src/main/cpp/CMakeLists.txt`가 존재하는지 확인한다.
2. JNI/C++ bridge 파일이 `app/src/main/cpp` 아래에 존재하는지 확인한다.
3. 실제 `LlamaNative` bridge가 main source set에 존재하는지 확인한다.
4. llama.cpp source, git submodule, 또는 prebuilt `.so` 파일이 포함되어 있는지 확인한다.
5. `./gradlew assembleDebug`가 native backend 포함 상태에서 성공하는지 확인한다.

`CMakeLists.txt`가 들어오면 현재 Gradle 조건에 의해 `src/localStub/java`는 더 이상 컴파일되지 않는다.
따라서 실제 local backend와 stub이 동시에 활성화되지 않아야 한다.

## Server Validation Checklist

server only 테스트 시 확인할 항목:

- 실제 실험 데이터셋은 `app/src/main/assets/datasets/gsm8k_test.jsonl`과 `app/src/main/assets/datasets/mmlu_test.jsonl`을 사용
- 현재 `DatasetLoader`는 Android assets에서 읽으므로 데이터셋 파일은 컴퓨터의 프로젝트 assets 폴더에 넣고 APK를 다시 빌드해야 함
- Setup 화면에서 `server_url` 입력 가능
- Setup 화면에서 `api_key` 입력 가능
- `Test Server` 버튼으로 `GET /health` 성공 확인
- `GET /v1/models`에서 `qwen3:14b available` 확인
- `ALWAYS_EDGE` 실행 시 `POST /v1/infer` 호출
- Android `queryId`와 서버 응답 `request_id` 일치
- 서버 응답 `answer`가 `responseText`로 저장
- `edge_request_id`, `server_model`, `input_tokens`, `output_tokens`, `http_status_code`, `server_timing_json` CSV 저장 가능
- 401, 422, 503, 504, network, parse error 구분 가능

## Non-Goals

현재 수정은 다음을 하지 않는다.

- 실제 local GGUF inference 구현
- `DummyLocalEngine.kt` 삭제
- local/hybrid 정책 제거
- 동료 native backend 구조 변경
- 서버 URL 또는 API key 하드코딩
