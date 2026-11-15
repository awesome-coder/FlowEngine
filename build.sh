#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

echo
echo "  FlowEngine build"
echo "  ----------------"

cd "$ROOT/frontend"
if [ ! -d node_modules ]; then
  npm install --no-fund --no-audit
fi
npm run build

cd "$ROOT/backend"
sh ./mvnw -q -DskipTests package

echo
echo "  Build complete: $ROOT/backend/target/flowengine-1.0.0.jar"
echo "  Start with: ./start.sh"
echo
