#!/usr/bin/env python3
"""Run on the hypervisor; store the join token in an ignored file with mode 0600."""
import argparse
import json
import os
from pathlib import Path
import secrets

parser = argparse.ArgumentParser()
parser.add_argument("--public-key", required=True)
args = parser.parse_args()
public_key = Path(args.public_key).read_text().strip()
if not public_key.startswith(("ssh-ed25519 ", "ssh-rsa ")):
    parser.error("Expected an OpenSSH public key")
path = Path(__file__).resolve().parents[1] / "terraform" / "terraform.tfvars.json"
try:
    fd = os.open(path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
except FileExistsError:
    parser.exit(message="Terraform variables already exist; keeping existing join token.\n")
with os.fdopen(fd, "w") as stream:
    json.dump({"ssh_public_key": public_key, "k3s_token": secrets.token_hex(32)}, stream)
    stream.write("\n")
print("Created Terraform variables; secret values were not printed.")
