# Pre-log

Pre-log는 [모임](meeting.md)의 장소와 메모를 계획으로 기록하고, 지도·목록에서 조회하는 기능입니다. [PreLogController](../src/main/kotlin/org/com/belog/prelog/controller/PreLogController.kt)에서 `/api/v1/meetings/{meetingId}/pre-log`와 `/api/v1/plans/{planId}` 관련 요청을 처리합니다.

## 핵심 동작

- 계획은 장소(`LOCATION`)와 메모(`MEMO`)로 나뉩니다. [PlanService](../src/main/kotlin/org/com/belog/prelog/service/PlanService.kt)는 계획 생성 시 모임 참여자 여부와 종료 여부를 확인합니다. 두 유형의 상세 조회는 활성 그룹 멤버에게 제공되며, 작성자에게만 `canEdit`가 `true`입니다.
- 작성자는 만남 종료 후에도 카테고리와 제목을 수정할 수 있습니다. 장소 계획은 링크(`url`), 메모 계획은 본문(`content`)을 함께 수정할 수 있습니다. 서버는 저장된 계획 유형을 기준으로 수정 필드를 검증합니다. 유형별 요청·응답 예시는 [PreLogSwagger](../src/main/kotlin/org/com/belog/prelog/controller/swagger/PreLogSwagger.kt)를 참고합니다.
- 목록과 고정, 좋아요는 활성 그룹 멤버의 권한을 확인합니다. 삭제는 계획 작성자 또는 모임의 최초 생성자에게 허용되며, 계획을 삭제할 때 관련 좋아요도 삭제합니다. [PlanLikeService](../src/main/kotlin/org/com/belog/prelog/service/PlanLikeService.kt)는 멤버별 좋아요를 중복 저장하지 않습니다.
- [PlanLocationService](../src/main/kotlin/org/com/belog/prelog/service/PlanLocationService.kt)는 생성·수정 권한과 수정 입력을 확인한 뒤 외부 지도에서 위치를 추출합니다. 수정할 때 정규화한 링크가 같으면 위치를 유지합니다. 링크가 바뀌면 새 링크를 기준으로 위치를 갱신하며, 일반 URL이거나 위치 추출에 실패하면 이전 좌표를 제거합니다. 카카오 페이지의 본문을 제한 시간 안에 받지 못하면 수신을 취소하고 위치 추출 실패로 처리합니다. 좌표가 없는 계획은 일반 목록에서 조회할 수 있습니다.
- 목록에서 카테고리와 고정 여부를 필터링할 수 있습니다. 고정 계획을 우선 표시하며, 페이지의 다음 위치는 고정 여부와 계획 ID로 구분합니다. 정렬을 바꿀 때는 [PlanRepository](../src/main/kotlin/org/com/belog/prelog/repository/PlanRepository.kt)의 커서 조건도 확인합니다.

## 검증 경로

- [PlanControllerTest](../src/test/kotlin/org/com/belog/prelog/controller/PlanControllerTest.kt)와 [PlanServiceTest](../src/test/kotlin/org/com/belog/prelog/service/PlanServiceTest.kt)에서 유형별 요청, 수정·삭제 권한, 고정 및 조회 처리를 확인합니다.
- [PlanLocationServiceTest](../src/test/kotlin/org/com/belog/prelog/service/PlanLocationServiceTest.kt)에서 일반 URL과 지도 위치 추출 실패를 확인합니다.
- [PlanLikeServiceIntegrationTest](../src/test/kotlin/org/com/belog/prelog/service/PlanLikeServiceIntegrationTest.kt)에서 좋아요의 저장과 중복 방지 동작을 확인합니다.
