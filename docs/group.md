# 그룹

그룹은 사용자가 초대 코드로 합류하고 [만남](meeting.md)을 함께 만드는 단위입니다. 그룹의 방장 권한과 개별 만남의 방장 권한은 각각 관리합니다.

## API 진입점

[GroupController](../src/main/kotlin/org/com/belog/group/controller/GroupController.kt)는 `/api/v1/groups`에서 그룹 생성·조회·삭제, 고정, 커버 이미지 관리를 처리합니다. 초대 코드 가입은 [GroupMembershipController](../src/main/kotlin/org/com/belog/group/controller/GroupMembershipController.kt)의 `POST /api/v1/group-memberships`에서 처리합니다.

## 핵심 동작

- [GroupService](../src/main/kotlin/org/com/belog/group/service/GroupService.kt)는 그룹 생성 시 초대 코드와 링크를 반환합니다. 초대 코드의 유일성 제약 충돌이 발생하면 다른 코드로 생성을 다시 시도합니다.
- [GroupMembershipService](../src/main/kotlin/org/com/belog/group/service/GroupMembershipService.kt)는 초대 코드로 그룹을 찾고 잠급니다. 가입하려면 온보딩이 완료되어야 하며, 활성 멤버 중복과 [Group](../src/main/kotlin/org/com/belog/group/domain/Group.kt)의 최대 인원 15명 제한을 검사합니다.
- 그룹 상세와 고정은 활성 멤버가 사용할 수 있습니다. 커버 이미지 변경과 그룹 삭제는 그룹 방장에게 허용됩니다. 고정 상태는 사용자별 그룹 멤버십에 저장합니다.
- 그룹 상세는 만남 참여 여부와 관계없이 모든 활성 멤버의 목록(`members`)과 총인원(`memberCount`)을 반환합니다. 멤버 목록 API와 같은 [GroupMemberReader](../src/main/kotlin/org/com/belog/group/service/GroupMemberReader.kt)를 사용합니다. [GroupMemberRepository](../src/main/kotlin/org/com/belog/group/repository/GroupMemberRepository.kt)의 쿼리가 방장 우선, 그룹 멤버 ID 오름차순으로 정렬하고, `GroupMemberReader`가 요청자를 맨 앞으로 옮깁니다.
- 일정 조율 중인 만남의 `hasResponded`는 생성자를 포함한 요청자의 투표 제출 여부입니다. 빈 목록 제출도 응답으로 처리합니다.
- 그룹 삭제는 미정산 요청을 확인한 뒤 그룹과 하위 만남을 소프트 삭제합니다. [회원 탈퇴](user.md) 시 그룹 방장은 가장 먼저 가입한 활성 멤버에게 권한을 넘기고, 후임이 없으면 정산을 검사한 뒤 그룹을 삭제합니다.

## 검증 경로

- [GroupDetailServiceTest](../src/test/kotlin/org/com/belog/group/service/GroupDetailServiceTest.kt)에서 그룹 상세의 멤버 목록·총인원, 만남 정보, 생성자의 투표 제출 전후 상태를 확인합니다.
- [GroupServiceTest](../src/test/kotlin/org/com/belog/group/service/GroupServiceTest.kt)에서 그룹 생성, 조회, 고정을 확인합니다.
- [GroupMembershipServiceTest](../src/test/kotlin/org/com/belog/group/service/GroupMembershipServiceTest.kt)에서 초대 코드, 중복 가입, 인원 제한을 검증합니다.
- [GroupDeletionIntegrationTest](../src/test/kotlin/org/com/belog/group/service/GroupDeletionIntegrationTest.kt)에서 방장 권한, 미정산, 결제 등록·만남 생성과의 동시 실행을 검증합니다.
