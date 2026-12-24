# 알림

알림 기능은 앱 내 알림함과 FCM 푸시 발송을 담당합니다. [NotificationController](../src/main/kotlin/org/com/belog/notification/controller/NotificationController.kt)는 `/api/v1/notifications` 아래에서 알림 목록·읽음 처리, 푸시 설정, 기기 등록·해제를 처리합니다.

## 생성과 조회

- [NotificationService](../src/main/kotlin/org/com/belog/notification/service/NotificationService.kt)는 활성 수신자에 대한 알림과 발송 Outbox를 같은 트랜잭션에서 저장합니다. 중복 방지 키를 기준으로 이미 생성된 알림이나 Outbox는 다시 만들지 않습니다. 푸시 수신 설정은 발송 시점에 적용되므로, 푸시를 끈 사용자도 앱에서 알림을 확인할 수 있습니다.
- [NotificationQueryService](../src/main/kotlin/org/com/belog/notification/service/NotificationQueryService.kt)는 로그인한 사용자의 알림만 조회합니다. 읽음 처리도 수신자가 일치하는 알림에 적용합니다. [홈](home.md)은 미확인 알림 유무를 이 조회 서비스에서 가져옵니다.
- [NotificationDeviceService](../src/main/kotlin/org/com/belog/notification/service/NotificationDeviceService.kt)는 사용자와 기기 ID로 등록을 관리합니다. 같은 FCM 토큰이 다른 활성 등록에서 쓰이면 기존 등록을 비활성화합니다.

## 예약 리마인드

각 기능의 워커가 한국 시간 기준으로 대상을 찾아 [NotificationReminderRunner](../src/main/kotlin/org/com/belog/notification/worker/NotificationReminderRunner.kt)로 알림을 생성합니다. 한 대상의 처리가 실패해도 나머지 대상은 계속 처리합니다.

| 알림 | 대상 | 실행 시각 설정 |
| --- | --- | --- |
| [만남 시작 전](../src/main/kotlin/org/com/belog/meeting/worker/MeetingReminderWorker.kt) | 확정된 만남의 시작이 다가온 참여자 | `morning-cron` |
| [Pre-log 작성](../src/main/kotlin/org/com/belog/prelog/worker/PreLogReminderWorker.kt) | 확정된 만남의 시작이 임박한 참여자 | `morning-cron` |
| [비활성 그룹](../src/main/kotlin/org/com/belog/group/worker/GroupReminderWorker.kt) | 마지막 만남이 종료된 뒤 일정 기간이 지났고 종료되지 않은 만남이 없는 그룹의 멤버 | `morning-cron` |
| [Post-log 작성](../src/main/kotlin/org/com/belog/postlog/worker/PostLogReminderWorker.kt) | 확정된 만남의 종료일을 맞은 참여자 | `evening-cron` |

실행 시각은 [application.yaml](../src/main/resources/application.yaml)의 `notification.reminder`에서, 기준 일수는 각 기능의 `ReminderService`에서 관리합니다.

## 발송과 재시도

- [NotificationOutboxWorker](../src/main/kotlin/org/com/belog/notification/worker/NotificationOutboxWorker.kt)는 오래 처리 중이던 항목을 대기로 되돌린 뒤 발송 대기 항목을 가져옵니다. [NotificationOutboxRepositoryCustomImpl](../src/main/kotlin/org/com/belog/notification/repository/NotificationOutboxRepositoryCustomImpl.kt)은 `FOR UPDATE SKIP LOCKED`로 여러 워커가 같은 항목을 동시에 가져가지 않도록 합니다.
- [NotificationOutboxProcessingService](../src/main/kotlin/org/com/belog/notification/service/NotificationOutboxProcessingService.kt)에서 수신자가 비활성 상태이거나 푸시를 껐거나 활성 기기가 없으면 발송을 건너뜁니다. 한 기기라도 성공하면 발송 성공으로 기록하고, 성공 없이 재시도 가능한 실패가 있으면 시도 한도 안에서 대기 시간을 늘려 다시 시도합니다. 무효 토큰은 비활성화합니다.

## 발송 실패 원인 확인

[FirebasePushNotificationSender](../src/main/kotlin/org/com/belog/notification/infrastructure/FirebasePushNotificationSender.kt)는 토큰별 발송 실패를 구조화 로그로 남깁니다. 재시도하지 않는 실패(`PERMANENT_FAILURE`)는 `ERROR`, 무효 토큰과 재시도 가능한 실패는 `WARN`으로 기록합니다. FCM 토큰은 기록하지 않습니다.

Grafana Explore에서 Loki 데이터 소스를 선택하고 다음 쿼리로 조회합니다.

```logql
{service_name="belog", env="prod"} |= "FCM push send failed" | json
```

| 필드 | 내용 |
| --- | --- |
| `notification_id` | 알림 ID. `notification_outbox.notification_id`와 대조할 수 있습니다. |
| `push_outcome` | 서버의 발송 결과 분류 |
| `fcm_messaging_error_code` | FCM 전용 에러 코드. 응답에 없으면 `UNKNOWN`입니다. |
| `fcm_error_code` | Firebase 공통 에러 코드 |
| `fcm_http_status` | FCM 응답의 HTTP 상태 코드. 응답을 받지 못했으면 `UNKNOWN`입니다. |
| `fcm_error_message` | FCM 예외 메시지 |

`SENDER_ID_MISMATCH`는 토큰을 발급한 Firebase 프로젝트와 서버의 프로젝트가 다르다는 뜻입니다. 서버 설정 오류로도 발생할 수 있어 해당 토큰을 자동으로 비활성화하지 않습니다.

## 검증 경로

- [NotificationServiceIntegrationTest](../src/test/kotlin/org/com/belog/notification/service/NotificationServiceIntegrationTest.kt)에서 앱 내 알림 저장, 읽음 처리, 중복 방지와 Outbox 생성을 확인합니다.
- [NotificationOutboxClaimConcurrencyTest](../src/test/kotlin/org/com/belog/notification/service/NotificationOutboxClaimConcurrencyTest.kt)와 [NotificationOutboxProcessingServiceTest](../src/test/kotlin/org/com/belog/notification/service/NotificationOutboxProcessingServiceTest.kt)에서 동시 선점과 발송 상태 전이를 검증합니다.
- [NotificationDeviceServiceTest](../src/test/kotlin/org/com/belog/notification/service/NotificationDeviceServiceTest.kt)에서 기기 등록 및 동일 토큰의 중복 등록 처리를 확인합니다.
