#!/usr/bin/env bash
set -euo pipefail

if [ ! -f "${FDB_CLUSTER_FILE}" ]; then
  echo "docker:docker@fdb:4500" > "${FDB_CLUSTER_FILE}"
fi

echo "Using FDB_CLUSTER_FILE at ${FDB_CLUSTER_FILE}:"
cat "${FDB_CLUSTER_FILE}" || true

echo "Starting app..."
exec java -jar /app/app.jar
