#!/usr/bin/env python3
"""Compare MinIO and Garage objects, including complete SHA-256 streams.

Run on the storage host. Credentials are read from the protected production env
file and never printed. Exit nonzero if a key, size, content type or hash differs.
"""

import argparse
import concurrent.futures
import hashlib
import json
from pathlib import Path
import sys

import boto3
from botocore.config import Config

BUCKETS = ("lectures", "submissions", "homeworks")


def read_env(path: Path) -> dict[str, str]:
    return dict(line.split("=", 1) for line in path.read_text().splitlines()
                if line and not line.startswith("#") and "=" in line)


def client(url: str, region: str, access_key: str, secret_key: str):
    return boto3.client(
        "s3", endpoint_url=url, region_name=region,
        aws_access_key_id=access_key, aws_secret_access_key=secret_key,
        config=Config(signature_version="s3v4", s3={"addressing_style": "path"},
                      retries={"max_attempts": 3, "mode": "standard"},
                      connect_timeout=5, read_timeout=300),
    )


def listing(s3, bucket: str) -> dict[str, int]:
    result = {}
    for page in s3.get_paginator("list_objects_v2").paginate(Bucket=bucket):
        for obj in page.get("Contents", ()):
            result[obj["Key"]] = obj["Size"]
    return result


def digest(s3, bucket: str, key: str) -> tuple[str, str]:
    response = s3.get_object(Bucket=bucket, Key=key)
    sha = hashlib.sha256()
    body = response["Body"]
    try:
        for chunk in body.iter_chunks(chunk_size=1024 * 1024):
            if chunk:
                sha.update(chunk)
    finally:
        body.close()
    return sha.hexdigest(), response.get("ContentType", "")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--env-file", type=Path, required=True)
    parser.add_argument("--source-url", required=True)
    parser.add_argument("--target-url", required=True)
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    env = read_env(args.env_file)
    source = client(args.source_url, "us-east-1", env["MINIO_USER"], env["MINIO_PASSWORD"])
    target = client(args.target_url, "garage", env["GARAGE_READ_KEY"], env["GARAGE_READ_SECRET"])
    issues = []
    counts = {}
    to_hash = []
    for bucket in BUCKETS:
        old, new = listing(source, bucket), listing(target, bucket)
        counts[bucket] = {"source_count": len(old), "target_count": len(new),
                          "source_bytes": sum(old.values()), "target_bytes": sum(new.values())}
        for key in sorted(old.keys() | new.keys()):
            if key not in old:
                issues.append({"bucket": bucket, "key": key, "issue": "target_only"})
            elif key not in new:
                issues.append({"bucket": bucket, "key": key, "issue": "source_only"})
            elif old[key] != new[key]:
                issues.append({"bucket": bucket, "key": key, "issue": "size_mismatch"})
            else:
                to_hash.append((bucket, key))
    print("Inventory:", json.dumps(counts, ensure_ascii=False), flush=True)

    def check(item):
        bucket, key = item
        left_hash, left_type = digest(source, bucket, key)
        right_hash, right_type = digest(target, bucket, key)
        if left_hash != right_hash:
            return {"bucket": bucket, "key": key, "issue": "sha256_mismatch"}
        if left_type != right_type:
            return {"bucket": bucket, "key": key, "issue": "content_type_mismatch",
                    "source": left_type, "target": right_type}
        return None

    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        for index, result in enumerate(pool.map(check, to_hash), 1):
            if result:
                issues.append(result)
            if index % 100 == 0 or index == len(to_hash):
                print(f"SHA-256 checked: {index}/{len(to_hash)}; issues: {len(issues)}", flush=True)

    args.report.write_text(json.dumps({"counts": counts, "checked_hashes": len(to_hash),
                                       "issues": issues}, ensure_ascii=False, indent=2) + "\n")
    args.report.chmod(0o600)
    print("Result:", "PASS" if not issues else f"FAIL ({len(issues)} issues)", flush=True)
    return 0 if not issues else 1


if __name__ == "__main__":
    sys.exit(main())
