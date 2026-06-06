# Mobile Edge Routing App Demo

이 프로젝트는 Android 앱에서 LLM query를 **Edge 서버** 또는 **Cloud API** 중 어디로 보낼지 결정하는 Cloud-Edge Routing 데모 앱이다.

앱은 배터리 상태, dataset 종류, query 길이를 이용해 routing mode를 선택하고, 각 query를 Cloud 또는 Edge로 보낸다.

---

## 1. 프로젝트 개요

이 앱은 크게 두 가지 데모 화면을 제공한다.

### 1.1 Live Query Demo

사용자가 GPT 채팅처럼 직접 query를 입력하는 화면이다.

Live Query에서는 dataset label이 없기 때문에, 입력된 query 내용을 보고 dataset 유형을 heuristic으로 추정한다.

그 후 추정된 dataset, question length, battery mode를 이용해 Cloud 또는 Edge를 선택한다.

### 1.2 Dataset Dashboard Demo

미리 준비된 dataset을 100개 query 단위로 실행하는 화면이다.

각 query가 하나씩 처리되는 과정을 실시간으로 보여주며, router decision, selected backend, question length, latency, correctness, battery 정보 등을 dashboard 형태로 표시한다.

실제 inference 실행이 끝나면 결과를 CSV로 저장한다.

---

## 2. Branch 정보

현재 작업 브랜치:

```
demo-router-ui
```

기준 브랜치:

```
cloud-edge
```

---

## 3. 주요 기능

### 3.1 Battery-Based Router Mode

앱은 먼저 현재 배터리 잔량을 확인하고 router mode를 선택한다.

```
if battery >= 70:
    routerMode = PERFORMANCE

else if battery < 15:
    routerMode = POWER_SAVING

else:
    routerMode = BALANCED
```

정리하면 다음과 같다.

| Battery condition  | Router mode  |
| ------------------ | ------------ |
| battery >= 70      | PERFORMANCE  |
| 15 <= battery < 70 | BALANCED     |
| battery < 15       | POWER_SAVING |

배터리는 Cloud/Edge를 직접 결정하는 것이 아니라, 어떤 routing rule을 사용할지 결정한다.

---

## 4. Cloud / Edge Routing Rule

Router mode가 선택되면, dataset 종류와 question length를 이용해 최종 backend를 선택한다.

### 4.1 Performance Mode

배터리가 충분할 때 사용하는 mode이다.

| Dataset  | Condition           | Backend |
| -------- | ------------------- | ------- |
| ARC-Easy | Always              | EDGE    |
| MMLU     | question_len < 92   | CLOUD   |
| MMLU     | question_len >= 92  | EDGE    |
| GSM8K    | question_len < 367  | CLOUD   |
| GSM8K    | question_len >= 367 | EDGE    |
| Unknown  | Always              | EDGE    |

### 4.2 Balanced Mode

배터리가 중간 수준일 때 사용하는 mode이다.

| Dataset  | Backend |
| -------- | ------- |
| GSM8K    | CLOUD   |
| ARC-Easy | EDGE    |
| MMLU     | EDGE    |
| Unknown  | EDGE    |

### 4.3 Power-Saving Mode

배터리가 낮을 때 사용하는 mode이다.

| Dataset  | Condition           | Backend |
| -------- | ------------------- | ------- |
| GSM8K    | question_len >= 234 | CLOUD   |
| GSM8K    | question_len < 234  | EDGE    |
| ARC-Easy | Always              | EDGE    |
| MMLU     | Always              | EDGE    |
| Unknown  | Always              | EDGE    |

---

## 5. Live Query Logic

Live Query는 사용자가 직접 query를 입력하는 채팅형 데모 화면이다.

Live Query에는 실제 dataset label이 없기 때문에, query 내용을 보고 dataset을 heuristic으로 추정한다.

### 5.1 Dataset Heuristic

Live Query에서는 다음 조건을 이용해 dataset을 추정한다.

```
if query has at least 2 numbers
   and query has math-related words or math operators:
    detectedDataset = gsm8k

else if query has multiple-choice pattern
        and query has academic words:
    detectedDataset = mmlu

else if query has multiple-choice pattern:
    detectedDataset = arc_easy

else if query has academic words
        or query length >= 160:
    detectedDataset = mmlu

else:
    detectedDataset = arc_easy
```

### 5.2 Heuristic Feature

Live Query에서 사용하는 heuristic feature는 다음과 같다.

| Feature           | Meaning                                                             |
| ----------------- | ------------------------------------------------------------------- |
| hasMultipleChoice | A., B., C., D. 선택지 패턴 또는 "which of the following" 같은 표현 포함 여부       |
| numberCount       | query 안에 등장하는 숫자 개수                                                 |
| hasMathOperator   | +, -, *, /, =, <, > 같은 수식 기호 포함 여부                                  |
| mathWordHit       | total, cost, dollars, each, how many, how much 등 수학 문제 단어 포함 여부     |
| academicHit       | theory, biology, legal, medical, definition, concept 등 학술적 단어 포함 여부 |

### 5.3 Live Query 예시

입력:

```
What is the total cost if 3 pens cost 2 dollars each?
```

판단 과정:

```
numberCount = 2
mathWordHit = true
detectedDataset = gsm8k
battery = 76
routerMode = PERFORMANCE
question_len = 53
```

Performance mode에서 GSM8K는 다음 rule을 사용한다.

```
if question_len < 367:
    backend = CLOUD
else:
    backend = EDGE
```

따라서 결과는 다음과 같다.

```
CLOUD · PERFORMANCE · dataset=gsm8k · qLen=53
```

---

## 6. Dataset Dashboard Logic

Dataset Dashboard는 dataset에 포함된 query를 하나씩 실행하면서 routing 결과를 실시간으로 보여주는 화면이다.

Live Query와 달리 Dataset Dashboard에서는 각 row에 실제 dataset label이 존재한다.

따라서 dataset heuristic은 사용하지 않고, 실제 dataset label을 router에 전달한다.

### 6.1 Dataset Row Processing

각 query는 다음 흐름으로 처리된다.

```
for each item in dataset:

    dataset = item.dataset
    question = item.question
    goldAnswer = item.goldAnswer

    prompt = PromptBuilder.build(item)

    question_len = extractQuestionLength(prompt)

    battery = current battery percent
    routerMode = selectRouterMode(battery)

    backend = route(dataset, question_len, routerMode)

    run selected backend

    response = model response
    extractedAnswer = extract answer from response
    isCorrect = compare extractedAnswer with goldAnswer

    save TrialRecord
    update dashboard
```

### 6.2 Question Length Extraction

Dashboard에서는 전체 prompt 길이를 그대로 사용하지 않는다.

전체 prompt에는 instruction, choices, answer format 등이 포함되어 있기 때문에, router rule에는 question 본문 길이만 사용한다.

```
text = prompt

if text contains "Question:":
    text = substring after "Question:"

if text contains "Choices:":
    text = substring before "Choices:"

if text contains "Final answer:":
    text = substring before "Final answer:"

if text contains "Answer:":
    text = substring before "Answer:"

questionText = trim(text)
question_len = length(questionText)
```

### 6.3 Dataset Normalization

Dataset 이름은 router rule에 사용하기 전에 normalize한다.

```
normalize(dataset):
    dataset = lowercase(dataset)
    dataset = replace "-" with "_"
    dataset = replace " " with "_"
    dataset = remove suffix ".jsonl"
    dataset = trim(dataset)
```

예시:

| Original dataset name | Normalized name |
| --------------------- | --------------- |
| ARC-Easy              | arc_easy        |
| arc-easy              | arc_easy        |
| gsm8k_test.jsonl      | gsm8k_test      |
| MMLU                  | mmlu            |

---

## 7. Dataset Dashboard 화면

Dataset Dashboard는 100개 query가 하나씩 처리되는 과정을 실시간으로 보여준다.

화면에는 다음 정보가 표시된다.

| Section                 | Displayed information                                           |
| ----------------------- | --------------------------------------------------------------- |
| Progress                | 현재 query 번호, 전체 query 수, 진행률                                    |
| Current Router Decision | router mode, dataset, selected backend, question length, reason |
| Recent Results          | 최근 처리된 query들의 backend, qLen, result                            |
| CSV                     | real inference 완료 후 CSV 저장 경로                                   |

---

## 8. Dry Run Mode

Dataset Dashboard에는 Dry Run mode가 있다.

Dry Run mode는 실제 Cloud API나 Edge server를 호출하지 않고, router decision만 시뮬레이션한다.

용도:

* 서버 연결 전 UI 확인
* 100개 query가 하나씩 처리되는 dashboard 흐름 확인
* 데모 영상용 화면 검증

주의:

* Dry Run 결과는 실제 inference 결과가 아니다.
* Dry Run은 CSV export에 사용하지 않는다.
* 실제 실험 결과는 Real Inference 실행으로 수집해야 한다.

---

## 9. Real Inference Mode

Real Inference mode는 실제로 선택된 backend에 query를 전송한다.

```
if backend == CLOUD:
    send prompt to Gemini Cloud API

else if backend == EDGE:
    send prompt to Edge server
```

실행 후 다음 정보를 저장한다.

* response text
* extracted answer
* correctness
* selected backend
* router mode
* question length
* router reason
* latency
* battery before / after
* estimated energy
* network information
* device information

---

## 10. CSV Logging

실제 inference가 끝나면 결과를 CSV로 저장한다.

Router 관련 주요 컬럼은 다음과 같다.

| Column                  | Meaning                               |
| ----------------------- | ------------------------------------- |
| router_mode             | PERFORMANCE / BALANCED / POWER_SAVING |
| router_selected_backend | CLOUD 또는 EDGE                         |
| router_question_len     | router가 사용한 question length           |
| router_rule_reason      | 해당 backend가 선택된 이유                    |

기타 주요 컬럼:

* query_id
* dataset
* prompt
* gold_answer
* response_text
* extracted_answer
* is_correct
* latency
* battery_percent_before
* battery_percent_after
* estimated_energy_mwh
* device_model
* android_version

---

## 11. 주요 파일 구조

### MainActivity

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/MainActivity.kt
```

화면 전환을 관리한다.

### SetupScreen

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/ui/SetupScreen.kt
```

앱 시작 화면이다.

Dataset 선택, server URL 입력, API key 입력, demo 화면 이동 버튼을 포함한다.

### LiveQueryDemoScreen

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/ui/LiveQueryDemoScreen.kt
```

GPT 스타일 채팅형 Live Query 화면이다.

### DatasetDashboardDemoScreen

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/ui/DatasetDashboardDemoScreen.kt
```

100개 query를 하나씩 처리하는 dashboard 화면이다.

Dry Run mode와 Real Inference mode를 포함한다.

### BatteryRuleRouter

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/runner/BatteryRuleRouter.kt
```

Cloud/Edge routing rule이 구현된 핵심 파일이다.

### RouterConfig

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/runner/RouterConfig.kt
```

Battery threshold와 question length threshold를 정의한다.

### QueryFeatureExtractor

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/runner/QueryFeatureExtractor.kt
```

question text를 추출하고 question length를 계산한다.

### LiveQueryDatasetDetector

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/runner/LiveQueryDatasetDetector.kt
```

Live Query 입력을 보고 dataset 유형을 heuristic으로 추정한다.

### TrialExecutor

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/runner/TrialExecutor.kt
```

단일 query trial을 실행하고 router decision 정보를 저장한다.

### CsvExporter

```
app/src/main/java/com/kimjiahn/llmexperimentdemo/logging/CsvExporter.kt
```

TrialRecord를 CSV 파일로 export한다.

---

## 12. Build

Debug APK build:

```
./gradlew assembleDebug
```

연결된 Android device에 설치:

```
./gradlew installDebug
```

---

## 13. Git Workflow

현재 작업 브랜치:

```
demo-router-ui
```

브랜치 push:

```
git push -u origin demo-router-ui
```

---

## 14. Notes

* Live Query는 채팅형 데모 화면이므로 correctness를 계산하지 않는다.
* Dataset Dashboard는 correctness 계산과 CSV export를 포함한다.
* Dry Run은 UI 검증용이며 실제 inference를 수행하지 않는다.
* Real Inference를 실행하려면 Edge server URL과 Cloud API key가 필요하다.
* Router는 먼저 battery로 mode를 선택하고, 이후 dataset과 question length로 Cloud/Edge를 결정한다.
