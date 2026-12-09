variable "grafana_url" {
  description = "Grafana Cloud 스택 URL (예: https://<stack>.grafana.net)"
  type        = string

  validation {
    condition     = can(regex("^https://", var.grafana_url))
    error_message = "grafana_url은 https:// 로 시작해야 합니다."
  }
}

variable "grafana_auth" {
  description = "Grafana 서비스 계정 토큰 (Editor 권한)"
  type        = string
  sensitive   = true
}

variable "prometheus_data_source_name" {
  description = "메트릭을 조회할 Prometheus 데이터 소스 이름 (예: grafanacloud-<stack>-prom)"
  type        = string
}

variable "loki_data_source_name" {
  description = "로그를 조회할 Loki 데이터 소스 이름 (예: grafanacloud-<stack>-logs)"
  type        = string
}

variable "slack_contact_point_name" {
  description = "알림을 보낼 Grafana Contact point 이름 (Grafana에 이미 등록된 Slack 수신처)"
  type        = string
}
