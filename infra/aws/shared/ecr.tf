resource "aws_ecr_repository" "belog_server" {
  name                 = "belog-server"
  image_tag_mutability = "MUTABLE"

  encryption_configuration {
    encryption_type = "AES256"
  }

  image_scanning_configuration {
    scan_on_push = false
  }

  lifecycle {
    prevent_destroy = true
  }
}

import {
  to = aws_ecr_repository.belog_server
  id = "belog-server"
}
