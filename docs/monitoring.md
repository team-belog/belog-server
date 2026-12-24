# 모니터링

앱의 메트릭과 로그를 Grafana Cloud로 보내고, 대시보드와 운영 알림 규칙을 Terraform으로 관리합니다.

## 수집

각 EC2의 Grafana Alloy가 실행 중인 `belog-blue`, `belog-green` 컨테이너를 찾아 `/actuator/prometheus` 메트릭과 컨테이너 로그를 전송합니다. 수집 대상과 라벨은 [config.alloy](../deploy/alloy/config.alloy)에서 관리합니다. 메트릭은 `job="belog"`, 로그는 `service_name="belog"`로 조회하고, `env` 라벨로 개발(`dev`)과 운영(`prod`)을 구분합니다.

[공통 배포 워크플로](../.github/workflows/deploy.yml)는 GitHub Environment의 `MONITORING_ENABLED` 변수가 `true`일 때 Alloy를 설정합니다. 이때 `ALLOY_ENV` Secret에 다음 값을 `KEY=value` 형식으로 한 줄씩 넣어야 합니다.

- `GRAFANA_PROM_URL`, `GRAFANA_PROM_USER`
- `GRAFANA_LOKI_URL`, `GRAFANA_LOKI_USER`
- `GRAFANA_CLOUD_TOKEN`

### Alloy 복구

앱은 전환됐지만 모니터링 설정이 실패하면 앱을 롤백하지 않고 해당 서버에서 Alloy만 복구합니다. 먼저 Actions 로그에서 실패 원인을 확인합니다. 아래 명령은 운영 서버 기준이며, 개발 서버에서는 `prod` 대신 `dev`를 사용합니다.

서버에 설치된 설정으로 다시 시작할 때는 다음 명령을 실행합니다.

```bash
~/belog/start-alloy.sh prod
```

설정 검증에 실패한 `config.alloy`는 서버에 설치되지 않습니다. 이때 위 명령을 실행하면 이전 설정으로 시작하거나, 설치된 설정이 없으면 실패합니다. 설정을 고친 뒤 서버에 복사하고 절대 경로를 두 번째 인자로 지정합니다. 검증을 통과하면 스크립트가 새 설정을 설치하고 Alloy를 시작합니다.

```bash
~/belog/start-alloy.sh prod /tmp/config.alloy
```

서버에서 고친 설정은 다음 배포 때 저장소의 파일로 덮어쓰므로 저장소에도 반영합니다.

## 대시보드와 알림

- [대시보드](../infra/grafana/dashboards/belog-server.json.tftpl)에서 서버 상태, HTTP, JVM, DB, 알림 처리, 오류 로그를 확인합니다.
- [알림 규칙](../infra/grafana/alerting.tf)은 운영 환경의 서버 다운, 5xx 급증, DB 커넥션 대기, Outbox 적체, 알림 스케줄러 중단을 감지해 Slack으로 보냅니다. 임계값과 지속 시간은 이 파일에서 관리합니다.

기능별 로그 조회 방법은 [푸시 발송 실패](notification.md#발송-실패-원인-확인)와 [지도 연동 실패](prelog.md#핵심-동작)를 참고합니다.

## Terraform 적용

[infra/grafana](../infra/grafana)에서 폴더, 대시보드, 알림 규칙을 관리합니다. Prometheus·Loki 데이터 소스와 Slack Contact point는 Grafana에 미리 등록되어 있어야 합니다.

1. 필요한 Terraform 버전을 [versions.tf](../infra/grafana/versions.tf)에서 확인합니다.
2. [terraform.tfvars.example](../infra/grafana/terraform.tfvars.example)을 `infra/grafana/terraform.tfvars`로 복사해 값을 채웁니다. 이 파일은 커밋하지 않습니다.
3. Editor 권한이 있는 Grafana 서비스 계정 토큰을 `TF_VAR_grafana_auth` 환경 변수로 주입합니다.
4. 저장소 루트에서 계획을 확인하고 적용합니다.

```bash
terraform -chdir=infra/grafana init
terraform -chdir=infra/grafana plan -out=grafana.tfplan
terraform -chdir=infra/grafana apply grafana.tfplan
```

이 구성에는 원격 상태 저장소가 없어 Terraform 상태가 실행한 위치에 로컬로 저장됩니다. 기존 리소스를 변경할 때는 처음 적용한 상태 파일이 필요합니다. 상태 파일 없이 적용하면 리소스를 새로 만들려고 하므로, 계획에 예상하지 않은 생성이 있으면 적용하지 않습니다.
