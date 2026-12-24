# Post-log

Post-log는 [만남](meeting.md)의 공유 사진과 참여자별 회고 티켓을 관리합니다. [PostLogController](../src/main/kotlin/org/com/belog/postlog/controller/PostLogController.kt)는 만남 단위의 Post-log 요약, 임시저장·티켓 발행, 사진 업로드·등록·조회와 사진별 삭제·좋아요를 처리합니다.

## 핵심 동작

- [PostLogService](../src/main/kotlin/org/com/belog/postlog/service/PostLogService.kt)는 만남 참여자별로 회고를 임시저장하고 티켓을 한 번 발행합니다. 발행 후 해당 임시저장 기록을 삭제하며, 티켓 상세는 소유자에게 반환합니다. [PostLogCalendarService](../src/main/kotlin/org/com/belog/postlog/service/PostLogCalendarService.kt)는 소유자의 티켓을 만남 종료일 기준으로 달력에 표시합니다.
- [PostLogPhotoService](../src/main/kotlin/org/com/belog/postlog/service/PostLogPhotoService.kt)는 참여자 권한과 만남 시작일 확정 여부를 확인한 뒤 업로드 URL을 발급합니다. 사진 등록 시에는 스토리지의 객체를 검증한 뒤 DB 저장을 요청합니다.
- [PostLogPhotoRegistrationService](../src/main/kotlin/org/com/belog/postlog/service/PostLogPhotoRegistrationService.kt)는 만남 행을 잠급니다. 이미 존재하는 객체 키의 만남과 촬영 시각·오프셋이 같으면 기존 사진을 반환하고, 정보가 다르면 충돌로 처리합니다. 새로 등록된 사진이 있을 때만 업로더를 제외한 참여자에게 사진 등록 알림을 생성합니다.
- 사진 상세 화면은 새로고침과 직접 접근에서도 서버의 최신 값을 표시할 수 있도록 `GET /api/v1/post-log-photos/{photoId}`로 사진을 조회합니다. 만남이 속한 그룹의 활성 멤버에게 `photoId`, `photoUrl`, `capturedAt`, `likeCount`, `likedByMe`를 반환합니다. 인증 정보가 없으면 `401`, 활성 그룹 멤버가 아니면 `403`, 사진이 없거나 만남이 삭제됐으면 `404`를 반환합니다.
- 사진은 업로더가 아니어도 만남이 속한 그룹의 활성 멤버라면 삭제할 수 있습니다. 삭제 시 관련 좋아요도 지웁니다. 이미 발행된 티켓의 커버로 사용 중이면 사진 목록에서 제거하더라도 스토리지 객체는 보존합니다.

## 검증 경로

- [PostLogServiceIntegrationTest](../src/test/kotlin/org/com/belog/postlog/service/PostLogServiceIntegrationTest.kt)와 [PostLogCalendarServiceIntegrationTest](../src/test/kotlin/org/com/belog/postlog/service/PostLogCalendarServiceIntegrationTest.kt)에서 회고 임시저장·티켓 발행·소유자별 달력 조회를 확인합니다.
- [PostLogPhotoRegistrationServiceTest](../src/test/kotlin/org/com/belog/postlog/service/PostLogPhotoRegistrationServiceTest.kt)와 [PostLogPhotoRegistrationConcurrencyTest](../src/test/kotlin/org/com/belog/postlog/service/PostLogPhotoRegistrationConcurrencyTest.kt)에서 재등록과 동시 등록을 검증합니다.
- [PostLogPhotoRegistrationNotificationIntegrationTest](../src/test/kotlin/org/com/belog/postlog/service/PostLogPhotoRegistrationNotificationIntegrationTest.kt)에서 사진 등록 알림의 수신 범위와 중복 방지를 확인합니다.
- [PostLogPhotoServiceQueryTest](../src/test/kotlin/org/com/belog/postlog/service/PostLogPhotoServiceQueryTest.kt)에서 사진 상세 값, 조회 권한과 사진 없음 오류를 확인합니다.
