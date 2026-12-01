locals {
  prod_selector  = "job=\"belog\", env=\"prod\""
  http_selector  = "${local.prod_selector}, uri!~\"/actuator.*\""
  http_5xx_count = "http_server_requests_seconds_count{${local.http_selector}, status=~\"5..\"}"

  notification_scheduler_selector = "${local.prod_selector}, code_namespace=~\"org\\\\.com\\\\.belog\\\\.notification\\\\..*\", outcome=\"SUCCESS\""

  prod_alert_rules = {
    server_down = {
      dashboard_panel_id = 2
      name               = "서버 다운"
      severity           = "critical"
      expr               = "sum(up{${local.prod_selector}}) or vector(0)"
      operator           = "lt"
      threshold          = 1
      for                = "3m"
      no_data_state      = "Alerting"
      exec_err_state     = "Error"
      summary            = "prod 앱 컨테이너가 수집되지 않습니다."
      description        = "실행 중인 앱 컨테이너가 3분 동안 0개입니다. 앱 컨테이너 또는 Alloy가 멈췄는지 확인하세요."
    }
    http_5xx_spike = {
      dashboard_panel_id = 7
      name               = "5xx 급증"
      severity           = "critical"
      # increase()는 카운터가 처음 수집되기 전에 쌓인 값을 세지 못한다.
      # 10분 전에도 있던 카운터는 증가량을, 10분 안에 새로 생긴 카운터(처음 발생한 API·상태·예외 조합, 배포 직후)는 현재 값 전체를 더한다.
      # 단, 새 카운터의 값이 최근 10분 안에 쌓였다고 보장될 때만 더한다.
      # 10분 전 수집이 정상이었거나(그때 없던 카운터) 컨테이너 가동 시간이 10분 미만이어야 하며, 수집 공백 뒤 과거 누적값이 새 오류로 집계되지 않게 한다.
      # 첫 수집 전에 쌓인 오류는 발생 시각을 수집 주기(60초) 단위로만 알 수 있어, 판정 구간이 경계에서 최대 1분 늘어날 수 있다.
      expr           = <<-EOT
        (sum(increase(${local.http_5xx_count}[10m]) and ${local.http_5xx_count} offset 10m) or vector(0))
        + (
          sum(
            (${local.http_5xx_count} unless ${local.http_5xx_count} offset 10m)
            and on (color) ((up{${local.prod_selector}} offset 10m == 1) or (process_uptime_seconds{${local.prod_selector}} < 600))
          )
          or vector(0)
        )
      EOT
      operator       = "gt"
      threshold      = 4.5
      for            = "0s"
      no_data_state  = "OK"
      exec_err_state = "Error"
      summary        = "최근 약 10분 동안 5xx 응답이 5건 이상 발생했습니다."
      description    = "대시보드의 HTTP 행과 에러 로그 패널에서 실패한 요청과 예외를 확인하세요."
    }
    db_connection_pending = {
      dashboard_panel_id = 16
      name               = "DB 커넥션 대기"
      severity           = "warning"
      expr               = "max(hikaricp_connections_pending{${local.prod_selector}}) or vector(0)"
      operator           = "gt"
      threshold          = 0
      for                = "5m"
      no_data_state      = "OK"
      exec_err_state     = "Error"
      summary            = "DB 커넥션을 기다리는 요청이 5분 동안 계속 있습니다."
      description        = "커넥션 풀이 부족하거나 오래 걸리는 쿼리·트랜잭션이 커넥션을 붙잡고 있을 수 있습니다."
    }
    outbox_backlog = {
      dashboard_panel_id = 19
      name               = "Outbox 적체"
      severity           = "warning"
      expr               = "max(notification_outbox_messages{${local.prod_selector}, status=\"pending\"})"
      operator           = "gt"
      threshold          = 100
      for                = "10m"
      no_data_state      = "OK"
      exec_err_state     = "Error"
      summary            = "발송 대기 중인 알림 Outbox가 10분 동안 100건을 넘습니다."
      description        = "발송 워커가 처리량을 따라가지 못하거나 FCM 발송이 지연되고 있을 수 있습니다."
    }
    notification_scheduler_stalled = {
      dashboard_panel_id = 21
      name               = "알림 스케줄러 중단"
      severity           = "critical"
      # 작업별 최근 5분 성공 완료 횟수. 성공 시계열이 없는 작업은 0으로 채우고, 앱이 수집되지 않을 때는 서버 다운 규칙에 맡긴다.
      expr           = <<-EOT
        (
          sum by (code_function) (increase(tasks_scheduled_execution_seconds_count{${local.notification_scheduler_selector}, code_function=~"processPendingOutbox|refresh"}[5m]))
          or label_replace(vector(0), "code_function", "processPendingOutbox", "", "")
          or label_replace(vector(0), "code_function", "refresh", "", "")
        )
        and on () (sum(up{${local.prod_selector}}) > 0)
      EOT
      operator       = "lt"
      threshold      = 1
      for            = "2m"
      no_data_state  = "OK"
      exec_err_state = "Error"
      summary        = "알림 스케줄러 작업 {{ $labels.code_function }}이(가) 5분 동안 성공적으로 완료되지 않았습니다."
      description    = "processPendingOutbox는 발송 워커, refresh는 Outbox 지표 갱신입니다. 작업이 멈췄거나 계속 실패하고 있는지 로그를 확인하세요."
    }
  }
}

resource "grafana_rule_group" "belog_prod" {
  name             = "belog-prod"
  folder_uid       = grafana_folder.belog.uid
  interval_seconds = 60

  dynamic "rule" {
    for_each = local.prod_alert_rules

    content {
      name           = rule.value.name
      condition      = "C"
      for            = rule.value.for
      no_data_state  = rule.value.no_data_state
      exec_err_state = rule.value.exec_err_state

      notification_settings {
        contact_point   = var.slack_contact_point_name
        group_by        = ["grafana_folder", "alertname"]
        group_wait      = "30s"
        group_interval  = "5m"
        repeat_interval = "4h"
      }

      labels = {
        env      = "prod"
        severity = rule.value.severity
      }

      annotations = {
        summary          = rule.value.summary
        description      = rule.value.description
        __dashboardUid__ = grafana_dashboard.belog_server.uid
        __panelId__      = tostring(rule.value.dashboard_panel_id)
      }

      data {
        ref_id         = "A"
        datasource_uid = data.grafana_data_source.prometheus.uid

        relative_time_range {
          from = 600
          to   = 0
        }

        model = jsonencode({
          refId         = "A"
          expr          = rule.value.expr
          instant       = true
          range         = false
          intervalMs    = 1000
          maxDataPoints = 43200
        })
      }

      data {
        ref_id         = "C"
        datasource_uid = "__expr__"

        relative_time_range {
          from = 0
          to   = 0
        }

        model = jsonencode({
          refId      = "C"
          type       = "threshold"
          expression = "A"
          datasource = { type = "__expr__", uid = "__expr__" }
          conditions = [{
            evaluator = { type = rule.value.operator, params = [rule.value.threshold] }
          }]
        })
      }
    }
  }
}
