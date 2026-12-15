# AWS 인프라 관리

Terraform으로 서울 리전의 기존 BELOG AWS 리소스를 가져오고 이후 변경을 계획에서 검토합니다.

## 상태와 접근 준비

- GitHub의 개발·운영 Environment는 같은 AWS 계정과 서울 리전의 `belog-server` ECR 저장소를 사용합니다. 두 환경이 공유하는 ECR은 `shared`의 Terraform 상태에 한 번만 등록합니다. 개발 환경에서만 [publish-image.yml](../.github/workflows/publish-image.yml)로 이미지를 게시하고, [cd-prod.yml](../.github/workflows/cd-prod.yml)은 `develop → main` PR 머지로 `main`에 push되면 개발에서 검증한 이미지를 사용합니다. [공통 배포 워크플로](../.github/workflows/deploy.yml)는 각 Environment의 `AWS_ROLE_ARN`에 있는 계정, `AWS_REGION`, `ECR_REPOSITORY`에 해당하는 ECR에 로그인합니다. `production` Environment는 `main` 브랜치를 허용합니다.
- Terraform 1.10 이상과 2.0 미만을 사용합니다. Terraform을 실행할 계정에 이관 대상 AWS 리소스 조회와 상태 버킷의 객체 및 잠금 파일 접근 권한을 준비합니다. `aws sts get-caller-identity`로 현재 AWS 계정과 역할을 확인할 수 있습니다.
- 버전 관리와 암호화가 설정된 Terraform 전용 S3 버킷을 준비합니다. [백엔드 설정 예시](../infra/aws/shared/backend.s3.tfbackend.example)의 버킷 이름과 리전을 실제 값으로 바꿀 수 있습니다. 구성에서 상태 경로와 S3 잠금을 지정합니다.

## 최초 가져오기

Terraform은 같은 루트 디렉터리의 모든 `.tf` 파일을 함께 평가합니다. 아래 건수는 기존 AWS 리소스가 있고 **해당 루트의 Terraform 상태가 비어 있을 때** 예상되는 건수입니다. 모든 루트는 같은 S3 버킷에 서로 다른 키를 사용합니다.

| 루트 디렉터리 | S3 상태 키 | 최초 계획 |
| --- | --- | --- |
| `infra/aws/shared` | `belog/aws/shared/terraform.tfstate` | `7 to import, 0 to add, 0 to change, 0 to destroy` |
| `infra/aws/dev` | `belog/aws/dev/terraform.tfstate` | `14 to import, 0 to add, 0 to change, 0 to destroy` |
| `infra/aws/prod` | `belog/aws/prod/terraform.tfstate` | `13 to import, 0 to add, 0 to change, 0 to destroy` |

저장소 루트에서 실행합니다. `root`와 상태 버킷의 이름·리전을 지정하고 각 루트에서 초기화와 계획을 반복합니다.

```bash
root=infra/aws/shared
terraform -chdir="$root" init \
  -backend-config="bucket=<상태 버킷 이름>" \
  -backend-config="region=<상태 버킷 리전>"
terraform -chdir="$root" fmt -check
terraform -chdir="$root" validate
terraform -chdir="$root" plan -out=import.tfplan
```

계획에서 가져올 리소스 주소와 대상 AWS 리소스를 확인합니다. 일부 리소스가 이미 등록됐다면 `terraform -chdir="$root" state list`와 비교해 미등록 리소스만 계획에 있는지 확인합니다. 생성·수정·삭제가 모두 0건이고 예상한 리소스만 가져올 때 저장한 계획을 적용합니다. AWS 설정과 코드가 다르면 차이부터 확인하고 계획을 다시 생성합니다.

```bash
terraform -chdir="$root" apply import.tfplan
```

## 이관된 상태 재검증

등록을 마친 루트에서는 같은 S3 백엔드를 사용합니다. 새 작업 환경에서는 먼저 위와 같은 값으로 `terraform init`을 실행합니다. 아래 명령을 각 루트에서 실행해 등록된 리소스와 `No changes`를 확인합니다.

```bash
root=infra/aws/shared
terraform -chdir="$root" state list
terraform -chdir="$root" plan -detailed-exitcode
```

RDS 상태가 `available`인지, 개발·운영 EC2의 인스턴스 프로파일이 연결돼 있는지, Elastic IP가 배포 호스트와 일치하는지, API 헬스 체크가 정상인지 확인합니다. 이후 개발 CD에서 AWS 인증과 ECR 이미지 게시가 성공하는지 확인하고, 운영 CD에서 개발 배포 기록의 digest와 같은 이미지를 가져오는지 확인합니다.

## 공유 리소스

### ECR

기존 `belog-server` 저장소와 이미지 수명 주기 정책을 공유 상태에서 관리합니다. [ecr.tf](../infra/aws/shared/ecr.tf) · [ecr-lifecycle.tf](../infra/aws/shared/ecr-lifecycle.tf)

이미지는 `sha-<커밋 SHA>-<Actions 실행 ID>-<실행 시도 번호>`로 태그하므로 같은 커밋을 다시 빌드해도 이전 이미지의 태그가 유지됩니다. ECR 정책은 `sha-` 태그가 붙은 이미지 중 최신 30개를 보존하므로, 이전 릴리스 재배포나 롤백 전에 해당 digest가 ECR에 남아 있는지 확인합니다. [수명 주기 정책](../infra/aws/shared/ecr-lifecycle-policy.json)

### GitHub Actions 배포 역할

개발·운영은 GitHub OIDC 공급자와 `belog-github-actions-ecr-push` 역할을 공유합니다. [github-actions-iam.tf](../infra/aws/shared/github-actions-iam.tf)는 기존 공급자, 역할, ECR 권한 정책, 역할과 정책의 연결을 같은 `shared` 상태에 등록합니다.

신뢰 정책은 기존 GitHub 조직·저장소 ID와 `development`·`production` 환경 조건을 유지합니다. ECR 인증 토큰을 발급받는 권한과 `belog-server` 저장소에 이미지를 게시하는 권한도 기존 설정을 따릅니다.

### 공유 RDS

개발·운영 백엔드 컨테이너가 같은 `belog-rds` MySQL 인스턴스를 사용하므로 `shared` 상태에서 관리합니다. 기존 DB 서브넷 그룹과 보안 그룹을 참조하고, 암호화·백업·유지 관리 설정을 유지합니다. DB 비밀번호는 Terraform 구성에 선언하지 않습니다. [공유 RDS 구성](../infra/aws/shared/rds.tf)

가져오기 시점의 RDS 자동 백업 보존 기간은 0일이고, AWS 삭제 보호는 비활성 상태이며, 수동 DB 스냅샷 목록은 비어 있습니다. Terraform에서는 `prevent_destroy`로 인스턴스 삭제와 교체를 막습니다. 백업 활성화는 운영 중단이 발생할 수 있는 별도 변경으로 검토합니다.

## 개발 환경

### 네트워크

개발·운영 EC2는 같은 VPC, 서브넷, 보안 그룹을 사용합니다. 보안 그룹 이름은 `belog-dev-ec2-sg`이고 실제로 두 환경에 모두 연결되어 있습니다. [network.tf](../infra/aws/dev/network.tf)에서 기존 서브넷과 보안 그룹을 데이터 소스로 조회합니다.

### EC2 실행 역할

[ec2-iam.tf](../infra/aws/dev/ec2-iam.tf)는 개발 EC2의 `belog-dev-ec2-role`, 인스턴스 프로파일, ECR 읽기·SSM·개발 S3 접근 정책 연결을 등록합니다.

### S3

[s3.tf](../infra/aws/dev/s3.tf)는 기존 계정 리전 네임스페이스 버킷과 퍼블릭 액세스 차단, 객체 소유권, 기본 암호화, CORS를 관리합니다. 기존 `belog-dev-s3-storage-access` IAM 정책은 개발 EC2 실행 역할과 로컬 개발용 IAM 사용자가 함께 사용합니다. 정책 문서와 기존 EC2 역할 연결을 Terraform에서 관리하며, 로컬 개발용 사용자에 대한 연결은 AWS에서 유지합니다.

### Secrets Manager

[secrets-manager.tf](../infra/aws/dev/secrets-manager.tf)는 개발 계좌번호 암호화 키의 Secret 메타데이터만 가져옵니다. 기존 Secret에는 별도 리소스 정책과 자동 교체가 없습니다. 앱은 기존 배포 환경 변수 `ACCOUNT_NUMBER_ENCRYPTION_KEY`를 사용하며 Secret 버전이나 값은 Terraform 구성에 선언하지 않습니다.

### RDS

개발 환경은 `belog-rds`를 읽기 전용 데이터 소스로 조회합니다. [개발 RDS 참조](../infra/aws/dev/rds.tf) · [공유 RDS 관리](#공유-rds)

### EC2

[ec2.tf](../infra/aws/dev/ec2.tf)는 기존 개발 서버 `belog-dev-ec2`와 개발 배포가 접속하는 Elastic IP를 관리합니다. 앞에서 조회한 서브넷·보안 그룹과 개발 인스턴스 프로파일을 참조합니다. 기존 AMI, SSH 키 페어 이름, IMDSv2 설정, 20 GiB gp3 루트 디스크를 유지합니다.

## 운영 환경

### 네트워크

운영 구성은 개발과 공유하는 서브넷·보안 그룹을 데이터 소스로 조회합니다. [network.tf](../infra/aws/prod/network.tf)

### EC2 실행 역할

운영 EC2의 역할, 인스턴스 프로파일, ECR 읽기·SSM 정책 연결을 관리합니다. [ec2-iam.tf](../infra/aws/prod/ec2-iam.tf)

### S3

기존 글로벌 네임스페이스 버킷과 퍼블릭 액세스 차단, 객체 소유권, 암호화, CORS를 관리합니다. 운영 EC2의 S3 접근 권한은 실행 역할에 연결된 인라인 정책으로 관리합니다. [s3.tf](../infra/aws/prod/s3.tf)

### Secrets Manager

운영 계좌번호 암호화 키의 Secret 메타데이터를 관리합니다. [secrets-manager.tf](../infra/aws/prod/secrets-manager.tf)

### RDS

운영 환경은 개발과 함께 `belog-rds` 엔드포인트를 사용합니다. 기존 네트워크·백업 설정은 공유 구성에서 확인할 수 있습니다. [공유 RDS 관리](#공유-rds)

### EC2

기존 운영 인스턴스와 운영 배포가 사용하는 Elastic IP를 관리합니다. [ec2.tf](../infra/aws/prod/ec2.tf)
