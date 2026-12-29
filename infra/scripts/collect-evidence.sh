#!/usr/bin/env bash
# Saves command results, never Kubernetes Secrets or Terraform state/plan JSON.
set -euo pipefail
cd "$(dirname "$0")/../.."
directory=${1:-artifacts/cluster-evidence}
mkdir -p "$directory"
date -u '+%Y-%m-%dT%H:%M:%SZ' > "$directory/checked-at.txt"
kubectl get nodes -o wide > "$directory/nodes.txt"
kubectl -n info-school get deployment,statefulset,pod,service,pvc -o wide > "$directory/workloads.txt"
kubectl -n monitoring get deployment,statefulset,daemonset,pod -o wide > "$directory/monitoring.txt"
kubectl -n info-school get deployment backend frontend \
  -o jsonpath='{range .items[*]}{.metadata.name}{"\t"}{.spec.template.spec.containers[0].image}{"\n"}{end}' \
  > "$directory/images.txt"
kubectl top nodes > "$directory/node-usage.txt"
kubectl get prometheusrule -n monitoring > "$directory/alert-rules.txt"
echo "Saved non-secret command evidence to $directory"
