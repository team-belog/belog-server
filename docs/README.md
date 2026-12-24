# BELOG 백엔드 문서

BELOG는 만남 일정 조율과 장소 계획, 정산, 사진과 회고를 지원하는 서비스입니다. `belog-server`는 Kotlin과 Java 21을 사용하는 Spring Boot 애플리케이션입니다.

## 개발 시작점

- [저장소 작업 지침](../AGENTS.md)
- [구현 및 테스트 규칙](development.md)
- [의존성과 Gradle 태스크](../build.gradle)
- [애플리케이션 설정](../src/main/resources/application.yaml)과 [환경 변수 예시](../.env.example)
- [개발 CI 워크플로](../.github/workflows/ci-dev.yml)
- [AWS 인프라 관리](aws-infrastructure.md)
- [모니터링](monitoring.md)

## 배포

[개발 배포](../.github/workflows/cd-dev.yml)에서 [이미지를 빌드해 ECR에 게시](../.github/workflows/publish-image.yml)합니다. [공통 배포 워크플로](../.github/workflows/deploy.yml)는 digest가 포함된 이미지 주소를 받아 [EC2에서 Blue/Green 배포](../deploy/deploy-inactive.sh)를 실행합니다.

개발 배포는 이미지를 빌드하기 전에 같은 `develop` 커밋으로 `./gradlew test`를 실행합니다. 배포와 활성화된 모니터링 설정이 모두 성공하면 해당 Actions 실행의 `dev-deployment-<실행 시도 번호>` 아티팩트에 소스 커밋 SHA, ECR 이미지 digest를 포함한 주소, 실행 링크를 기록합니다. 앱이 전환됐더라도 모니터링 설정이 실패하면 운영 승격 기록을 만들지 않습니다. 아티팩트 보관 기간은 저장소 설정을 따릅니다.

[운영 PR 검사](../.github/workflows/ci-prod.yml)는 같은 저장소의 `develop → main` PR에서 현재 소스 커밋의 성공한 개발 배포 실행과 이미지 기록을 확인합니다. 개발 배포가 진행 중이면 완료 후 PR 검사를 다시 실행하고, 검사가 성공하면 PR을 merge commit 방식으로 머지합니다.

[운영 배포](../.github/workflows/cd-prod.yml)는 PR 머지로 발생한 `main` push에서 실행됩니다. `production` Environment가 `main`에서 실행된 배포만 허용하므로 PR 이벤트 대신 push를 사용합니다. 머지 커밋의 두 번째 부모에서 `develop` 커밋을 찾고, 머지 결과와 Docker 빌드 입력이 같은지 확인합니다. 이어서 [PR 검사와 같은 방식](../.github/workflows/verify-development-image.yml)으로 개발 배포 기록을 검증하고, 그 기록의 digest로 이미지를 가져와 배포합니다. 운영 EC2에는 해당 ECR 저장소를 읽을 권한이 필요합니다. 배포가 성공하면 운영 Actions 실행 요약에 소스 커밋 SHA, 배포한 이미지 주소, 개발 배포 검증 링크가 남습니다. 개발 테스트나 운영 승격 검증이 실패하면 서버 배포를 건너뛰고 Slack에 실패 단계를 알립니다.

### 롤백

[Rollback 워크플로](../.github/workflows/rollback.yml)를 GitHub Actions에서 수동으로 실행합니다. `environment`에서 대상 환경을 고르고 `confirm`을 선택해야 실행됩니다. 같은 환경의 배포와 롤백은 동시에 실행되지 않습니다.

[롤백 스크립트](../deploy/rollback.sh)는 현재 트래픽을 받지 않는 반대쪽 Blue/Green 컨테이너로 전환합니다. 정상 배포 직후에는 이 컨테이너가 직전 버전입니다. 컨테이너가 중지됐으면 다시 시작하고, 헬스 체크와 Nginx 설정 검증을 통과한 뒤 트래픽을 전환합니다. 전환 전에 실패하면 현재 버전을 유지합니다.

- 배포가 트래픽 전환 전에 실패했다면 현재 버전이 유지되므로 롤백하지 않습니다. 이때 반대쪽 컨테이너는 실패한 버전으로 교체됐을 수 있습니다.
- 스크립트는 반대쪽 컨테이너가 원하는 버전인지 검사하지 않습니다. 실행 전에 서버에서 아래 명령으로 두 컨테이너의 이미지 digest를 확인하고 배포 이력과 비교합니다. 원하는 버전이 아니면 롤백을 실행하지 않습니다.

  ```bash
  cat ~/belog/active-color
  docker inspect --format '{{.Name}} {{index .Config.Labels "belog.image"}}' belog-blue belog-green
  ```

- 반대쪽 컨테이너가 서버에 없으면 롤백할 수 없습니다. 두 버전 이상 이전으로 되돌리는 기능은 없습니다.
- 롤백한 뒤 다시 실행하면 롤백 전 버전으로 전환됩니다.
- 컨테이너만 전환하며 DB 마이그레이션은 되돌리지 않습니다. 실행 전에 전환할 버전이 현재 스키마와 데이터에서 동작하는지 확인합니다. Apple 로그인 관련 제약은 [인증 문서](auth.md#배포-및-롤백)를 참고합니다.
- 앱 전환 후 모니터링 설정만 실패했다면 롤백 대신 [Alloy를 복구](monitoring.md#alloy-복구)합니다.

## 공통 코드

| 영역 | 위치 |
| --- | --- |
| 애플리케이션 시작 | [BelogApplication.kt](../src/main/kotlin/org/com/belog/BelogApplication.kt) |
| Spring 공통 설정 | [global/config](../src/main/kotlin/org/com/belog/global/config) |
| 인증·인가 설정 | [SecurityConfig.kt](../src/main/kotlin/org/com/belog/auth/config/SecurityConfig.kt) |
| API 명세 | [global/openapi](../src/main/kotlin/org/com/belog/global/openapi) |
| 공통 응답과 오류 처리 | [global/response](../src/main/kotlin/org/com/belog/global/response), [GlobalExceptionHandler.kt](../src/main/kotlin/org/com/belog/global/error/GlobalExceptionHandler.kt) |
| 데이터베이스 스키마 변경 | [Flyway 마이그레이션](../src/main/resources/db/migration) |

## 기능별 코드와 테스트

| 기능 | 구현 | 테스트 |
| --- | --- | --- |
| [인증](auth.md) | [auth](../src/main/kotlin/org/com/belog/auth) | [auth](../src/test/kotlin/org/com/belog/auth) |
| [사용자](user.md) | [user](../src/main/kotlin/org/com/belog/user) | [user](../src/test/kotlin/org/com/belog/user) |
| [그룹](group.md) | [group](../src/main/kotlin/org/com/belog/group) | [group](../src/test/kotlin/org/com/belog/group) |
| [만남](meeting.md) | [meeting](../src/main/kotlin/org/com/belog/meeting) | [meeting](../src/test/kotlin/org/com/belog/meeting) |
| [홈](home.md) | [home](../src/main/kotlin/org/com/belog/home) | [home](../src/test/kotlin/org/com/belog/home) |
| [Pre-log](prelog.md) | [prelog](../src/main/kotlin/org/com/belog/prelog) | [prelog](../src/test/kotlin/org/com/belog/prelog) |
| [Bill-log](billlog.md) | [billlog](../src/main/kotlin/org/com/belog/billlog) | [billlog](../src/test/kotlin/org/com/belog/billlog) |
| [Post-log](postlog.md) | [postlog](../src/main/kotlin/org/com/belog/postlog) | [postlog](../src/test/kotlin/org/com/belog/postlog) |
| [알림](notification.md) | [notification](../src/main/kotlin/org/com/belog/notification) | [notification](../src/test/kotlin/org/com/belog/notification) |
