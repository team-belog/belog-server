resource "aws_secretsmanager_secret" "account_number_encryption_key" {
  name = "belog/prod/account-number-encryption-key"

  lifecycle {
    prevent_destroy = true
    # AWS does not return these operation settings when reading an existing secret.
    ignore_changes = [
      force_overwrite_replica_secret,
      recovery_window_in_days,
    ]
  }
}

import {
  to = aws_secretsmanager_secret.account_number_encryption_key
  id = "arn:aws:secretsmanager:ap-northeast-2:134051031700:secret:belog/prod/account-number-encryption-key-S4eqyg"
}
