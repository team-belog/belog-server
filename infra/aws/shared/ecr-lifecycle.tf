resource "aws_ecr_lifecycle_policy" "belog_server" {
  repository = aws_ecr_repository.belog_server.name
  policy     = file("${path.module}/ecr-lifecycle-policy.json")
}

import {
  to = aws_ecr_lifecycle_policy.belog_server
  id = "belog-server"
}
