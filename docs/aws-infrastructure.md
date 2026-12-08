# AWS 인프라 관리

Terraform으로 BELOG의 기존 AWS 리소스를 가져오고 이후 변경을 계획에서 검토합니다. 첫 대상은 서울 리전의 기존 `belog-server` ECR 저장소입니다. 리소스 설정과 가져오기 선언은 [ecr.tf](../infra/aws/shared/ecr.tf), 상태 백엔드와 AWS provider는 [versions.tf](../infra/aws/shared/versions.tf)에 있습니다.

## 상태와 접근 준비

- GitHub의 개발·운영 Environment는 같은 AWS 계정과 서울 리전의 `belog-server` ECR 저장소를 사용합니다. 두 환경이 공유하는 ECR은 `shared`의 Terraform 상태에 한 번만 등록합니다. 배포 설정은 [deploy.yml](../.github/workflows/deploy.yml)에서 확인할 수 있습니다.
- Terraform 1.10 이상과 2.0 미만을 사용합니다. Terraform을 실행할 계정에 대상 ECR 조회와 상태 버킷의 객체 및 잠금 파일 접근 권한을 준비합니다. `aws sts get-caller-identity`로 현재 AWS 계정과 역할을 확인할 수 있습니다.
- 버전 관리와 암호화가 설정된 Terraform 전용 S3 버킷을 준비합니다. [백엔드 설정 예시](../infra/aws/shared/backend.s3.tfbackend.example)의 버킷 이름과 리전을 실제 값으로 바꿀 수 있습니다. 구성에서 상태 경로와 S3 잠금을 지정합니다.

## 기존 ECR 가져오기

저장소 루트에서 상태 버킷 이름과 리전을 대입해 초기화하고 계획을 저장합니다. 실제 ECR에 태그가 있으면 최초 계획에서 제거 차이가 생길 수 있으므로 `ecr.tf`에 기존 태그를 반영합니다.

```bash
cd infra/aws/shared
terraform init -backend-config="bucket=<상태 버킷 이름>" -backend-config="region=<상태 버킷 리전>"
terraform fmt -check
terraform validate
terraform plan -out=ecr-import.tfplan
```

계획이 `1 to import, 0 to add, 0 to change, 0 to destroy`일 때 검토한 계획을 적용합니다. 이후 계획에서 `No changes`를 확인합니다. 기존 수명 주기 정책과 저장소 접근 정책은 별도 리소스로 이관할 때도 같은 기준으로 검토합니다.

```bash
terraform apply ecr-import.tfplan
terraform plan
```

## GitHub Actions 배포 역할 가져오기

개발·운영은 GitHub OIDC 공급자와 `belog-github-actions-ecr-push` 역할을 공유합니다. [github-actions-iam.tf](../infra/aws/shared/github-actions-iam.tf)는 기존 공급자, 역할, ECR 권한 정책, 역할과 정책의 연결을 같은 `shared` 상태에 등록합니다.

신뢰 정책은 기존 GitHub 조직·저장소 ID와 `development`·`production` 환경 조건을 유지합니다. ECR 인증 토큰을 발급받는 권한과 `belog-server` 저장소에 이미지를 게시하는 권한도 기존 설정을 따릅니다.

`infra/aws/shared`에서 `terraform plan -out=github-actions-iam-import.tfplan`을 실행합니다. 계획이 `4 to import, 0 to add, 0 to change, 0 to destroy`이면 저장된 계획을 적용하고 `terraform plan`에서 `No changes`를 확인합니다. 이후 개발 CD에서 AWS 인증과 ECR 이미지 게시 단계의 성공을 확인합니다.

## 공유 RDS 가져오기

개발·운영 백엔드 컨테이너가 같은 `belog-rds` MySQL 인스턴스를 사용하므로 `shared` 상태에서 관리합니다. 기존 DB 서브넷 그룹과 보안 그룹을 참조하고, 암호화·백업·유지 관리 설정을 유지합니다. DB 비밀번호는 Terraform 구성에 선언하지 않습니다. [공유 RDS 구성](../infra/aws/shared/rds.tf)

가져오기 시점의 RDS 자동 백업 보존 기간은 0일이고, AWS 삭제 보호는 비활성 상태이며, 수동 DB 스냅샷 목록은 비어 있습니다. Terraform에서는 `prevent_destroy`로 인스턴스 삭제와 교체를 막습니다. 백업 활성화는 운영 중단이 발생할 수 있는 별도 변경으로 검토합니다.

`infra/aws/shared`에서 `terraform plan -out=shared-rds-import.tfplan`을 실행합니다. 계획에 `1 to import, 0 to add, 0 to change, 0 to destroy`가 표시되면 저장된 계획을 적용합니다. 이후 `No changes`, RDS 상태 `available`, 개발·운영 API 헬스 체크를 확인합니다.

## 개발 환경

`infra/aws/dev`에서 공유 구성과 같은 S3 상태 버킷으로 `terraform init`을 실행합니다. 개발 상태 키는 `belog/aws/dev/terraform.tfstate`입니다. [개발 상태 설정](../infra/aws/dev/versions.tf)

### 네트워크

개발·운영 EC2는 같은 VPC, 서브넷, 보안 그룹을 사용합니다. 보안 그룹 이름은 `belog-dev-ec2-sg`이고 실제로 두 환경에 모두 연결되어 있습니다. [network.tf](../infra/aws/dev/network.tf)에서 기존 서브넷과 보안 그룹을 데이터 소스로 조회합니다.

### EC2 실행 역할

[ec2-iam.tf](../infra/aws/dev/ec2-iam.tf)는 개발 EC2의 `belog-dev-ec2-role`, 인스턴스 프로파일, ECR 읽기·SSM·개발 S3 접근 정책 연결을 등록합니다.

실행 역할을 가져올 때 `plan`에서 `5 to import, 0 to add, 0 to change, 0 to destroy`를 확인합니다. 적용 후 `No changes`와 개발 EC2의 인스턴스 프로파일 연결을 확인합니다.

### S3

[s3.tf](../infra/aws/dev/s3.tf)는 기존 계정 리전 네임스페이스 버킷과 퍼블릭 액세스 차단, 객체 소유권, 기본 암호화, CORS를 관리합니다. 기존 `belog-dev-s3-storage-access` IAM 정책은 개발 EC2 실행 역할과 로컬 개발용 IAM 사용자가 함께 사용합니다. 정책 문서와 기존 EC2 역할 연결을 Terraform에서 관리하며, 로컬 개발용 사용자에 대한 연결은 AWS에서 유지합니다.

### Secrets Manager

[secrets-manager.tf](../infra/aws/dev/secrets-manager.tf)는 개발 계좌번호 암호화 키의 Secret 메타데이터만 가져옵니다. 기존 Secret에는 별도 리소스 정책과 자동 교체가 없습니다. 앱은 기존 배포 환경 변수 `ACCOUNT_NUMBER_ENCRYPTION_KEY`를 사용하며 Secret 버전이나 값은 Terraform 구성에 선언하지 않습니다.

S3와 Secrets Manager를 함께 가져올 때 `terraform plan -out=dev-storage-import.tfplan`으로 `7 to import, 0 to add, 0 to change, 0 to destroy`를 확인합니다. 적용 후 `terraform plan`에서 `No changes`를 확인합니다.

### RDS

개발 환경은 `belog-rds`를 읽기 전용 데이터 소스로 조회합니다. `infra/aws/dev`에서 `terraform plan`을 실행해 DB 조회가 성공하고 AWS 리소스 변경이 없는지 확인합니다. [개발 RDS 참조](../infra/aws/dev/rds.tf) · [공유 RDS 관리](#공유-rds-가져오기)

### EC2

[ec2.tf](../infra/aws/dev/ec2.tf)는 기존 개발 서버 `belog-dev-ec2`와 개발 배포가 접속하는 Elastic IP를 관리합니다. 앞에서 조회한 서브넷·보안 그룹과 개발 인스턴스 프로파일을 참조합니다. 기존 AMI, SSH 키 페어 이름, IMDSv2 설정, 20 GiB gp3 루트 디스크를 유지합니다.

`infra/aws/dev`에서 `terraform plan -out=dev-ec2-import.tfplan`을 실행합니다. 계획이 `2 to import, 0 to add, 0 to change, 0 to destroy`이면 저장된 계획을 적용합니다. 적용 후 `No changes`, EC2 상태 검사, Elastic IP와 개발 배포 호스트의 일치 여부, 개발 API 헬스 체크를 확인합니다.

## 운영 환경

`infra/aws/prod`에서 개발·공유 구성과 같은 S3 상태 버킷으로 `terraform init`을 실행합니다. 운영 상태 키는 `belog/aws/prod/terraform.tfstate`입니다. 각 단계의 `plan`에서 생성·수정·삭제가 0건인지 확인합니다. [운영 상태 설정](../infra/aws/prod/versions.tf)

### 네트워크

운영 구성은 개발과 공유하는 서브넷·보안 그룹을 데이터 소스로 조회합니다. [network.tf](../infra/aws/prod/network.tf)

### EC2 실행 역할

운영 EC2의 역할, 인스턴스 프로파일, ECR 읽기·SSM 정책 연결 4건을 가져옵니다. [ec2-iam.tf](../infra/aws/prod/ec2-iam.tf)

### S3

기존 글로벌 네임스페이스 버킷과 퍼블릭 액세스 차단, 객체 소유권, 암호화, CORS를 관리합니다. 운영 EC2의 S3 접근 권한은 실행 역할에 연결된 인라인 정책으로 관리합니다. [s3.tf](../infra/aws/prod/s3.tf)

### Secrets Manager

운영 계좌번호 암호화 키의 Secret 메타데이터를 가져옵니다. S3와 Secrets Manager를 함께 가져올 때 계획에서 가져오기 7건을 확인합니다. [secrets-manager.tf](../infra/aws/prod/secrets-manager.tf)

### RDS

운영 환경은 개발과 함께 `belog-rds` 엔드포인트를 사용합니다. 기존 네트워크·백업 설정과 이관 절차는 공유 구성에서 확인할 수 있습니다. [공유 RDS 관리](#공유-rds-가져오기)

### EC2

기존 운영 인스턴스와 운영 배포가 사용하는 Elastic IP 2건을 가져옵니다. 적용 후 `terraform plan`에서 `No changes`를 확인하고, EC2 상태 검사와 운영 배포 호스트의 Elastic IP 일치 여부, 운영 API 헬스 체크를 확인합니다. [ec2.tf](../infra/aws/prod/ec2.tf)
