#!/usr/bin/env bash
# Run as root on the existing Ubuntu host, before terraform init/plan/apply.
set -euo pipefail
[[ $(id -u) == 0 ]] || { echo "Run as root" >&2; exit 1; }
[[ -c /dev/kvm ]] || { echo "KVM unavailable: two real VMs cannot be created here" >&2; exit 1; }
available_kb=$(awk '/MemAvailable:/ {print $2}' /proc/meminfo)
(( available_kb > 14 * 1024 * 1024 )) || { echo "Need at least 14 GiB available RAM" >&2; exit 1; }
available_kb=$(df -Pk /var/lib | awk 'NR==2 {print $4}')
(( available_kb > 80 * 1024 * 1024 )) || { echo "Need at least 80 GiB free disk" >&2; exit 1; }
apt-get update
# Avoid automatic service restarts on a host that also serves production.
DEBIAN_FRONTEND=noninteractive NEEDRESTART_MODE=l apt-get install -y --no-install-recommends --no-upgrade \
  qemu-system-x86 qemu-utils libvirt-daemon-system libvirt-clients \
  cloud-image-utils ca-certificates curl unzip xsltproc
systemctl enable --now libvirtd
install -d -m 755 /var/lib/libvirt/images/info-school-base
cd /var/lib/libvirt/images/info-school-base
if [[ ! -s noble-server-cloudimg-amd64.img ]]; then
  curl -fL --retry 3 https://cloud-images.ubuntu.com/noble/current/SHA256SUMS -o SHA256SUMS
  curl -fL --retry 3 https://cloud-images.ubuntu.com/noble/current/noble-server-cloudimg-amd64.img -o noble-server-cloudimg-amd64.img.partial
  mv noble-server-cloudimg-amd64.img.partial noble-server-cloudimg-amd64.img
  awk '$2 == "*noble-server-cloudimg-amd64.img" || $2 == "noble-server-cloudimg-amd64.img"' SHA256SUMS > image.sha256
  [[ -s image.sha256 ]]
  sha256sum -c image.sha256 || { rm noble-server-cloudimg-amd64.img; exit 1; }
fi
echo "Host ready. Install Terraform 1.10+, then review terraform plan before apply."
