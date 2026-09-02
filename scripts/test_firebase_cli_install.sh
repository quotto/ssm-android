#!/usr/bin/env bash
set -euo pipefail

# This is an offline-friendly contract test when NPM_CONFIG_CACHE is already
# populated, and otherwise uses npm's normal registry resolution. The
# staging distribution workflow remains protected by package-lock SRI and the tarball
# SHA-256 check before any Firebase credential is made available.
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CLI_SOURCE="$ROOT/.github/firebase-cli"
WORK_DIR="$(mktemp -d /tmp/ssm-firebase-cli-test.XXXXXX)"
CLI_ROOT="$WORK_DIR/cli"
PACKAGE_DIR="$WORK_DIR/package"
CACHE_DIR="${NPM_CONFIG_CACHE:-$WORK_DIR/npm-cache}"
CONFIG_DIR="$WORK_DIR/config"
mkdir -p "$CLI_ROOT" "$PACKAGE_DIR" "$CACHE_DIR" "$CONFIG_DIR"
cp -- "$CLI_SOURCE/package.json" "$CLI_SOURCE/package-lock.json" "$CLI_ROOT/"

NPM_CONFIG_CACHE="$CACHE_DIR" npm pack --ignore-scripts --pack-destination "$PACKAGE_DIR" firebase-tools@15.28.2 >/dev/null 2>&1
PACKAGE="$PACKAGE_DIR/firebase-tools-15.28.2.tgz"
test -f "$PACKAGE"
test "$(sha256sum "$PACKAGE" | awk '{print $1}')" = "200d7ff9fdeb1b88446386b1b0f3d0b5d0739920e11ac0b5fdbcb13a42576b7d"

NPM_CONFIG_CACHE="$CACHE_DIR" npm ci --prefix "$CLI_ROOT" --ignore-scripts --audit=false --fund=false --prefer-offline >/dev/null
CLI="$CLI_ROOT/node_modules/.bin/firebase"
test -x "$CLI"
test "$(CI=1 XDG_CONFIG_HOME="$CONFIG_DIR" "$CLI" --version)" = "15.28.2"
test "$(node -p "require('$CLI_ROOT/node_modules/firebase-tools/package.json').version")" = "15.28.2"
echo "Firebase CLI fixed-lock installation contract passed"
