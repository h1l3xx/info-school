#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
kubectl create namespace monitoring --dry-run=client -o yaml | kubectl apply -f -
kubectl -n monitoring create secret generic grafana-admin \
  --from-env-file=infra/local/grafana.env --dry-run=client -o yaml | kubectl apply -f -
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts --force-update
helm repo update prometheus-community
helm upgrade --install monitor prometheus-community/kube-prometheus-stack \
  --version 96.11.1 --namespace monitoring \
  --values infra/monitoring/values.yaml --wait --timeout 15m
kubectl apply -k infra/monitoring
