#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
JAR="$ROOT/backend/target/flowengine-1.0.0.jar"

if [ ! -f "$JAR" ]; then
  echo "JAR not found, running build first..."
  "$ROOT/build.sh"
fi

export FLOWENGINE_DATA_DIR="$ROOT/data"
export FLOWENGINE_AUTO_DEPLOY=true

echo
echo "  FlowEngine is starting"
echo "  http://localhost:8080"
echo "  Press Ctrl+C to stop."
echo

exec java -jar "$JAR"
