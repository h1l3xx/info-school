#!/usr/bin/env bash
# One-time administrator operation. CI uses deploy.sh with namespace-limited RBAC.
set -euo pipefail
cd "$(dirname "$0")/../.."
kubectl apply -f infra/k8s/base/namespace.yaml
kubectl -n info-school create secret generic app-secrets \
  --from-env-file=infra/local/app.env --dry-run=client -o yaml | kubectl apply -f -
kubectl -n info-school create secret generic garage-config \
  --from-file=garage.toml=infra/local/garage.toml --dry-run=client -o yaml | kubectl apply -f -
bash infra/scripts/render.sh | kubectl apply -f -
kubectl -n info-school rollout status statefulset/garage --timeout=600s
key=$(kubectl -n info-school get secret app-secrets -o jsonpath='{.data.S3_ACCESS_KEY}' | base64 --decode)
for bucket in lectures submissions homeworks; do
  if ! kubectl -n info-school exec garage-0 -- /garage bucket info "$bucket" >/dev/null 2>&1; then
    kubectl -n info-school exec garage-0 -- /garage bucket create "$bucket" >/dev/null
  fi
  kubectl -n info-school exec garage-0 -- /garage bucket allow --read --write --owner "$bucket" --key "$key" >/dev/null
  printf 'Garage bucket ready: %s\n' "$bucket"
done
kubectl apply -f infra/k8s/deployer.yaml
bash infra/scripts/deploy.sh
