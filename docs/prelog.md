# Pre-log

Pre-log는 [모임](meeting.md)의 장소와 메모를 계획으로 기록하고, 지도·목록에서 조회하는 기능입니다. [PreLogController](../src/main/kotlin/org/com/belog/prelog/controller/PreLogController.kt)에서 `/api/v1/meetings/{meetingId}/pre-log`와 `/api/v1/plans/{planId}` 관련 요청을 처리합니다.

## 핵심 동작

- 계획은 장소(`LOCATION`)와 메모(`MEMO`)로 나뉩니다. [PlanService](../src/main/kotlin/org/com/belog/prelog/service/PlanService.kt)는 계획 생성 시 모임 참여자 여부와 종료 여부를 확인합니다. 두 유형의 상세 조회는 활성 그룹 멤버에게 제공되며, 작성자에게만 `canEdit`가 `true`입니다.
- 작성자는 만남 종료 후에도 카테고리와 제목을 수정할 수 있습니다. 장소 계획은 링크(`url`), 메모 계획은 본문(`content`)을 함께 수정할 수 있습니다. 서버는 저장된 계획 유형을 기준으로 수정 필드를 검증합니다. 유형별 요청·응답 예시는 [PreLogSwagger](../src/main/kotlin/org/com/belog/prelog/controller/swagger/PreLogSwagger.kt)를 참고합니다.
- 목록과 고정, 좋아요는 활성 그룹 멤버의 권한을 확인합니다. 삭제는 계획 작성자 또는 모임의 최초 생성자에게 허용되며, 계획을 삭제할 때 관련 좋아요도 삭제합니다. [PlanLikeService](../src/main/kotlin/org/com/belog/prelog/service/PlanLikeService.kt)는 멤버별 좋아요를 중복 저장하지 않습니다.
- [PlanUpdateService](../src/main/kotlin/org/com/belog/prelog/service/PlanUpdateService.kt)는 수정 권한과 입력을 검증하고 장소 링크와 위치 상태를 갱신합니다. 링크가 바뀌면 위치를 다시 추출하며, 새 링크가 일반 URL이거나 추출에 실패하면 이전 좌표를 제거합니다. 위치 상태가 `FAILED`인 계획은 같은 링크로 저장해도 재시도합니다. 저장 시점에 같은 링크의 위치가 `FAILED`이면 성공한 추출 결과로 좌표를 갱신하고, 이미 `RESOLVED`이면 저장된 좌표를 유지합니다.
- [PlanLocationService](../src/main/kotlin/org/com/belog/prelog/service/PlanLocationService.kt)는 지도 URL을 판별하고 제공자별 위치 조회를 호출합니다. 카카오 페이지의 본문을 제한 시간 안에 받지 못하면 수신을 취소하고 위치 추출 실패로 처리합니다. 좌표가 없는 계획은 일반 목록에서 조회할 수 있습니다.
- [GooglePlacesClient](../src/main/kotlin/org/com/belog/prelog/infrastructure/google/GooglePlacesClient.kt)는 장소 ID 조회(Place Details)와 장소명 검색(Text Search)에서 모두 `languageCode=ko`, `regionCode=KR`을 전달해 한국어 주소를 우선 요청합니다. 한국어 데이터가 없는 경우 Google Places API의 대체 응답을 그대로 사용합니다. 기존에 저장된 주소는 자동으로 갱신하지 않습니다.
- 지도 연동 실패는 Loki에서 `{service_name="belog", env="prod"} |= "Map provider lookup failed" | json`으로 조회합니다. 카카오의 `PLACE_METADATA_MISSING`이나 `COORDINATES_MISSING`이 반복되면 장소 페이지 구조가 바뀌었는지 확인합니다.
- 목록에서 카테고리와 고정 여부를 필터링할 수 있습니다. 고정 계획을 우선 표시하며, 페이지의 다음 위치는 고정 여부와 계획 ID로 구분합니다. 정렬을 바꿀 때는 [PlanRepository](../src/main/kotlin/org/com/belog/prelog/repository/PlanRepository.kt)의 커서 조건도 확인합니다.

## 검증 경로

- [PlanControllerTest](../src/test/kotlin/org/com/belog/prelog/controller/PlanControllerTest.kt)와 [PlanServiceTest](../src/test/kotlin/org/com/belog/prelog/service/PlanServiceTest.kt)에서 유형별 요청, 수정·삭제 권한, 고정 및 조회 처리를 확인합니다.
- [PlanLocationServiceTest](../src/test/kotlin/org/com/belog/prelog/service/PlanLocationServiceTest.kt)에서 일반 URL과 지도 위치 추출 실패를 확인합니다.
- [GoogleMapLocationResolverTest](../src/test/kotlin/org/com/belog/prelog/infrastructure/google/GoogleMapLocationResolverTest.kt)에서 두 Google Places API 요청의 언어·지역 파라미터, 한국어 주소 추출 및 URL 좌표 대체 동작을 확인합니다.
- [PlanUpdateIntegrationTest](../src/test/kotlin/org/com/belog/prelog/controller/PlanUpdateIntegrationTest.kt)에서 수정 후 상세·일반 목록·지도 반영과 위치 추출 실패 시 이전 좌표 제거를 확인합니다.
- [KakaoMapLocationResolverTest](../src/test/kotlin/org/com/belog/prelog/infrastructure/kakao/KakaoMapLocationResolverTest.kt)에서 본문 수신 시간 초과 시 연결 취소와 HTML 크기 제한을 확인합니다.
- [PlanLikeServiceIntegrationTest](../src/test/kotlin/org/com/belog/prelog/service/PlanLikeServiceIntegrationTest.kt)에서 좋아요의 저장과 중복 방지 동작을 확인합니다.
