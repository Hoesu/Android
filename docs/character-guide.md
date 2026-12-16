# 캐릭터 작업 가이드 (윤지현)

캐릭터의 그림과 대사는 **코드를 고치지 않고 파일만 추가하거나 바꾸면** 앱 전체에 반영된다.
그림은 치와와 애니메이션 17종(`res/drawable-nodpi/chi_*.webp`)이 들어 있고, 대사는 아직 **임시**다.

## 1. 핵심 규칙: 상황 × 모드
캐릭터가 나올 때 앱은 **지금 상황**(예: 체크인 완료)과 **사용자의 모드**(천사/의심/잔소리/악마)를 알고 있다.
그리고 둘을 조합한 **이름**으로 그림과 대사를 찾는다. 위에서부터 있는 것을 쓴다.

| | 1순위: 상황 + 모드 | 2순위: 상황만 | 3순위: 기본 |
|---|---|---|---|
| **대사** (`res/values/character.xml`) | `char_{상황}_{모드}` | `char_{상황}` | — |
| **그림** (`res/drawable/`) | `character_{상황}_{모드}` | `character_{상황}` | 상황별 치와와 애니메이션 (아래 표) |

**상황별 치와와 애니메이션** (`character/Mascot.java`의 `motion()`): `character_*` 파일이 없을 때 쓰인다.

| 상황 | 애니메이션 |
|---|---|
| 가입 환영, 체크인, 복귀 | `chi_joy` (기쁨) |
| 퇴실 | `chi_gratitude` (감사) |
| 연장, 랭킹 4위 이하 | `chi_applause` (박수) |
| 랭킹 1 / 2 / 3위 | `chi_rank_gold` / `chi_rank_silver` / `chi_rank_bronze` |
| 이용 정지 (홈, 좌석 현황, NFC, 아침 알림) | `chi_suspended` |
| 외출 중 (시간이 지날수록) | `chi_waiting` → 1시간 30분 `chi_sad` → 1시간 50분 `chi_howl` |
| 무단 자리 비움 (시간이 지날수록) | `chi_suspicious` → 30분 `chi_sulking` → 1시간 `chi_shocked` → 1시간 30분 `chi_angry` → 1시간 50분 `chi_rage` |
| 사용 시간 초과 | `chi_shocked` → 10분 `chi_angry` → 20분 `chi_rage` |
| 남의 좌석, 이미 다른 좌석 사용 중, 오류 | `chi_shocked` (놀람) |
| 사용 중 (천사 모드) | `chi_peace` |
| 그 밖의 상황 | 모드 기본 그림: 천사 `chi_base` / 의심 `chi_suspicious` / 잔소리 `chi_sulking` / 악마 `chi_angry` (`CharacterMood.java`) |

- 시간에 따라 바뀌는 시점은 알림이 가는 시점과 같다 (`AppConfig`의 `OUT_ALERT_TIMES`, `AWAY_ALERT_TIMES`, `TIME_ALERT_TIMES`). 시연 모드에서는 함께 줄어든다.
- 미리보기 화면에서는 시간이 0인 기준(첫 단계)의 그림이 나온다.

**체크인 연출** (`character/CheckInCelebration.java`, v0.7)
- 체크인에 성공하면 한 번만: 강아지가 통 튀어 들어와 → 화면 쪽으로 다가오고(얼굴 기준으로 2.5배) → "쪽!" + 하트 → 홈으로 쉭 넘어간다. 화면을 누르면 건너뛴다.
- 그림은 `Scene.CHECKIN` 규칙을 따른다: `drawable/character_checkin.webp`(뽀뽀하는 그림 등)를 넣으면 그 그림, 없으면 `chi_joy`.
- 얼굴 위치 기준(`FACE_Y`, 그림 위에서 32%)이 새 그림과 다르면 이 값만 바꾸면 된다.

- 모드 이름: `angel`(천사, 최근 5회 중 위반 0~1회) / `suspicious`(의심, 2회) / `nagging`(잔소리, 3회) / `devil`(악마, 4~5회 또는 정지 중)
- 모드 이름("천사 모드" 등)은 사용자 화면에 **글자로 표시하지 않는다.** 그림과 말투로만 드러난다.

**예시**
- 무단 자리 비움 때 **자는 치와와**를 보여주고 싶다
  → `character_idle_away.png`를 `drawable/`에 넣는다. (모든 모드에서 이 그림)
- 그중 **악마 모드일 때만** 다른 그림을 쓰고 싶다
  → `character_idle_away_devil.png`를 추가한다.
- 체크인 대사를 **악마 모드일 때만** 다르게 하고 싶다
  → `character.xml`에 `<string-array name="char_checkin_devil">`을 추가한다. 다른 모드는 계속 `char_checkin`을 쓴다.
- 랭킹 1~3위 칭찬 때 **웃는 치와와**
  → `character_rank_top.png`

## 2. 상황 목록
| 상황 이름 | 언제 | 대사 빈칸 |
|---|---|---|
| `home_no_seat` / `home_using` / `home_out` / `home_away` / `home_overtime` / `home_suspended` | 홈 화면 인사말 (큰 글씨) · 좌석 없음 / 사용 중 / 외출 / 무단 자리 비움 / 시간 초과 / 정지 중 | `%1$s` 닉네임 |
| `idle_no_seat` | (현재 화면에서 안 씀, 미리보기만) 좌석 없음 | |
| `idle_using` | 좌석 현황 · 사용 중 | |
| `idle_out` | 좌석 현황 · 외출 중 | `%1$s` 반납까지 남은 시간 |
| `idle_away` | 좌석 현황 · 무단 자리 비움 | `%1$s` 반납까지 남은 시간 |
| `idle_overtime` | 좌석 현황 · 사용 시간 초과 | `%1$s` 반납까지 남은 시간 |
| `idle_suspended` | 좌석 현황 · 이용 정지 중 | `%1$s` 남은 정지 기간 |
| `choose_hours` | NFC · 빈 좌석 → 사용 시간 선택 | |
| `checkin` | NFC · 체크인 완료 | `%1$s` 좌석, `%2$s` 종료 시각 |
| `extend` | NFC · 연장 완료 | `%1$s` 새 종료 시각 |
| `go_out` / `come_back` / `check_out` | NFC · 외출 / 복귀 / 퇴실 | `%1$s` 좌석 |
| `choose_action` | NFC · 내 좌석 → 외출/연장/퇴실 선택 | |
| `choose_action_overtime` | NFC · 시간 초과 중 → 연장/퇴실 선택 | |
| `suspended` | NFC · 정지 중 체크인 거부 | `%1$s` 남은 정지 기간 |
| `already_have_seat` | NFC · 이미 다른 좌석 사용 중 | `%1$s` 사용 중인 좌석 |
| `seat_taken` | NFC · 남이 쓰는 좌석 | |
| `error` | NFC · 오류 / 로그인 필요 | |
| `welcome` | 가입 · 닉네임 설정 | |
| `rank_top` / `rank_normal` | 랭킹 · 3위 안 / 4위 이하 | `%1$s` 순위, `%2$s` 착석 시간 |
| `rank_none` | 랭킹 · 이번 달 기록 없음 | |
| `morning` | 알림 · 정지 중 아침 8시 (알림이라 그림 없음) | `%1$s` 남은 정지 기간 |

- 상황 목록 자체(새 상황 추가)는 코드(`character/Scene.java`)에 있다. 새 상황이 필요하면 정회수에게 요청할 것.

## 3. 대사 쓰는 법 — `app/src/main/res/values/character.xml`
- `string-array`에 `<item>`을 여러 개 넣으면 그중 하나가 **무작위로** 나온다.
- `%1$s`, `%2$s`는 앱이 값을 채워 넣는 빈칸이다. 위 표의 빈칸만 쓸 수 있다. 안 써도 되고 순서를 바꿔도 된다.
  - 그 상황에 없는 빈칸을 쓰면(예: 값이 하나뿐인데 `%2$s`) 앱은 꺼지지 않고 `%2$s`가 글자 그대로 보인다. 미리보기 화면에서 확인할 것.
- 작은따옴표는 `\'`, 줄바꿈은 `\n`으로 쓴다.
- `docs/character-dialogue.md` 작업표의 "앱 키"가 곧 배열 이름이다.

**알림 문구 (고정, 무작위 아님)** — 같은 파일의 `<string>` 항목
| 항목 | 알림 |
|---|---|
| `alert_out_*` | 외출 중 (회유형): 태그 직후, 1시간 30분, 1시간 50분 |
| `alert_away_*` | 무단 자리 비움 (경고형): 감지 즉시, 30분, 1시간, 1시간 30분, 1시간 50분 최종 |
| `alert_time_soon`, `alert_overtime_*` | 사용 시간: 종료 10분 전, 종료, 10분 초과, 20분 초과 최종 |
| `alert_title_*`, `char_morning_title` | 알림 제목 |
| `alert_returned_format`, `alert_suspended_format` | 자동 반납, 이용 정지 |

## 4. 그림 넣는 법 — `app/src/main/res/drawable/`
- PNG나 WebP 파일을 위 이름 규칙대로 넣는다. 이름은 **영문 소문자, 숫자, `_`만** 쓸 수 있다.
- 같은 이름의 임시 그림(`.xml`)이 있으면 지운다. (같은 이름이 두 개면 빌드 오류)
- 움직이는 그림은 `drawable-nodpi/`에 `chi_` 이름으로 넣는다. `chi_`로 시작하는 그림만 반복 재생된다 (`character/MotionView.java`).
  - 움직이는 그림은 백그라운드에서 연 뒤 표시하고, 화면에 보일 때만 재생한다.
  - 지금 17개 합계 약 17MB(432×432, 48프레임). 새로 넣을 때도 비슷한 크기로 맞출 것.
- `character_angel` 등 `drawable/`의 `.xml` 임시 그림 4개는 지금 쓰이지 않는다 (모드 기본 그림이 `chi_*`로 바뀜).
- 투명 배경 정사각형을 추천한다. 크기는 화면마다 다르다.
  - 작게(72dp, `view_character.xml`): 닉네임 설정 (좌석 현황·내 프로필·랭킹 위쪽 캐릭터는 v0.7에서 뺌)
  - 랭킹 인트로(`activity_ranking.xml`의 `ivIntro`, 320dp): 들어갈 때 한 번, `rank_top` / `rank_normal` / `rank_none` 대사와 금·은·동 / 박수 / 기본 애니메이션
  - 크게: 홈(큰 초록 카드 안, 남는 높이만큼), NFC 태그 결과(`view_character_large.xml`, 말풍선 아래 남는 높이만큼. 시간 휠을 펼치면 줄어듦)
  - 큰 화면에서도 깨지지 않도록 512px 이상으로 만들 것

## 5. 확인 방법: 캐릭터 미리보기 화면
앱의 좌석 현황 화면 → 오른쪽 위 메뉴 → **캐릭터 미리보기**
- 위쪽에서 모드를 고르면 **모든 상황의 그림과 대사**가 한 화면에 나온다. 실제로 그 상황을 만들 필요가 없다.
- 줄마다 실제로 쓰인 이름이 표시된다. 예) `대사: char_checkin_devil · 그림: character_devil`
  → 새로 넣은 파일이 제대로 잡혔는지 바로 알 수 있다.
- **대사 다시 뽑기**를 누르면 무작위 대사를 다시 고른다.
- 알림 문구는 미리보기에 없다. `AppConfig.java`의 `DEMO_MODE = true`로 하면 1분 안에 모든 단계를 볼 수 있다. 확인한 뒤에는 꼭 `false`로 되돌릴 것.

## 6. 그 밖의 캐릭터 자리
- `view_character.xml`(작게), `view_character_large.xml`(크게): 캐릭터 영역 배치(그림 + 말풍선). 크기나 모양은 바꿔도 되지만, `ivCharacter`, `tvLine`, `ivTail`(큰 말풍선 꼬리) id는 유지할 것.
- 말풍선 색: `values/colors.xml`의 `bubble`(평소), `bubble_bad`(악마 모드)
- `activity_home.xml`: 홈 화면 (인사말, 버튼, 큰 캐릭터). 버튼 모양은 `values/themes.xml`의 `HomeNavButton`
- `bg_speech_bubble.xml`: 말풍선 배경
- `ic_notification.xml`: 상단 알림 아이콘 (흰색 단색 아이콘이어야 함)
- `activity_login.xml`: 로그인 화면 로고/캐릭터 자리 (`TODO(지현)` 주석)
- 앱 아이콘: `res/mipmap-*` (현재 안드로이드 기본 아이콘). Android Studio의 **File → New → Image Asset**으로 교체
- 모드 판정 기준: `character/CharacterMood.java`의 `of()` 메서드
