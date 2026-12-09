locals {
  storage_bucket_name       = "belog-dev-storage-134051031700-ap-northeast-2-an"
  storage_access_policy_arn = "arn:aws:iam::134051031700:policy/belog-dev-s3-storage-access"
}

resource "aws_s3_bucket" "storage" {
  bucket           = local.storage_bucket_name
  bucket_namespace = "account-regional"

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_s3_bucket_public_access_block" "storage" {
  bucket = aws_s3_bucket.storage.id

  block_public_acls       = true
  ignore_public_acls      = true
  block_public_policy     = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_ownership_controls" "storage" {
  bucket = aws_s3_bucket.storage.id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "storage" {
  bucket = aws_s3_bucket.storage.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }

    bucket_key_enabled       = true
    blocked_encryption_types = ["SSE-C"]
  }
}

resource "aws_s3_bucket_cors_configuration" "storage" {
  bucket = aws_s3_bucket.storage.id

  cors_rule {
    allowed_headers = ["Content-Type"]
    allowed_methods = ["PUT", "GET", "HEAD"]
    allowed_origins = [
      "http://localhost:3000",
      "https://belog.co.kr",
      "https://www.belog.co.kr",
    ]
    expose_headers  = ["ETag"]
    max_age_seconds = 3600
  }
}

resource "aws_iam_policy" "storage_access" {
  name = "belog-dev-s3-storage-access"

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid      = "ManageBelogDevStorage"
        Effect   = "Allow"
        Action   = ["s3:PutObject", "s3:GetObject", "s3:DeleteObject"]
        Resource = ["${aws_s3_bucket.storage.arn}/*"]
      },
      {
        Sid      = "ListBelogDevStorage"
        Effect   = "Allow"
        Action   = "s3:ListBucket"
        Resource = aws_s3_bucket.storage.arn
      },
    ]
  })
}

import {
  to = aws_s3_bucket.storage
  id = local.storage_bucket_name
}

import {
  to = aws_s3_bucket_public_access_block.storage
  id = local.storage_bucket_name
}

import {
  to = aws_s3_bucket_ownership_controls.storage
  id = local.storage_bucket_name
}

import {
  to = aws_s3_bucket_server_side_encryption_configuration.storage
  id = local.storage_bucket_name
}

import {
  to = aws_s3_bucket_cors_configuration.storage
  id = local.storage_bucket_name
}

import {
  to = aws_iam_policy.storage_access
  id = local.storage_access_policy_arn
}
