resource "aws_iam_openid_connect_provider" "github_actions" {
  url             = "https://token.actions.githubusercontent.com"
  client_id_list  = ["sts.amazonaws.com"]
  thumbprint_list = ["ab9d0263244dd0326eb67015705a667e79cfe998"]

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_iam_role" "github_actions_ecr_push" {
  name = "belog-github-actions-ecr-push"

  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect = "Allow"
      Principal = {
        Federated = aws_iam_openid_connect_provider.github_actions.arn
      }
      Action = "sts:AssumeRoleWithWebIdentity"
      Condition = {
        StringEquals = {
          "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
        }
        StringLike = {
          "token.actions.githubusercontent.com:sub" = [
            "repo:team-belog@316475818/belog-server@1332816666:environment:development",
            "repo:team-belog@316475818/belog-server@1332816666:environment:production",
          ]
        }
      }
    }]
  })
}

resource "aws_iam_policy" "github_actions_ecr_push" {
  name = "belog-ecr-push-policy"

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid      = "GetEcrAuthorizationToken"
        Effect   = "Allow"
        Action   = "ecr:GetAuthorizationToken"
        Resource = "*"
      },
      {
        Sid    = "PushBelogImage"
        Effect = "Allow"
        Action = [
          "ecr:BatchCheckLayerAvailability",
          "ecr:BatchGetImage",
          "ecr:CompleteLayerUpload",
          "ecr:DescribeImages",
          "ecr:InitiateLayerUpload",
          "ecr:PutImage",
          "ecr:UploadLayerPart",
        ]
        Resource = aws_ecr_repository.belog_server.arn
      },
    ]
  })
}

resource "aws_iam_role_policy_attachment" "github_actions_ecr_push" {
  role       = aws_iam_role.github_actions_ecr_push.name
  policy_arn = aws_iam_policy.github_actions_ecr_push.arn
}

import {
  to = aws_iam_openid_connect_provider.github_actions
  id = "arn:aws:iam::134051031700:oidc-provider/token.actions.githubusercontent.com"
}

import {
  to = aws_iam_role.github_actions_ecr_push
  id = "belog-github-actions-ecr-push"
}

import {
  to = aws_iam_policy.github_actions_ecr_push
  id = "arn:aws:iam::134051031700:policy/belog-ecr-push-policy"
}

import {
  to = aws_iam_role_policy_attachment.github_actions_ecr_push
  id = "belog-github-actions-ecr-push/arn:aws:iam::134051031700:policy/belog-ecr-push-policy"
}
