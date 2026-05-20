# AI Arena - 시스템 설계 및 아키텍처 문서

이 문서는 다중 AI 모델(OpenAI, Anthropic, Google)의 응답을 동시에 비교할 수 있는 **AI Arena** 애플리케이션의 내부 패키지 구조, 각 파일의 역할 및 주요 메서드/설정값에 대한 상세한 설계 명세입니다.

---

## 1. 전체 패키지 구조
```text
org.dyheo.aiarena
 ┣ 📂 config       # 시스템 환경 설정 및 프로퍼티 바인딩
 ┣ 📂 controller   # View 라우팅 및 API(SSE) 엔드포인트
 ┣ 📂 dto          # 계층 간 데이터 교환 객체 (Data Transfer Object)
 ┗ 📂 service      # 비즈니스 핵심 로직 (AI 모델 병렬 비동기 호출 등)
```

---

## 2. 패키지 및 파일 상세 명세

### 📦 `org.dyheo.aiarena.config` (설정 계층)
스프링 빈(Bean) 등록 및 `application.yml`의 환경 변수를 애플리케이션에 매핑하는 역할을 담당합니다.

*   **`AiProperties.java`**
    *   **역할**: `application.yml`의 `ai.*` 설정값을 자바 객체로 강력한 타입 바인딩(Strong-typed Binding)을 해주는 클래스입니다.
    *   **주요 클래스 구조**:
        *   `OpenAiConfig`, `AnthropicConfig`, `GoogleConfig`: 각 제공자별 기본 URL 등을 담습니다.
        *   `ModelConfig`: 각 개별 모델(gpt-4o, claude-3-5-sonnet 등)의 ID, 표시 이름, 입력/출력 토큰당 단가(`inputPricePerMillion`, `outputPricePerMillion`)를 관리합니다.

*   **`WebClientConfig.java`**
    *   **역할**: (일부 직결 API용) 넉넉한 타임아웃과 버퍼를 가진 `WebClient`를 제공합니다. AI 모델 호출은 응답 시간이 길고 데이터량이 많을 수 있으므로 이에 최적화된 Netty 설정을 담고 있습니다.
    *   **주요 설정값**:
        *   `CONNECT_TIMEOUT_MS`: 10,000ms (10초)
        *   `READ_TIMEOUT_SEC`: 120초 (LLM 추론 시간 고려)
        *   `MAX_MEMORY_MB`: 10MB (대용량 JSON 버퍼 제한 해제)

*   **`AppConfig.java`**
    *   **역할**: `ObjectMapper` 등 전역적으로 사용되는 공통 스프링 빈을 설정합니다.

### 📦 `org.dyheo.aiarena.controller` (웹 계층)
사용자로부터 들어오는 HTTP 요청을 처리하고 적절한 응답(HTML 또는 SSE 스트림)을 반환합니다.

*   **`AiArenaController.java`**
    *   **역할**: Thymeleaf 뷰 렌더링 라우팅과 실시간 결과 스트리밍 API를 모두 제공하는 메인 컨트롤러입니다.
    *   **주요 메서드**:
        *   `index()`: `GET /` - 초기 프롬프트 및 API 키 입력 폼 화면 반환.
        *   `result(...)`: `GET /result` - 결과 화면 렌더링 전, URL 파라미터(모델 목록, 프롬프트 등)를 Model에 담아 전달.
        *   `history()`: `GET /history` - 로컬스토리지 기반의 과거 검색 기록 화면 반환.
        *   `compareStream(...)`: `GET /api/arena/compare-stream` - **(핵심)** 클라이언트의 폼 데이터를 받아 `AiArenaService`에 넘기고, 처리된 결과를 `text/event-stream` 형태의 `Flux<ServerSentEvent>`로 브라우저에 실시간 스트리밍합니다. 완료 시 `done` 이벤트를 쏴줍니다.

### 📦 `org.dyheo.aiarena.service` (비즈니스 계층)
Spring WebFlux의 Project Reactor(`Mono`, `Flux`)를 기반으로 핵심 비즈니스 로직을 처리합니다.

*   **`AiArenaService.java`**
    *   **역할**: 사용자가 선택한 여러 AI 모델에 대해 동시에 HTTP 통신을 걸고(Fan-out), 결과를 수합하여 반환합니다.
    *   **주요 메서드**:
        *   `compareAll(...)`: 선택된 모델 리스트를 순회하며 각각의 AI 호출(`Mono`)을 리스트로 묶은 뒤 `Flux.merge()`로 병합하여 **비동기 병렬 스트림**을 생성합니다.
        *   `callOpenAi(...)`, `callAnthropic(...)`, `callGemini(...)`:
            *   각 제공자별 Spring AI `ChatModel`을 동적으로 빌드합니다.
            *   `chatModel.call(...)`이라는 동기(Blocking) 호출을 안전하게 병렬 처리하기 위해 전체 과정을 `Mono.defer()`로 감싸고 **`.subscribeOn(Schedulers.boundedElastic())`** 스레드 풀에 위임합니다.
            *   API 요청 전/후의 시간차를 이용해 `latencyMs`(응답 속도)를 계산합니다.
        *   `parseOpenAiResponse(...)` 등 (파싱 로직): 각 모델에서 반환된 `ChatResponse` 객체를 파싱하여 토큰 사용량과 응답 텍스트를 추출하고, `calculateCost`를 호출합니다.
        *   `calculateCost(...)`: 사용된 입력/출력 토큰과 `application.yml`에 정의된 100만 토큰당 가격(USD)을 곱해 최종 예상 비용을 산출합니다.
        *   `handleError(...)`: 네트워크 에러나 키 오류 발생 시 서버가 죽지 않도록 예외를 캐치하고 에러 전용 DTO를 반환하게 돕습니다.

### 📦 `org.dyheo.aiarena.dto` (데이터 전송 계층)
*   **`AiCompareResultDto.java`**
    *   **역할**: 클라이언트(브라우저)로 SSE를 통해 전송될 최종 JSON 데이터 규격입니다.
    *   **주요 필드**: `modelKey`, `displayName`, `responseText`, `latencyMs`, `inputTokens`, `outputTokens`, `estimatedCostUsd`, `error`, `errorMessage` 등.

*   **`ComparisonSuiteWrapper.java`**
    *   **역할**: 여러 비교 결과를 논리적인 그룹(Suite)으로 묶을 때 사용하는 래퍼 객체입니다.

### 📂 `src/main/resources` (설정 및 리소스 계층)
*   **`application.yml`**
    *   **역할**: 서버 포트(8080), 로그 레벨 설정, AI 모델별 메타데이터를 저장합니다.
    *   **주요 설정값**:
        *   `ai.models.*`: 개별 모델의 Provider 지정, UI 노출 이름(`display-name`), 토큰당 가격 정보(2025년 기준)를 중앙에서 통제합니다.

*   **`templates/` (Thymeleaf Views)**
    *   `index.html`: TailwindCSS 등으로 구성된 진입 화면. 사용자 입력 폼.
    *   `result.html`: Server-Sent Events(`EventSource` API)를 수신하여 자바스크립트로 DOM을 실시간 업데이트하는 결과 출력 화면.
    *   `history.html`: 브라우저 LocalStorage에 저장된 이전 프롬프트 및 비교 결과 내역을 조회하는 화면.
