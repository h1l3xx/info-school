#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${BACKEND_IMAGE:?Set BACKEND_IMAGE to an immutable image reference}"
: "${FRONTEND_IMAGE:?Set FRONTEND_IMAGE to an immutable image reference}"
for reference in "$BACKEND_IMAGE" "$FRONTEND_IMAGE"; do
  [[ $reference =~ ^[a-z0-9._:/@-]+$ ]] || { echo "Invalid image reference" >&2; exit 1; }
done
kubectl kustomize infra/k8s/base | sed \
  -e "s#ghcr.io/h1l3xx/info-school/backend:bootstrap#$BACKEND_IMAGE#g" \
  -e "s#ghcr.io/h1l3xx/info-school/frontend:bootstrap#$FRONTEND_IMAGE#g"
