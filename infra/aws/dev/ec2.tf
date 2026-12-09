resource "aws_instance" "app" {
  ami                    = "ami-0bc151a94289adb52"
  instance_type          = "t3.micro"
  key_name               = "belog-server"
  iam_instance_profile   = aws_iam_instance_profile.ec2.name
  subnet_id              = data.aws_subnet.ec2.id
  vpc_security_group_ids = [data.aws_security_group.ec2.id]
  ebs_optimized          = true

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
    http_protocol_ipv6          = "disabled"
    instance_metadata_tags      = "disabled"
  }

  root_block_device {
    delete_on_termination = true
    encrypted             = false
    iops                  = 3000
    throughput            = 125
    volume_size           = 20
    volume_type           = "gp3"
  }

  tags = {
    Name = "belog-dev-ec2"
  }

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_eip" "app" {
  domain   = "vpc"
  instance = aws_instance.app.id

  lifecycle {
    prevent_destroy = true
  }
}

import {
  to = aws_instance.app
  id = "i-08bcdcd69694b0497"
}

import {
  to = aws_eip.app
  id = "eipalloc-080b15c9956c9eb53"
}
