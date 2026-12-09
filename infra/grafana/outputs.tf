output "belog_server_dashboard_url" {
  description = "서버 모니터링 대시보드 URL"
  value       = grafana_dashboard.belog_server.url
}
