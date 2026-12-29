#!/usr/bin/env python3
"""Administrator-only bootstrap. Never prints the service account token."""
import argparse
import base64
import json
import os
from pathlib import Path
import subprocess
import time

parser = argparse.ArgumentParser()
parser.add_argument("--server", default="https://10.77.0.10:6443")
parser.add_argument("--output", default="infra/local/runner-kubeconfig")
args = parser.parse_args()
output = Path(args.output)
if output.exists():
    parser.error("output already exists; refusing to overwrite credentials")
manifest = {
    "apiVersion": "v1", "kind": "Secret", "type": "kubernetes.io/service-account-token",
    "metadata": {
        "name": "github-deployer-token", "namespace": "info-school",
        "annotations": {"kubernetes.io/service-account.name": "github-deployer"},
    },
}
subprocess.run(["kubectl", "apply", "-f", "-"], input=json.dumps(manifest), text=True, check=True)
data = {}
for _ in range(30):
    secret = json.loads(subprocess.check_output([
        "kubectl", "-n", "info-school", "get", "secret", "github-deployer-token", "-o", "json",
    ]))
    data = secret.get("data", {})
    if "token" in data and "ca.crt" in data:
        break
    time.sleep(1)
else:
    raise SystemExit("Service account token was not populated")
config = {
    "apiVersion": "v1", "kind": "Config", "current-context": "cluster-lab",
    "clusters": [{"name": "cluster-lab", "cluster": {
        "server": args.server, "certificate-authority-data": data["ca.crt"],
    }}],
    "users": [{"name": "github-deployer", "user": {"token": base64.b64decode(data["token"]).decode()}}],
    "contexts": [{"name": "cluster-lab", "context": {
        "cluster": "cluster-lab", "user": "github-deployer", "namespace": "info-school",
    }}],
}
output.parent.mkdir(parents=True, exist_ok=True)
fd = os.open(output, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
with os.fdopen(fd, "w") as stream:
    json.dump(config, stream)
    stream.write("\n")
print(f"Wrote namespace-limited runner kubeconfig to {output}; token was not printed.")
