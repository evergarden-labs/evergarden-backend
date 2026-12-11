<div align="center">

# 🌱 EverGarden Backend

**여행 기록을 남이 그대로 가져다 쓸 수 있는 코스로 바꾸는 아카이빙 플랫폼의 API 서버**

<img src="docs/screenshots/app-garden.png" width="150" alt="정원" />
<img src="docs/screenshots/app-planner.png" width="150" alt="플래너" />
<img src="docs/screenshots/app-archive.png" width="150" alt="아카이브" />
<img src="docs/screenshots/app-community.png" width="150" alt="커뮤니티" />
<img src="docs/screenshots/app-capsule.png" width="150" alt="타임캡슐" />

![Java](https://img.shields.io/badge/Java-21-007396?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.1-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-4169E1?logo=postgresql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-7-DC382D?logo=redis&logoColor=white)
![AWS](https://img.shields.io/badge/AWS-EC2_·_RDS_·_S3-FF9900?logo=amazonwebservices&logoColor=white)
![Caddy](https://img.shields.io/badge/Caddy-2-1F88C0?logo=caddy&logoColor=white)

**API** `https://evergarden-api.space` · **관리자** [admin.evergarden-api.space](https://admin.evergarden-api.space)

</div>

사진은 갤러리에, 동선은 지도 앱에, 감상은 일기장에 흩어져 여행의 서사가 휘발된다.
에버가든은 이를 한곳에 모으고, **남이 그대로 가져다 쓸 수 있는 코스**로 구조화한다.
개인의 주관적 기록에 한국관광 콘텐츠랩의 공신력 있는 관광 데이터를 붙여 정보의 빈틈을 메운다.

이 저장소는 iOS 앱([evergarden-ios](https://github.com/evergarden-labs/evergarden-ios)) ·
안드로이드 앱([evergarden-android](https://github.com/evergarden-labs/evergarden-android)) ·
관리자 웹([evergarden-admin](https://github.com/evergarden-labs/evergarden-admin))이 함께 쓰는 서버다.

<br/>

## 목차

- [🏗️ 한눈에 보는 구조](#️-한눈에-보는-구조)
- [✨ 기술적으로 신경 쓴 것](#-기술적으로-신경-쓴-것)
- [🧭 도메인 지도](#-도메인-지도)
- [🗂️ 데이터 모델](#️-데이터-모델)
- [🔐 인증](#-인증)
- [🚀 실행 · 테스트](#-실행--테스트)
- [📚 문서](#-문서)
- [⚙️ 배포에 필요한 환경변수](#️-배포에-필요한-환경변수)

<br/>

## 🏗️ 한눈에 보는 구조

```mermaid
flowchart LR
    ios["📱 iOS 앱<br/>SwiftUI"]
    android["🤖 안드로이드 앱<br/>Jetpack Compose"]
    web["🖥️ 관리자 웹<br/>React"]

    subgraph ec2["AWS EC2"]
        caddy["Caddy<br/>자동 HTTPS · 리버스 프록시"]
        blue["app-blue<br/>Spring Boot"]
        green["app-green<br/>Spring Boot"]
        redis[("Redis 7<br/>리프레시 토큰")]
        static["관리자 웹<br/>정적 파일"]
    end

    rds[("RDS<br/>PostgreSQL 18")]
    s3[("S3<br/>사진 · 영상")]
    tour["한국관광 콘텐츠랩<br/>TourAPI"]
    kakao["카카오 로컬 API<br/>주소 → 좌표<br/>(지역 중심점, 최초 1회)"]
    kakaomap["카카오맵 SDK<br/>지도 표시"]
    social["구글 · 카카오 · 네이버<br/>토큰 검증"]

    ios -- "REST · STOMP" --> caddy
    android -- "REST · STOMP" --> caddy
    web -- "admin.* /api/*" --> caddy
    caddy --> blue
    caddy -. "배포 때만" .-> green
    caddy --> static
    blue --> redis
    blue --> rds
    blue -- "presigned URL 발급 ·<br/>EXIF · 썸네일" --> s3
    ios -- "presigned PUT / GET" --> s3
    android -- "presigned PUT / GET" --> s3
    ios -- "지도 타일" --> kakaomap
    android -- "지도 타일" --> kakaomap
    blue --> tour
    blue --> kakao
    blue --> social
```

- **앱은 파일을 서버로 보내지 않는다.** 서버는 presigned URL만 주고, 앱이 S3에 직접 올린다(ADR-023).
- **관리자 웹은 같은 Caddy가 서빙한다.** `admin.` 도메인의 `/api/*`를 떼서 백엔드로 넘기니 CORS가 필요 없다.
- **Postgres는 RDS, Redis는 EC2 안.** Redis는 리프레시 토큰과 캐시만 담아서, 잃어도 재로그인이면 끝난다.

<br/>

## ✨ 기술적으로 신경 쓴 것

### 1. 끊김 없는 Blue/Green 배포

`main`에 머지하면 GitHub 러너가 이미지를 빌드해 GHCR에 올리고, **EC2 안의 self-hosted 러너**가 받아 교체한다.
SSH 포트를 열 필요가 없고, 비밀값은 EC2에만 있어서 이미지에 섞이지 않는다.

```mermaid
sequenceDiagram
    autonumber
    participant GH as GitHub Actions<br/>(ubuntu-latest)
    participant R as GHCR
    participant E as EC2 러너<br/>deploy.sh
    participant N as app-green<br/>(꺼져 있던 색)
    participant C as Caddy
    participant O as app-blue<br/>(운영 중)

    GH->>R: 이미지 빌드 · push
    E->>R: pull
    E->>N: 새 이미지로 기동
    loop 최대 15번 · 2초 간격
        E->>N: 컨테이너 안에서 /actuator/health
    end
    alt 헬스체크 통과
        E->>C: active-upstream.caddy를 green으로 · reload
        E->>O: 종료
    else 실패
        E->>N: 종료 (blue는 그대로 운영)
    end
```

- 호스트 포트를 열지 않고 **컨테이너 안에서** 헬스체크한다. 응답 없는 헬스체크 하나에 배포가 1시간 매달린 뒤로 `curl --max-time`을 꼭 건다.
- 운영 색은 git 밖의 `caddy/active-upstream.caddy`에만 적는다. 서버의 `git pull`이 로컬 변경과 부딪히지 않는다.
- 인스턴스 RAM이 1.9GiB라 배포 중 두 JVM이 겹치면 호스트째 OOM이 났다. 컨테이너마다 `mem_limit`과 힙 · Metaspace 상한을 둬서 **죽어도 그 컨테이너만** 죽고 롤백 경로로 빠지게 했다.

→ [`scripts/deploy.sh`](scripts/deploy.sh) · [`docker-compose.prod.yml`](docker-compose.prod.yml) · [`caddy/Caddyfile`](caddy/Caddyfile)

### 2. 아카이브 실시간 공동 편집

**저장은 HTTP 한 길로만 하고, WebSocket은 "바뀌었다"는 알림만 나른다.**
검증 · 권한 · 오류 처리를 한 벌만 만들면 되고, 메시지가 유실돼도 데이터는 이미 DB에 있다.

```mermaid
sequenceDiagram
    participant A as 지은 (앱)
    participant S as 서버
    participant B as 민수 (앱)

    A->>S: GET /archives/12/collaboration/session
    S-->>A: websocketUrl · topic
    A->>S: STOMP CONNECT (Bearer 토큰 · 권한 재확인)
    B->>S: SUBSCRIBE /topic/archives/12
    A->>S: PATCH /archives/12/items/34 (저장)
    S-->>A: 200
    S-)B: item.updated
    Note over B: 화면 갱신.<br/>재접속하면 전체를 다시 받는다
```

- 충돌은 **마지막 쓰기 우선**으로 푼다(ADR-028). 같은 사진을 두 사람이 동시에 옮기는 일은 드물고, 잠금은 그 드문 경우보다 비싸다.
- 프로토콜은 OpenAPI 밖이라 [`docs/realtime-editing.md`](docs/realtime-editing.md)에 따로 정의했다(ADR-051).

### 3. 사진은 S3로 바로, 여행 기간은 사진에서

```mermaid
sequenceDiagram
    participant A as 앱
    participant S as 서버
    participant S3 as S3

    A->>S: POST /media/upload-urls (이름 · 형식 · 크기)
    S-->>A: mediaId · presigned PUT URL
    A->>S3: PUT 원본
    A->>S: POST /media/complete
    S->>S3: 원본 읽기
    Note over S: EXIF에서 촬영 시각 · 좌표 · 크기<br/>썸네일 만들기
    S->>S3: 썸네일 올리기
    S-->>A: 완료된 미디어
```

- DB에는 URL이 아니라 **키**만 저장하고, 조회할 때마다 presigned GET을 만든다(ADR-056). 버킷은 비공개 그대로다.
- 아카이브의 여행 기간은 사용자가 입력하지 않는다. **사진의 촬영 시각에서 서버가 계산**한다(ADR-030).
- 형식 · 크기 제한은 업로드 URL을 줄 때 먼저 거른다 — 사진 10MB · 영상 200MB · 한 번에 20개(ADR-015).

### 4. 신고 누적 → 자동 제재

```mermaid
flowchart LR
    rep["회원이 신고"] --> pend["미처리"]
    pend -- "관리자 판정" --> v{"유효?"}
    v -- "반려" --> rej["끝"]
    v -- "유효" --> cnt["누적 +1<br/>(원자적 UPDATE)"]
    cnt -- "1회째" --> warn["⚠️ 자동 경고 + 알림"]
    cnt -- "3회째" --> block["⛔ 자동 차단<br/>리프레시 토큰 폐기"]
    cnt -- "그 밖" --> keep["그대로"]
```

- 누적은 원자적 `UPDATE`로 올리고, 제재도 같은 처리 안에서 이어 건다. 두 관리자가 동시에 판정하는 경합은 실 DB 동시성 테스트로 확인했다.
- 차단엔 기간이 없다. 관리자가 직접 풀 때까지 유지된다(ADR-033). 이미 차단된 회원이 뒤늦게 1회째가 돼도 경고로 **풀리지 않는다**.
- 차단 · 탈퇴는 토큰 발급 뒤에 일어나므로 회원 상태를 **매 요청 DB에서** 확인한다.

<br/>

## 🧭 도메인 지도

유저 스토리 **109개**를 API 오퍼레이션 **114개**로 구현했다. 명세에 있는 오퍼레이션은 전부 동작한다.

| 도메인 | 패키지 | 오퍼레이션 | 하는 일 |
|---|---|:---:|---|
| 인증 · 온보딩 · 마이페이지 | `auth` `user` | 10 | 소셜 토큰 검증 → 자체 JWT, 30일 탈퇴 유예 |
| 플래너 | `trip` `place` | 16 | 일정 · 장소 검색, 반경 5km 주변 추천, 동선 순서 제안 |
| 지도 · 정원 | `map` `garden` | 8 | 위치 인증으로 지역 색칠 · 식물 해금, 7일 쿨다운 |
| 미디어 | `media` | 2 | presigned 업로드, EXIF · 썸네일 |
| 타임캡슐 | `timecapsule` | 8 | 날짜 · 장소 조건 봉인, 친구에게 보내기 |
| 아카이브 | `archive` | 24 | 테마 앨범, 스티커 꾸미기, 실시간 공동 편집, 복제 |
| 커뮤니티 | `community` `report` | 26 | 지역 피드, 코스 · 아카이브 가져오기, 댓글 · 좋아요 · 신고 |
| 알림 | `notification` | 6 | 초대 · 캡슐 · 경고 알림, 종류별 켜고 끄기 |
| 관리자 | `admin` | 14 | 대시보드, 회원 제재, 신고 판정, 콘텐츠 강제 삭제 |

<details>
<summary><b>도메인별로 무엇을 할 수 있는지 자세히</b></summary>

### 소셜 로그인 하나로 시작한다 — 인증 · 온보딩

구글·카카오·네이버 앱 SDK가 건넨 토큰을 서버가 검증하고 자체 JWT를 발급한다.
비밀번호도, 별도 회원가입 화면도 없다.

- 처음 가입하면 닉네임과 다녀온 지역을 고르는 온보딩을 거친다. 건너뛰어도 나중에 채울 수 있다
- 탈퇴해도 **30일 안엔 되살릴 수 있다.** 그 사이엔 로그인 자체로 복구가 시작된다
- 액세스 토큰이 만료되면 리프레시 토큰으로 조용히 재발급받는다

### 여행을 계획한다 — 플래너

여행지(복수)와 기간을 정해 일정을 만들고, 장소를 검색해 일자별로 배치한다.
장소 정보는 콘텐츠랩에서 가져와 이름·좌표·이미지·운영 시간까지 채운다.

- **주변 추천** — 그 날 담긴 장소들 반경 5km에서 찾아준다. 이미 담은 곳은 뺀다
- **자동 배치** — 이동 거리가 짧아지는 순서를 계산해 **제안**한다. 적용은 사용자가 고른다
- **코스 시각화** — 일자별 동선과 이동 반경을 지도에 그린다

### 다녀온 곳을 남긴다 — 아카이브

책·폴라로이드·앨범·스크랩북 테마를 골라 사진과 영상을 쪽마다 배치한다.
사진마다 캡션을 달 수 있고, 여행 기간은 **사진의 촬영 시각에서 서버가 계산**한다.

- **꾸미기** — 스티커와 깃발을 사진과 같은 좌표계로 붙인다
- **공동 편집** — 동행자를 닉네임으로 초대해 함께 꾸민다. 변경이 실시간으로 반영된다
- **복제** — 함께 만든 앨범을 내 기록으로 가져간다

### 다녀온 지역이 정원이 된다 — 지도 · 정원

그 지역에서 위치 인증을 하면 지도에 색이 칠해지고 전용 식물이 해금된다.
다시 가면 자란다. 다만 같은 지역은 **7일에 한 번만** 성장에 반영된다.

### 미래에 열어 본다 — 타임캡슐

사진과 글을 봉인하고 **날짜 또는 장소**를 해제 조건으로 건다.
나에게 남길 수도, 친구에게 보낼 수도 있다. 조건이 충족되기 전에는 본인도 내용을 볼 수 없다.

### 나누고 가져간다 — 커뮤니티

완성한 코스와 아카이브를 게시물로 공유한다. 둘 다 올릴 수도, 하나만 올릴 수도 있다.

- 게시물은 **코스에 담긴 모든 지역의 피드**에 노출된다
- 남의 코스를 **내 일정으로 복사**해 날짜만 바꿔 떠날 수 있다
- 아카이브는 **틀만** 가져온다. 사진은 내 것으로 채운다
- 댓글·대댓글, 좋아요, 신고까지 커뮤니티 기본기를 갖췄다

### 놓치지 않고 알려준다 — 알림

공동 편집 초대, 타임캡슐 도착 · 열람, 운영자 경고가 앱 안 알림으로 온다.
종류별로 켜고 끌 수 있다 — 다만 경고 알림은 끌 수 없다.

### 운영자가 지킨다 — 관리자

일반 회원과 분리된 계정으로 로그인해 서비스를 운영한다.

- **대시보드** — 가입자 수·오늘 가입·미처리 신고·제재 중 회원을 한눈에 본다
- **회원 관리** — 검색·상세 조회, 경고·차단·차단 해제. 차단은 관리자가 직접 풀 때까지 유지된다
- **신고 처리** — 신고 내용을 실제 게시물·댓글과 함께 보고 유효/반려를 판정한다. 유효 신고가 누적되면 **1회째 자동 경고, 3회째 자동 차단**이 같은 처리 안에서 이어진다
- **강제 삭제** — 정책에 반하는 게시물·댓글·대댓글을 내린다. 작성자 본인 삭제와 달리 누가 왜 지웠는지 남는다

<img src="docs/screenshots/admin-dashboard.png" width="640" alt="관리자 대시보드" />

</details>

<br/>

## 🗂️ 데이터 모델

테이블 27개 중 관계가 중요한 것만 추렸다. 컬럼까지 전부는 [`docs/erd.md`](docs/erd.md).

```mermaid
erDiagram
    users ||--o{ trips : "계획한다"
    trips ||--o{ trip_places : "일자별 장소"
    places ||--o{ trip_places : "담긴다"
    regions ||--o{ places : "속한다"
    trips |o--o| archives : "1대1, 각자 독립"
    users ||--o{ archives : "만든다"
    archives ||--o{ archive_items : "사진 배치"
    archives ||--o{ archive_decorations : "스티커"
    archives ||--o{ archive_collaborators : "공동 편집자"
    media ||--o{ archive_items : "담긴다"
    users ||--o{ media : "올린다"
    users ||--o{ region_visits : "위치 인증"
    regions ||--o{ region_visits : "인증된다"
    users ||--o{ user_garden_objects : "해금 · 성장"
    garden_objects ||--o{ user_garden_objects : "도감"
    users ||--o{ time_capsules : "받는다 · 보낸다"
    time_capsules ||--o{ time_capsule_media : "담는다"
    users ||--o{ posts : "공유한다"
    trips |o--o{ posts : "코스"
    archives |o--o{ posts : "아카이브"
    posts ||--o{ post_regions : "지역 스냅샷"
    posts ||--o{ comments : "달린다"
    users ||--o{ reports : "신고한다"
    users ||--o{ sanctions : "제재받는다"
```

- **삭제는 대부분 상태 전환이다**(ADR-007). 복제 계보(`origin_trip_id` · `origin_archive_id`)와 신고 근거가 끊기지 않게.
- **중복은 DB 제약으로 막는다**(ADR-006). 좋아요 복합키처럼, 애플리케이션 검사만으로는 동시 요청을 못 막는다.
- **게시물의 지역은 등록 시점에 스냅샷으로 굳힌다**(ADR-003). 나중에 코스를 고쳐도 피드가 흔들리지 않는다.
- PostGIS 없이 위경도 컬럼과 직선 거리로 계산한다(ADR-027 · ADR-043). 반경 5km 추천엔 그걸로 충분하다.

<br/>

## 🔐 인증

`Authorization: Bearer <accessToken>`. 액세스 30분, 리프레시 7일.
소셜 로그인은 **앱 SDK 방식**이다. 앱이 받은 토큰을 서버가 제공자 API로 검증하고 자체 JWT를 발급한다(ADR-010).

관리자도 같은 스킴을 쓰고 토큰의 **역할 클레임**으로 구분한다(ADR-036). 다만 관리자는 리프레시
토큰을 발급하지 않고 액세스 토큰 만료 시 재로그인시킨다(ADR-063).

기본이 인증 필요이고, 명세에서 `security: []`인 넷만 열려 있다 —
소셜 로그인 · 탈퇴 복구 · 토큰 재발급 · 관리자 로그인.

거절 사유는 코드로 구분된다. 필터에서 막히든 컨트롤러에서 막히든 **봉투는 같다.**

| 상황 | 응답 |
|---|---|
| 토큰 없음 | `401 UNAUTHENTICATED` |
| 만료 | `401 TOKEN_EXPIRED` — 재발급하면 된다 |
| 위조·형식 오류 | `401 TOKEN_INVALID` — 재로그인해야 한다 |
| 차단된 회원 | `403 USER_BLOCKED` |
| 탈퇴한 회원 | `403 USER_WITHDRAWN` — `details.restorableUntil` |
| 일반 회원이 `/admin/**` | `403 ADMIN_ONLY` |

<br/>

## 🚀 실행 · 테스트

| | |
|---|---|
| 언어 · 프레임워크 | Java 21 · Spring Boot 4.1.1 · Gradle |
| DB | PostgreSQL 18 — 스키마는 Flyway가 관리한다 |
| 캐시 | Redis 7 — 리프레시 토큰, 콘텐츠랩 응답 캐시 |
| 파일 | S3 — presigned URL로 앱이 직접 올린다 |
| 실시간 | WebSocket (STOMP) — 아카이브 공동 편집 |
| 외부 데이터 | 한국관광 콘텐츠랩 API · 카카오 로컬 |

도커가 떠 있어야 한다.

```bash
docker compose up -d     # PostgreSQL · Redis
./gradlew bootRun        # http://localhost:8080
```

환경변수를 따로 넣지 않아도 된다. 처음 뜰 때 Flyway가 스키마를 만든다.

```bash
docker compose down      # 끄기
docker compose down -v   # 데이터까지 지우고 끄기
```

로컬 값을 바꾸려면 `src/main/resources/application.properties`에 넣는다.
이 파일은 `.gitignore`에 있어 커밋되지 않는다.

```properties
DB_URL=jdbc:postgresql://localhost:5432/evergarden
GOOGLE_CLIENT_ID=...
```

### 테스트

```bash
./gradlew test
```

Testcontainers가 PostgreSQL·Redis를 띄운다. 서비스 단위·컨트롤러 슬라이스·통합·동시성
테스트를 합쳐 **900개가 넘는다** — 자동 제재 임계값, 동시 요청 경합처럼 실제로 재현해야만
드러나는 문제도 실 DB로 확인한다.

<br/>

## 📚 문서

설계 근거는 `docs/`에 있다. **명세와 구현이 다르면 구현을 고친다.**

| 문서 | 내용 |
|---|---|
| [`docs/user-stories.tsv`](docs/user-stories.tsv) | 유저 스토리 109개 — 무엇을 만드는가 |
| [`docs/erd.md`](docs/erd.md) | 테이블 27개 — 데이터가 어떻게 생겼는가 |
| [`docs/error-codes.md`](docs/error-codes.md) | 오류 코드 57개 — 실패하면 뭐라고 답하는가 |
| [`docs/decisions.md`](docs/decisions.md) | ADR 80건 — **왜 그렇게 정했는가** |
| [`docs/realtime-editing.md`](docs/realtime-editing.md) | 공동 편집 WebSocket 규격 (OpenAPI 밖) |
| [`docs/place-data-sync.md`](docs/place-data-sync.md) | TourAPI·카카오 로컬 연동 규격 (OpenAPI 밖) |
| [`evergardenapi.yaml`](src/main/resources/static/evergardenapi.yaml) | **API 정본** — 오퍼레이션 114개 |

모든 오퍼레이션에 근거가 된 스토리 ID가 `x-user-stories`로 붙어 있다.
**근거 스토리가 없는 엔드포인트는 만들지 않는다.**

`ErrorCode` enum이 `docs/error-codes.md`와 어긋나면 테스트가 깨진다.

<br/>

## ⚙️ 배포에 필요한 환경변수

운영에서는 Swagger와 `/v3/api-docs`를 **끈다**(`application-prod.yml`). 시큐리티가 문서 경로를 열어두므로 켜두면 인증 없이 전체 API 구조가 노출된다.

개발 프로필은 기본값이 있지만 **운영 프로필은 없다.** 빠뜨리면 기동에 실패한다 —
설정을 놓쳤을 때 조용히 로컬 DB를 보는 것보다 즉시 죽는 편이 낫다.

```
DB_URL  DB_USERNAME  DB_PASSWORD
REDIS_HOST  REDIS_PORT  REDIS_PASSWORD
JWT_SECRET_KEY
GOOGLE_CLIENT_ID  KAKAO_APP_ID
S3_BUCKET  AWS_REGION
WEBSOCKET_URL
TOUR_API_SERVICE_KEY
KAKAO_LOCAL_API_KEY
```

`GOOGLE_CLIENT_ID`에는 iOS · 안드로이드 클라이언트 ID를 쉼표로 이어 적는다(ADR-077).
구글은 플랫폼마다 클라이언트 ID가 달라서, 하나만 적으면 다른 쪽 앱의 구글 로그인이 거절된다.

```properties
GOOGLE_CLIENT_ID=<iOS 클라이언트 ID>,<안드로이드 클라이언트 ID>
```

AWS 자격증명은 넣지 않는다 — EC2 인스턴스 역할로 S3에 접근한다.
