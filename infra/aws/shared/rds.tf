resource "aws_db_instance" "app" {
  identifier                   = "belog-rds"
  db_name                      = "belog"
  engine                       = "mysql"
  engine_version               = "8.4.9"
  engine_lifecycle_support     = "open-source-rds-extended-support-disabled"
  auto_minor_version_upgrade   = true
  instance_class               = "db.t4g.micro"
  allocated_storage            = 20
  storage_type                 = "gp2"
  storage_encrypted            = true
  kms_key_id                   = "arn:aws:kms:ap-northeast-2:134051031700:key/3ed1652d-f459-4544-a307-9c9f9f6cf291"
  availability_zone            = "ap-northeast-2c"
  multi_az                     = false
  db_subnet_group_name         = "default-vpc-0c8299c3636cec8bc"
  vpc_security_group_ids       = ["sg-0c2599d4cf9a5dc27", "sg-0e9729f1b0a3dc174"]
  publicly_accessible          = true
  port                         = 3306
  parameter_group_name         = "default.mysql8.4"
  option_group_name            = "default:mysql-8-4"
  ca_cert_identifier           = "rds-ca-rsa2048-g1"
  backup_retention_period      = 0
  backup_window                = "13:49-14:19"
  copy_tags_to_snapshot        = true
  deletion_protection          = false
  maintenance_window           = "fri:20:22-fri:20:52"
  monitoring_interval          = 0
  database_insights_mode       = "standard"
  performance_insights_enabled = false

  lifecycle {
    prevent_destroy = true
    # These flags control future Terraform operations, not settings read from AWS.
    ignore_changes = [
      apply_immediately,
      skip_final_snapshot,
    ]
  }
}

import {
  to = aws_db_instance.app
  id = "belog-rds"
}
