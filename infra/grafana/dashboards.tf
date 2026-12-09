resource "grafana_dashboard" "belog_server" {
  folder = grafana_folder.belog.uid
  config_json = templatefile("${path.module}/dashboards/belog-server.json.tftpl", {
    prometheus_uid = data.grafana_data_source.prometheus.uid
    loki_uid       = data.grafana_data_source.loki.uid
  })
}
