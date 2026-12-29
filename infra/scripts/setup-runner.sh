#!/usr/bin/env bash
# Run as root INSIDE the lab Control VM. All arguments are paths, not secrets.
set -euo pipefail
[[ $(id -u) == 0 ]] || { echo "Run as root inside the lab VM" >&2; exit 1; }
archive=${1:?Path to verified actions-runner-linux-x64 archive}
token_file=${2:?Path to a fresh GitHub registration token, mode 0600}
kubeconfig=${3:?Path to the limited runner kubeconfig}
getent passwd runner >/dev/null || useradd --create-home --shell /bin/bash runner
apt-get update
DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=l apt-get install -y --no-install-recommends git curl python3 libicu74 libssl3t64
install -d -o runner -g runner -m 700 /home/runner/.kube
install -o runner -g runner -m 600 "$kubeconfig" /home/runner/.kube/config
install -d -o runner -g runner /home/runner/actions-runner
if [[ ! -f /home/runner/actions-runner/.runner ]]; then
  tar -xzf "$archive" -C /home/runner/actions-runner
  chown -R runner:runner /home/runner/actions-runner
  cd /home/runner/actions-runner
  sudo -u runner ./config.sh --unattended \
    --url https://github.com/h1l3xx/info-school \
    --token "$(cat "$token_file")" \
    --name infoschool-k8s-control --labels infoschool-k8s --work _work
  ./svc.sh install runner
fi
cd /home/runner/actions-runner
# K3s's kubectl wrapper otherwise selects /etc/rancher/k3s/k3s.yaml.
service=actions.runner.h1l3xx-info-school.infoschool-k8s-control.service
install -d -m 755 "/etc/systemd/system/$service.d"
printf '[Service]\nEnvironment=KUBECONFIG=/home/runner/.kube/config\n' \
  > "/etc/systemd/system/$service.d/kubeconfig.conf"
systemctl daemon-reload
systemctl restart "$service"
rm -f "$token_file" "$kubeconfig"
