

https://github.com/user-attachments/assets/1a89272b-0535-495f-8dfe-67c237344de1

# AI Arena (AI 모델 비교기)

하나의 프롬프트로 여러 AI 모델(OpenAI, Anthropic, Google)의 응답을 동시에 비교하고 테스트할 수 있는 웹 어플리케이션입니다. 각 AI 모델의 응답 시간(Latency), 소모 토큰 수 및 예상 비용을 한눈에 확인할 수 있습니다.

## 🚀 주요 기능
* **실시간 스트리밍 (SSE)**: 각 AI 모델의 응답이 완료되는 대로 화면에 즉시 표시됩니다 (기다림 없는 빠른 피드백).
* **동시 호출 (Non-blocking)**: Spring WebFlux를 활용하여 모든 AI 모델을 병렬로 동시 호출합니다.
* **비용 및 지연 시간 분석**: 모델별 응답 속도와 토큰 사용량 기반의 예상 비용(USD)을 계산하여 보여줍니다.
* **다양한 모델 지원**:
  * **OpenAI**: GPT-4o, GPT-4o Mini
  * **Anthropic**: Claude 3.5 Sonnet
  * **Google**: Gemini 1.5 Flash, Gemini 1.5 Pro
* **유연한 API 키 관리**: UI 화면에서 직접 각 서비스의 API 키를 입력하여 안전하게 사용할 수 있습니다.

---

## 🛠 사용 기술 스택

### Backend
* **Java** (최신 버전 호환)
* **Spring Boot 4.x**
* **Spring WebFlux**: 비동기 논블로킹 I/O 기반 병렬 처리
* **Spring AI**: LLM 모델 연동 (OpenAI, Anthropic, Google Gemini Starters)
* **SSE (Server-Sent Events)**: 서버 -> 클라이언트 단방향 실시간 데이터 스트리밍

### Frontend
* **Thymeleaf**: 서버 사이드 렌더링 엔진
* **HTML/CSS/Vanilla JS**: 프론트엔드 UI 및 SSE 스트림 수신 (`EventSource`)
* LocalStorage (히스토리 저장 용도)

---

## 💻 로컬 실행 방법

### 1. 사전 준비 (Prerequisites)
* Java 21 이상 (프로젝트 설정에 따라 호환되는 JDK 필요)
* 각 AI 서비스(OpenAI, Anthropic, Google Gemini)의 API Key

### 2. 프로젝트 빌드 및 실행
터미널(또는 명령 프롬프트)을 열고 프로젝트 루트 경로에서 아래 명령어를 실행합니다.

**Windows:**
```cmd
gradlew.bat bootRun
```

**Mac / Linux:**
```bash
./gradlew bootRun
```

### 3. 접속 및 사용
1. 웹 브라우저를 열고 `http://localhost:8080` 에 접속합니다.
2. 메인 화면(Index)에서 비교하고 싶은 AI 모델들을 체크합니다.
3. 사용할 서비스의 **API Key**를 입력란에 기입합니다.
4. 질문(Prompt)을 작성하고 **[결과 비교하기]** 버튼을 클릭합니다.
5. 실시간으로 각 모델의 답변과 속도, 비용이 표시되는 것을 확인합니다.

> #### **[참고]** API Key 발급 방법
> - OpenAI: https://platform.openai.com/api-keys
> - Anthropic: https://platform.anthropic.com/api-keys
> - Google: https://aistudio.google.com/app/api-keys

---

## 📂 프로젝트 핵심 구조
* `AiArenaController`: 화면 라우팅(`/`, `/result`, `/history`) 및 SSE 스트림 API(`/api/arena/compare-stream`) 제공
* `AiArenaService`: 각 Provider(OpenAI, Anthropic, Gemini)별 Spring AI 클라이언트를 활용하여 비동기 병렬 호출(`Flux.merge`) 및 비용 계산 로직 수행
* `AiProperties`: `application.yml`에 정의된 모델별 단가 및 식별자 정보 매핑
* `AiCompareResultDto`: 화면으로 전달되는 최종 결과 데이터 포맷

