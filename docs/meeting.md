# 만남

만남 기능은 [그룹](group.md) 안에서 일정을 확정하고 참여자를 관리하는 흐름을 담당합니다. 코드와 API에서는 `Meeting`을 사용합니다.

## API 진입점

[MeetingController](../src/main/kotlin/org/com/belog/meeting/controller/MeetingController.kt)는 그룹에서의 만남 생성과 개별 만남 조회·수정·삭제·종료, 참여자 관리를 처리합니다. [MeetingScheduleController](../src/main/kotlin/org/com/belog/meeting/controller/MeetingScheduleController.kt)는 `/api/v1/meetings/{meetingId}` 아래에서 날짜 후보 조회·수정, 응답, 리마인드, 확정을 처리합니다.

`PUT /api/v1/meetings/{meetingId}/date-poll/candidates`에 수정 후 전체 후보 2~10개를 `dateRanges` 배열로 보냅니다. 각 항목은 `startDate`와 `endDate`를 `YYYY-MM-DD` 형식으로 받습니다. 성공하면 `200 OK`와 `MEETING-S015`를 반환합니다. 수정된 후보 목록과 새 ID는 `GET /api/v1/meetings/{meetingId}/date-poll`에서 조회할 수 있습니다.

## 핵심 동작

- [MeetingService](../src/main/kotlin/org/com/belog/meeting/service/MeetingService.kt)는 일정이 정해진 만남을 `CONFIRMED`, 후보 일정을 제시하는 만남을 `SCHEDULING`으로 생성합니다. 처음 만든 사용자는 참여자에 포함되며, 현재 방장과 최초 생성자는 별도로 관리합니다.
- [MeetingDatePollService](../src/main/kotlin/org/com/belog/meeting/service/MeetingDatePollService.kt)에서 생성자를 포함한 모든 참여자는 조율 중 `PUT /api/v1/meetings/{meetingId}/date-poll/responses/me`로 참석 가능한 후보 ID 전체를 제출할 수 있습니다. 다시 제출하면 본인의 선택 전체가 교체되고 응답 인원은 그대로입니다. 응답에는 마지막 제출 시각(`responded_at`)을 기록합니다. 중복 후보와 다른 만남의 후보를 거절하며, 확정 후에는 제출할 수 없습니다. 투표 응답 알림은 최초 제출 시에만 발송합니다. 만남 방장이 이미 확정한 같은 일정을 반복 요청하면 상태 변경과 알림을 생략합니다.
- 투표 결과는 실제 응답을 기준으로 집계합니다. 미응답자는 응답 인원에서 빠지며, 빈 배열로 제출한 참여자는 응답 인원에 포함되고 모든 후보에 참석 불가로 표시합니다.
- 만남 방장은 일정 조율 중에 아직 투표하지 않은 참여자에게 리마인드를 보낼 수 있습니다. 연속 발송을 막는 대기 시간은 [Meeting](../src/main/kotlin/org/com/belog/meeting/domain/Meeting.kt)에서 관리합니다.
- 최초 생성자는 일정 조율 중에 후보를 수정할 수 있습니다. 시작일과 종료일이 모두 같은 후보는 ID와 기존 투표를 유지합니다. 목록에서 빠진 후보는 관련 선택과 함께 삭제하고, 새 날짜 범위는 새 ID로 추가합니다. 삭제된 후보만 선택했던 참여자도 응답 완료 상태를 유지합니다. 후보 수정·투표 제출·날짜 확정은 같은 만남에 쓰기 잠금을 사용해 삭제된 후보에 투표하거나 이를 확정하는 경쟁 조건을 처리합니다.
- 참여자 목록은 활성 그룹 멤버가 조회할 수 있습니다. 참여자 변경은 종료 전 만남 방장에게 허용됩니다. 수정 요청의 `participantMemberIds`에는 현재 방장을 제외한 전체 참여자의 그룹 멤버 ID를 보냅니다. 사용자 ID가 아니라 `GET /api/v1/meetings/{meetingId}/member-options` 응답의 `groupMemberId`를 사용합니다. 현재 방장은 자동으로 참여자로 유지되며, 목록에 방장 ID를 넣으면 `400 MEETING-E029`를 반환합니다. 방장 권한을 위임받은 경우에도 같습니다. 최초 생성자와 Bill-log에 기록이 있는 참여자도 제외할 수 없습니다. 참여자 권한 자체가 필요한 기능은 [MeetingAccessChecker](../src/main/kotlin/org/com/belog/meeting/service/MeetingAccessChecker.kt)를 확인합니다. 참여자 관리 구현은 [MeetingMemberService](../src/main/kotlin/org/com/belog/meeting/service/MeetingMemberService.kt)에 있습니다.
- 만남 수정·삭제는 만남 방장에게 허용됩니다. 삭제 전 미정산을 확인합니다. [MeetingEndService](../src/main/kotlin/org/com/belog/meeting/service/MeetingEndService.kt)에서 만남 종료는 이미 시작된 만남의 방장에게 허용되며, 계획·결제·사진 기록이 모두 있어야 합니다. 종료 여부는 `endedAt`으로 관리합니다.

## 검증 경로

- [MeetingServiceTest](../src/test/kotlin/org/com/belog/meeting/service/MeetingServiceTest.kt)와 [MeetingMemberServiceTest](../src/test/kotlin/org/com/belog/meeting/service/MeetingMemberServiceTest.kt)에서 일정과 참여자 변경의 권한과 제한을 확인합니다.
- [MeetingDatePollServiceTest](../src/test/kotlin/org/com/belog/meeting/service/MeetingDatePollServiceTest.kt)에서 후보 수정 권한과 중복 검증, 생성자 제출, 재제출과 확정 전후 집계를 확인합니다.
- [MeetingDatePollServiceConcurrencyTest](../src/test/kotlin/org/com/belog/meeting/service/MeetingDatePollServiceConcurrencyTest.kt)와 [MeetingDateConfirmationConcurrencyTest](../src/test/kotlin/org/com/belog/meeting/service/MeetingDateConfirmationConcurrencyTest.kt)에서 후보 삭제와 투표·확정의 동시 요청, 같은 참여자의 동시 재제출, 서로 다른 후보의 동시 확정을 검증합니다.
- [MeetingEndServiceTest](../src/test/kotlin/org/com/belog/meeting/service/MeetingEndServiceTest.kt)에서 권한, 시작 시점, 기록 유무에 따른 종료 조건을 확인합니다.
