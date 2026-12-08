locals {
  ec2_role_name = "belog-dev-ec2-role"
  ec2_policy_arns = {
    ecr_pull = "arn:aws:iam::aws:policy/AmazonEC2ContainerRegistryPullOnly"
    s3       = "arn:aws:iam::134051031700:policy/belog-dev-s3-storage-access"
    ssm      = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
  }
}

resource "aws_iam_role" "ec2" {
  name        = local.ec2_role_name
  description = "Allows EC2 instances to call AWS services on your behalf."

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect = "Allow"
      Principal = {
        Service = "ec2.amazonaws.com"
      }
      Action = "sts:AssumeRole"
    }]
  })
}

resource "aws_iam_instance_profile" "ec2" {
  name = local.ec2_role_name
  role = aws_iam_role.ec2.name
}

resource "aws_iam_role_policy_attachment" "ec2" {
  for_each = local.ec2_policy_arns

  role       = aws_iam_role.ec2.name
  policy_arn = each.value
}

import {
  to = aws_iam_role.ec2
  id = local.ec2_role_name
}

import {
  to = aws_iam_instance_profile.ec2
  id = local.ec2_role_name
}

import {
  for_each = local.ec2_policy_arns

  to = aws_iam_role_policy_attachment.ec2[each.key]
  id = "${local.ec2_role_name}/${each.value}"
}
