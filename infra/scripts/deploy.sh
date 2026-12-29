#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${EXPECTED_REVISION:?Set EXPECTED_REVISION to the full Git SHA}"
manifest=$(mktemp)
trap 'rm -f "$manifest"' EXIT
bash infra/scripts/render.sh > "$manifest"
kubectl -n info-school apply -f "$manifest"
kubectl -n info-school rollout status deployment/backend --timeout=600s
kubectl -n info-school rollout status deployment/frontend --timeout=600s
for service in backend frontend; do
  kubectl -n info-school annotate deployment "$service" \
    kubernetes.io/change-cause="revision=$EXPECTED_REVISION" --overwrite
done
# Read /version through the real frontend Service, not a local mock.
kubectl -n info-school port-forward service/frontend 18081:80 > /tmp/infoschool-deploy-port-forward.log 2>&1 &
forward_pid=$!
cleanup() {
  kill "$forward_pid" 2>/dev/null || true
  wait "$forward_pid" 2>/dev/null || true
  rm -f "$manifest"
}
trap cleanup EXIT
for attempt in $(seq 1 30); do
  if curl -fsS --max-time 3 http://127.0.0.1:18081/ready >/dev/null 2>&1; then break; fi
  sleep 1
done
for endpoint in version version.json; do
  curl -fsS --max-time 10 "http://127.0.0.1:18081/$endpoint" | \
    python3 -c 'import json,os,sys; v=json.load(sys.stdin); assert v["revision"] == os.environ["EXPECTED_REVISION"], v; print(json.dumps(v))'
done
