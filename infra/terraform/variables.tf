variable "libvirt_uri" {
  description = "Run Terraform on the existing Ubuntu host. No physical NIC bridging."
  type        = string
  default     = "qemu:///system"
}

variable "ssh_public_key" {
  description = "Public key for the ubuntu user inside both VMs."
  type        = string
  validation {
    condition     = can(regex("^ssh-(ed25519|rsa) ", var.ssh_public_key))
    error_message = "Provide an OpenSSH public key, never a private key."
  }
}

variable "k3s_token" {
  type        = string
  sensitive   = true
  description = "Shared join token; generated locally and stored only in ignored tfvars/state."
  validation {
    condition     = can(regex("^[a-f0-9]{64}$", var.k3s_token))
    error_message = "Use openssl rand -hex 32."
  }
}

variable "k3s_version" {
  type    = string
  default = "v1.36.8+k3s1"
  validation {
    condition     = can(regex("^v[0-9]+\\.[0-9]+\\.[0-9]+\\+k3s[0-9]+$", var.k3s_version))
    error_message = "Pin an exact stable K3s release."
  }
}

variable "network_cidr" {
  type    = string
  default = "10.77.0.0/24"
}

variable "ubuntu_image_path" {
  type        = string
  default     = "/var/lib/libvirt/images/info-school-base/noble-server-cloudimg-amd64.img"
  description = "Local cloud image verified against Ubuntu SHA256SUMS by prepare-host.sh."
}
