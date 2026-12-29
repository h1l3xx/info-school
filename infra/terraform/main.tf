locals {
  nodes = {
    control = { ip = cidrhost(var.network_cidr, 10), cpu = 2, memory = 4096, disk_gib = 20 }
    worker  = { ip = cidrhost(var.network_cidr, 11), cpu = 4, memory = 8192, disk_gib = 50 }
  }
}

resource "libvirt_pool" "school" {
  name = "info-school"
  type = "dir"
  target {
    path = "/var/lib/libvirt/images/info-school"
  }
}

resource "libvirt_network" "school" {
  name      = "info-school"
  mode      = "nat"
  bridge    = "virbr-school"
  addresses = [var.network_cidr]
  autostart = true
  dns { enabled = true }
}

resource "libvirt_volume" "node" {
  for_each = local.nodes
  name     = "${each.key}.qcow2"
  pool     = libvirt_pool.school.name
  source   = var.ubuntu_image_path
  format   = "qcow2"
  # Independent images keep the two VM disks self-contained.
  # The provider imports the source capacity; grow it before the first VM boot.
  provisioner "local-exec" {
    command = "qemu-img resize '${self.id}' '${each.value.disk_gib}G' && chown libvirt-qemu:kvm '${self.id}' && chmod 0600 '${self.id}'"
  }
}

resource "libvirt_cloudinit_disk" "node" {
  for_each = local.nodes
  name     = "${each.key}-cloudinit.iso"
  pool     = libvirt_pool.school.name
  user_data = join("\n", ["#cloud-config", yamlencode({
    hostname         = "school-${each.key}"
    manage_etc_hosts = true
    ssh_pwauth       = false
    users = [{
      name                = "ubuntu"
      groups              = ["sudo"]
      shell               = "/bin/bash"
      sudo                = "ALL=(ALL) NOPASSWD:ALL"
      lock_passwd         = true
      ssh_authorized_keys = [var.ssh_public_key]
    }]
    write_files = [{
      path        = "/etc/rancher/k3s/config.yaml"
      permissions = "0600"
      content = yamlencode(merge({
        token      = var.k3s_token
        node-name  = "school-${each.key}"
        node-ip    = each.value.ip
        node-label = ["infoschool/role=${each.key}"]
        }, { for key, value in {
          write-kubeconfig-mode = "0600"
          tls-san               = ["127.0.0.1", each.value.ip]
          disable               = ["traefik", "servicelb"]
          } : key => value if each.key == "control" }, { for key, value in {
          server = "https://${local.nodes.control.ip}:6443"
      } : key => value if each.key == "worker" }))
    }]
    runcmd = [["bash", "-ec", join("\n", [
      "curl --fail --location --retry 20 --retry-delay 5 https://get.k3s.io -o /tmp/install-k3s.sh",
      "INSTALL_K3S_VERSION='${var.k3s_version}' INSTALL_K3S_EXEC='${each.key == "control" ? "server" : "agent"}' sh /tmp/install-k3s.sh"
    ])]]
  })])
  network_config = yamlencode({
    version = 2
    ethernets = {
      primary = {
        match       = { name = "en*" }
        dhcp4       = false
        addresses   = ["${each.value.ip}/${split("/", var.network_cidr)[1]}"]
        routes      = [{ to = "default", via = cidrhost(var.network_cidr, 1) }]
        nameservers = { addresses = [cidrhost(var.network_cidr, 1)] }
      }
    }
  })
  # The ISO contains the join token; only root and the QEMU user may read it.
  provisioner "local-exec" {
    command = "chown libvirt-qemu:kvm '${split(";", self.id)[0]}' && chmod 0600 '${split(";", self.id)[0]}'"
  }
}

resource "libvirt_domain" "node" {
  for_each  = local.nodes
  name      = "school-${each.key}"
  memory    = each.value.memory
  vcpu      = each.value.cpu
  autostart = true
  cloudinit = libvirt_cloudinit_disk.node[each.key].id
  running   = true
  # 0.8.3 reads a managed file source back as volume_id. Both denote the same
  # fixed path; avoid a perpetual representation-only update. Disk contents
  # and capacity are managed by libvirt_volume above, not by this attachment.
  lifecycle {
    ignore_changes = [disk[0].file, disk[0].volume_id]
  }
  xml {
    xslt = file("${path.module}/disk-format.xsl")
  }
  cpu { mode = "host-passthrough" }
  # Explicit file source lets Ubuntu virt-aa-helper include the disk in the
  # generated AppArmor profile; pool/volume references are omitted by the helper.
  disk { file = libvirt_volume.node[each.key].id }
  graphics {
    type        = "vnc"
    listen_type = "none"
  }
  network_interface {
    network_id = libvirt_network.school.id
  }
  console {
    type        = "pty"
    target_type = "serial"
    target_port = "0"
  }
}
