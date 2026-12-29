#!/usr/bin/env python3
"""Generate fresh lab-only credentials. Never reads production .env files."""
import argparse
import os
from pathlib import Path
import secrets
from urllib.parse import urlparse

parser = argparse.ArgumentParser()
parser.add_argument("--directory", default="infra/local")
parser.add_argument("--site-url", default="http://localhost:18080")
args = parser.parse_args()
url = urlparse(args.site_url)
if url.scheme not in {"http", "https"} or not url.netloc or any(c in args.site_url for c in "\r\n"):
    parser.error("--site-url must be an HTTP(S) URL")
directory = Path(args.directory)
directory.mkdir(mode=0o700, parents=True, exist_ok=True)
key, secret = "GK" + secrets.token_hex(16), secrets.token_hex(32)
values = {
    "DATABASE_PASSWORD": secrets.token_hex(24),
    "JWT_SECRET": secrets.token_hex(48),
    "ADMIN_EMAIL": "admin@cluster.infoschool.local",
    "ADMIN_PASSWORD": secrets.token_urlsafe(24),
    "S3_ACCESS_KEY": key,
    "S3_SECRET_KEY": secret,
    "S3_READ_ACCESS_KEY": key,
    "S3_READ_SECRET_KEY": secret,
    "S3_PUBLIC_ENDPOINT": args.site_url.rstrip("/") + "/s3",
}
files = {
    "app.env": "".join(f"{key}={value}\n" for key, value in values.items()),
    "grafana.env": f"admin-user=admin\nadmin-password={secrets.token_urlsafe(24)}\n",
    "garage.toml": f'''metadata_dir = "/var/lib/garage/meta"
data_dir = "/var/lib/garage/data"
db_engine = "sqlite"
replication_factor = 1
rpc_bind_addr = "[::]:3901"
rpc_public_addr = "127.0.0.1:3901"
rpc_secret = "{secrets.token_hex(32)}"
[s3_api]
s3_region = "garage"
api_bind_addr = "[::]:3900"
''',
}
if any((directory / name).exists() for name in files):
    parser.error("credentials already exist; refusing to rotate keys or overwrite files")
for name, content in files.items():
    fd = os.open(directory / name, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
    with os.fdopen(fd, "w") as stream:
        stream.write(content)
print(f"Generated lab credentials in {directory}; values were not printed.")
