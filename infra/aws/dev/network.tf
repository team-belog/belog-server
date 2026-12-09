data "aws_subnet" "ec2" {
  id     = "subnet-01b54d3b00ad13e42"
  vpc_id = "vpc-0c8299c3636cec8bc"
}

data "aws_security_group" "ec2" {
  id     = "sg-00b8e3a7268d4900d"
  vpc_id = data.aws_subnet.ec2.vpc_id
}
