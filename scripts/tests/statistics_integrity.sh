#!/usr/bin/env bash
# Disposable synthetic DB only. No production connection or mounted data volumes.
set -euo pipefail
test_root=$(cd "$(dirname "$0")/../.." && pwd)
test_container="infoschool-statistics-migration-test-$$"
if docker inspect "$test_container" >/dev/null 2>&1; then
    echo "Refusing to use an existing container: $test_container" >&2
    exit 1
fi
docker run --rm -d --name "$test_container" -e POSTGRES_PASSWORD=synthetic-test-only \
    mirror.gcr.io/library/postgres:17-alpine >/dev/null
trap 'docker stop "$test_container" >/dev/null' EXIT
for attempt in {1..30}; do
    if docker exec "$test_container" pg_isready -U postgres >/dev/null 2>&1; then break; fi
    sleep 1
done
docker exec -i "$test_container" psql -U postgres -v ON_ERROR_STOP=1 < "$test_root/scripts/tests/statistics_integrity_fixture.sql"
for run in 1 2; do
    docker exec -i "$test_container" psql -U postgres -v ON_ERROR_STOP=1 < "$test_root/scripts/migrations/2026-09-28_statistics_integrity.sql"
done
docker exec -i "$test_container" psql -U postgres -v ON_ERROR_STOP=1 < "$test_root/scripts/tests/statistics_integrity_assertions.sql"
