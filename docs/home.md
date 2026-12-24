# 홈

홈은 로그인한 사용자의 [만남](meeting.md), 미확인 알림 여부, Post-log 티켓을 화면에 맞게 조회합니다. [HomeController](../src/main/kotlin/org/com/belog/home/controller/HomeController.kt)와 [HomeService](../src/main/kotlin/org/com/belog/home/service/HomeService.kt)가 진입점입니다.

## 조회 기준

| API | 범위와 정렬 |
| --- | --- |
| `GET /api/v1/home/calendar` | 조회 월과 겹치는 사용자의 확정 만남을 시작일과 만남 ID 오름차순으로 반환합니다. 오늘 날짜와 미확인 알림 여부도 제공합니다. |
| `GET /api/v1/home/meetings/active` | 참여한 만남 중 날짜 조율 중인 만남과 종료하지 않은 확정 만남을 반환합니다. 확정 만남은 시작일 전이면 `UPCOMING`, 시작일부터는 `IN_PROGRESS`입니다. |
| `GET /api/v1/home/meetings/completed` | 로그인한 사용자가 소유한 Post-log 티켓을 만남 종료일과 티켓 ID 내림차순으로 반환합니다. 원본 만남의 종료·삭제 여부와 관계없이 티켓을 조회합니다. 만남 날짜가 확정되지 않아 종료일이 없는 티켓은 제외합니다. |

## 변경 시 확인할 부분

- 진행 목록은 조율 중 만남과 확정 만남의 정렬 기준이 다릅니다. [HomeActiveMeetingRepository](../src/main/kotlin/org/com/belog/home/repository/HomeActiveMeetingRepository.kt)에서 목록 정렬과 각 단계의 커서 조건을 함께 확인합니다.
- 티켓은 `종료일 + 티켓 ID`를 커서로 사용합니다. [HomeTicketRepository](../src/main/kotlin/org/com/belog/home/repository/HomeTicketRepository.kt)에서 날짜가 같은 페이지 경계의 정렬과 필터를 함께 확인합니다.
- [HomeCalendarRepository](../src/main/kotlin/org/com/belog/home/repository/HomeCalendarRepository.kt)에서 조회 월 경계와 만남 날짜가 겹치는 조건을 확인합니다.

## 검증 경로

[HomeServiceIntegrationTest](../src/test/kotlin/org/com/belog/home/service/HomeServiceIntegrationTest.kt)에서 월 경계, 진행 상태 계산, 조율 중 목록에서 확정 목록으로 넘어가는 커서, 티켓의 조회 범위와 페이지 경계를 검증합니다.
