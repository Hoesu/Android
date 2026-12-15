# 도서관 사석화 방지 앱 — 작업 규칙

2인 팀(정회수, 윤지현)의 안드로이드 수업 프로젝트. 기획서는 `docs/plan.md`이며, 기능·규칙에 대한 결정은 항상 기획서를 따른다. 기획서와 다르게 구현해야 할 이유가 생기면 구현 전에 먼저 물어본다.

## 기술 규칙
- 언어는 **Java + XML**만 사용한다. Kotlin, Jetpack Compose는 쓰지 않는다.
- 뷰 접근은 **ViewBinding**을 사용한다. (`findViewById` 대신)
- 패키지: `com.libraryseat.app` / minSdk 31 / targetSdk 37
- 라이브러리 버전은 `gradle/libs.versions.toml`에서 관리한다.
- Firebase: Authentication(이메일/비밀번호), Realtime Database
  - DB 주소: `https://library-seat-a1342-default-rtdb.asia-southeast1.firebasedatabase.app/` — 코드에 흩어 쓰지 말고 상수 한 곳에서 관리한다.
  - 학번 로그인은 `학번@library.app` 이메일로 변환해 처리한다.
  - 시각은 `ServerValue.TIMESTAMP`(서버 시각)로 기록한다.

## 코드 스타일
- 수업에서 배운 범위의 방식을 우선한다: Activity, 명시적/암시적 Intent, intent-filter, RecyclerView + Adapter, AlertDialog, Toast, Menu, ViewPager2 + Fragment.
- 수업 범위 밖의 기술(Foreground Service, BLE 스캔, 런타임 권한, Firebase 등)을 처음 도입할 때는 무엇을 왜 쓰는지 주석으로 짧게 설명한다. 팀원이 발표에서 코드를 설명할 수 있어야 한다.
- 시간 기준(자리 비움 판정 5분, 자동 반납 2시간, 알림 시점 등)은 상수로 모으고, **시연 모드**에서 축소된 값으로 바꿀 수 있게 한다.

## 캐릭터 영역 (윤지현 담당)
- 캐릭터 이름·대사·이미지는 직접 채우지 않는다. 대사는 `strings.xml`의 자리 표시용 문자열, 이미지는 임시 리소스로 두고 `TODO(지현)` 주석을 남긴다.

## 작업 방식
- 기능은 `docs/plan.md`의 구현 단계 순서대로 작게 나눠 진행하고, 단계마다 빌드(`./gradlew assembleDebug`)로 확인한다.
- NFC·비콘은 실제 기기에서만 테스트할 수 있다. 기기 테스트가 필요한 부분은 무엇을 확인하면 되는지 알려준다.
- `google-services.json`은 Git에 올리지 않는다.
