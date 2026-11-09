#!/usr/bin/env python3
"""Check style on new lines without reformatting unrelated legacy files."""

import os
import re
import subprocess
import sys


ZERO_SHA = "0" * 40
EMPTY_TREE = "4b825dc642cb6eb9a060e54bf8d69288fbee4904"
SOURCE_SUFFIXES = (".kt", ".kts", ".ts", ".tsx", ".py", ".sh", ".yml", ".yaml", ".css")


def git(*args: str) -> subprocess.CompletedProcess[str]:
    return subprocess.run(("git", *args), text=True, capture_output=True, check=False)


def revision_exists(revision: str) -> bool:
    return git("cat-file", "-e", f"{revision}^{{commit}}").returncode == 0


def diff_base() -> str:
    for variable in ("CI_MERGE_REQUEST_DIFF_BASE_SHA", "CI_COMMIT_BEFORE_SHA"):
        candidate = os.getenv(variable, "")
        if candidate and candidate != ZERO_SHA and revision_exists(candidate):
            return candidate
    parent = git("rev-parse", "HEAD^")
    return parent.stdout.strip() if parent.returncode == 0 else EMPTY_TREE


def main() -> int:
    base = diff_base()
    target = os.getenv("CI_COMMIT_SHA", "HEAD")
    whitespace = git("diff", "--check", base, target)
    if whitespace.returncode != 0:
        print(whitespace.stdout + whitespace.stderr, file=sys.stderr, end="")

    patch = git("diff", "--no-ext-diff", "--unified=0", "--diff-filter=ACMR", base, target)
    if patch.returncode != 0:
        print(patch.stderr, file=sys.stderr, end="")
        return 1

    issues: list[str] = []
    path = ""
    line_number = 0
    for line in patch.stdout.splitlines():
        if line.startswith("+++ b/"):
            path = line[6:]
        elif line.startswith("@@ "):
            match = re.search(r"\+(\d+)", line)
            if match:
                line_number = int(match.group(1))
        elif line.startswith("+") and not line.startswith("+++"):
            content = line[1:]
            if path.endswith(SOURCE_SUFFIXES):
                if "\t" in content:
                    issues.append(f"{path}:{line_number}: tab character in source line")
                if content.startswith(("<<<<<<<", "=======", ">>>>>>>")):
                    issues.append(f"{path}:{line_number}: unresolved merge marker")
            line_number += 1
        elif line.startswith(" "):
            line_number += 1

    for issue in issues:
        print(issue, file=sys.stderr)
    if whitespace.returncode != 0 or issues:
        return 1
    print("Style check passed for changed lines")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
