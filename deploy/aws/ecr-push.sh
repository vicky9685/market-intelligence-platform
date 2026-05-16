#!/usr/bin/env bash
# ═══════════════════════════════════════════════════════════════════════════════
# AWS ECR Push + ECS Deploy Script
# Usage: ./deploy/aws/ecr-push.sh [region] [account-id]
# ═══════════════════════════════════════════════════════════════════════════════
set -euo pipefail

AWS_REGION=${1:-ap-south-1}
AWS_ACCOUNT_ID=${2:-$(aws sts get-caller-identity --query Account --output text)}
REPO_NAME="mip-api"
IMAGE_TAG="${3:-$(git rev-parse --short HEAD)}"
ECR_URI="${AWS_ACCOUNT_ID}.dkr.ecr.${AWS_REGION}.amazonaws.com/${REPO_NAME}"

echo "▶  Building Docker image..."
docker build -t "${REPO_NAME}:${IMAGE_TAG}" .

echo "▶  Creating ECR repository (idempotent)..."
aws ecr describe-repositories --repository-names "${REPO_NAME}" --region "${AWS_REGION}" 2>/dev/null || \
  aws ecr create-repository \
    --repository-name "${REPO_NAME}" \
    --region "${AWS_REGION}" \
    --image-scanning-configuration scanOnPush=true \
    --image-tag-mutability MUTABLE

echo "▶  Authenticating to ECR..."
aws ecr get-login-password --region "${AWS_REGION}" | \
  docker login --username AWS --password-stdin "${ECR_URI}"

echo "▶  Tagging and pushing..."
docker tag "${REPO_NAME}:${IMAGE_TAG}" "${ECR_URI}:${IMAGE_TAG}"
docker tag "${REPO_NAME}:${IMAGE_TAG}" "${ECR_URI}:latest"
docker push "${ECR_URI}:${IMAGE_TAG}"
docker push "${ECR_URI}:latest"

echo "▶  Updating ECS task definition..."
# Replace placeholder in task definition
sed \
  -e "s|\${AWS_ACCOUNT_ID}|${AWS_ACCOUNT_ID}|g" \
  -e "s|\${AWS_REGION}|${AWS_REGION}|g" \
  deploy/aws/ecs-task-definition.json > /tmp/task-def-resolved.json

# Register new task definition revision
TASK_DEF_ARN=$(aws ecs register-task-definition \
  --cli-input-json file:///tmp/task-def-resolved.json \
  --region "${AWS_REGION}" \
  --query taskDefinition.taskDefinitionArn \
  --output text)

echo "✓  Task definition registered: ${TASK_DEF_ARN}"

# Update service if it exists
ECS_CLUSTER="${REPO_NAME}-cluster"
ECS_SERVICE="${REPO_NAME}-service"

if aws ecs describe-services --cluster "${ECS_CLUSTER}" --services "${ECS_SERVICE}" \
     --region "${AWS_REGION}" --query 'services[0].status' --output text 2>/dev/null | grep -q ACTIVE; then
  echo "▶  Updating ECS service..."
  aws ecs update-service \
    --cluster "${ECS_CLUSTER}" \
    --service "${ECS_SERVICE}" \
    --task-definition "${TASK_DEF_ARN}" \
    --region "${AWS_REGION}"
  echo "✓  Service updated. Waiting for stability..."
  aws ecs wait services-stable \
    --cluster "${ECS_CLUSTER}" \
    --services "${ECS_SERVICE}" \
    --region "${AWS_REGION}"
  echo "✓  Deployment complete!"
else
  echo "ℹ  ECS service not found — deploy CloudFormation stack first:"
  echo "   aws cloudformation deploy \\"
  echo "     --template-file deploy/aws/cloudformation.yaml \\"
  echo "     --stack-name mip-stack \\"
  echo "     --parameter-overrides GroqApiKey=<key> DBPassword=<pass> KeyPairName=<pair> \\"
  echo "     --capabilities CAPABILITY_IAM \\"
  echo "     --region ${AWS_REGION}"
fi

echo ""
echo "Image: ${ECR_URI}:${IMAGE_TAG}"
