#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP_GRADLE="$ROOT/app/build.gradle.kts"
BUILD_CONFIGURATION="$ROOT/buildSrc/src/main/kotlin/BuildConfiguration.kt"
PR_WORKFLOW="$ROOT/.github/workflows/android-pr.yml"
DIST_WORKFLOW="$ROOT/.github/workflows/android-staging-distribute.yml"
PRODUCTION_WORKFLOW="$ROOT/.github/workflows/android-production.yml"
PLAY_WORKFLOW="$ROOT/.github/workflows/android-play-internal.yml"
CLI_LOCK_DIR="$ROOT/.github/firebase-cli"
CLI_INSTALL_TEST="$ROOT/scripts/test_firebase_cli_install.sh"

assert_contains() {
  local file="$1"
  local pattern="$2"
  if ! grep -Eq "$pattern" "$file"; then
    echo "missing '$pattern' in $file" >&2
    exit 1
  fi
}

assert_not_contains() {
  local file="$1"
  local pattern="$2"
  if grep -Eq "$pattern" "$file"; then
    echo "unexpected '$pattern' in $file" >&2
    exit 1
  fi
}

assert_contains "$APP_GRADLE" 'create\("staging"\)'
assert_contains "$APP_GRADLE" 'create\("production"\)'
assert_contains "$APP_GRADLE" 'applicationIdSuffix = ".staging"'
assert_contains "$BUILD_CONFIGURATION" 'GITHUB_RUN_NUMBER'
assert_contains "$BUILD_CONFIGURATION" 'localVersionName'
assert_contains "$BUILD_CONFIGURATION" 'localVersionCode'
assert_contains "$APP_GRADLE" 'signingConfigs'
assert_contains "$APP_GRADLE" 'API_BASE_URL'
assert_contains "$PR_WORKFLOW" 'API_BASE_URL'
assert_contains "$PRODUCTION_WORKFLOW" 'API_BASE_URL'

assert_contains "$PR_WORKFLOW" 'pull_request:'
assert_contains "$PR_WORKFLOW" 'opened'
assert_contains "$PR_WORKFLOW" 'synchronize'
assert_contains "$PR_WORKFLOW" 'reopened'
assert_contains "$PR_WORKFLOW" 'ready_for_review'
assert_contains "$PR_WORKFLOW" 'STAGING_GOOGLE_SERVICES_JSON_BASE64'
assert_contains "$PR_WORKFLOW" 'pull_request\.head\.sha'
assert_contains "$PR_WORKFLOW" 'retention-days: 14'
assert_contains "$PR_WORKFLOW" 'StagingRelease'
assert_contains "$PR_WORKFLOW" 'firebase-cli/package-lock.json'
assert_not_contains "$PR_WORKFLOW" 'FIREBASE_SERVICE_ACCOUNT_JSON'
assert_not_contains "$PR_WORKFLOW" 'ANDROID_UPLOAD_KEYSTORE'

assert_contains "$DIST_WORKFLOW" 'pull_request_target:'
assert_not_contains "$DIST_WORKFLOW" 'workflow_run:'
assert_contains "$DIST_WORKFLOW" 'Wait for this PR revision quality gate'
assert_contains "$DIST_WORKFLOW" 'actions/download-artifact'
assert_contains "$DIST_WORKFLOW" 'apksigner'
assert_contains "$DIST_WORKFLOW" 'firebase-tools@'
assert_contains "$DIST_WORKFLOW" 'FIREBASE_SERVICE_ACCOUNT_JSON'
assert_contains "$DIST_WORKFLOW" 'pull-requests: read'
assert_not_contains "$DIST_WORKFLOW" 'contents: read'
assert_contains "$DIST_WORKFLOW" 'firebase-tools@15\.28\.2'
assert_contains "$DIST_WORKFLOW" 'Install and verify pinned Firebase CLI'
assert_contains "$DIST_WORKFLOW" 'sha256sum --check --strict'
assert_contains "$DIST_WORKFLOW" 'npm ci --prefix'
assert_contains "$DIST_WORKFLOW" 'lock_sha256='
assert_contains "$DIST_WORKFLOW" 'artifact/firebase-cli/package-lock.json'
assert_contains "$DIST_WORKFLOW" 'FIREBASE_CLI_PATH'
assert_not_contains "$DIST_WORKFLOW" 'tar -xzf'
assert_contains "$DIST_WORKFLOW" 'manifest application-id'
assert_contains "$DIST_WORKFLOW" 'com\.simplesubscriptionmanager\.staging'
assert_contains "$DIST_WORKFLOW" 'manifest debuggable'
assert_not_contains "$DIST_WORKFLOW" 'actions/checkout'
assert_not_contains "$DIST_WORKFLOW" './gradlew'
test -f "$CLI_LOCK_DIR/package.json"
test -f "$CLI_LOCK_DIR/package-lock.json"
test -x "$CLI_INSTALL_TEST"
lock_sha256="$(sha256sum "$CLI_LOCK_DIR/package-lock.json" | awk '{print $1}')"
package_json_sha256="$(sha256sum "$CLI_LOCK_DIR/package.json" | awk '{print $1}')"
assert_contains "$DIST_WORKFLOW" "lock_sha256='$lock_sha256'"
assert_contains "$DIST_WORKFLOW" "package_json_sha256='$package_json_sha256'"

python3 - "$PR_WORKFLOW" "$DIST_WORKFLOW" "$PRODUCTION_WORKFLOW" "$PLAY_WORKFLOW" "$CLI_LOCK_DIR/package.json" "$CLI_LOCK_DIR/package-lock.json" <<'PY'
import re
import json
import sys
from pathlib import Path

paths = [Path(item) for item in sys.argv[1:]]
package_json = json.loads(paths[4].read_text(encoding="utf-8"))
package_lock = json.loads(paths[5].read_text(encoding="utf-8"))
assert package_json["dependencies"]["firebase-tools"] == "15.28.2"
assert package_lock["packages"][""]["dependencies"]["firebase-tools"] == "15.28.2"
locked_cli = package_lock["packages"]["node_modules/firebase-tools"]
assert locked_cli["version"] == "15.28.2"
assert locked_cli["resolved"].startswith("https://registry.npmjs.org/")
assert locked_cli["integrity"].startswith("sha512-")
allowed = {
    "actions/checkout@11d5960a326750d5838078e36cf38b85af677262",
    "actions/setup-java@cf277c60eb25467037889841efdb72551f06f6c3",
    "android-actions/setup-android@40fd30fb8d7440372e1316f5d1809ec01dcd3699",
    "gradle/actions/setup-gradle@ed408507eac070d1f99cc633dbcf757c94c7933a",
    "gradle/actions/setup-gradle@017a9effdb900e5b5b2fddfb590a105619dca3c3",
    "actions/download-artifact@d3f86a106a0bac45b974a628896c90dbdf5c8093",
    "actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02",
    "r0adkll/upload-google-play@e738b9dd8f2476ea806d921b64aacd24f34515a5",
}
for path in paths:
    for line in path.read_text(encoding="utf-8").splitlines():
        match = re.search(r"uses:\s*([^\s#]+)", line)
        if not match:
            continue
        action = match.group(1)
        assert re.fullmatch(r"[^@]+@[0-9a-f]{40}", action), (path, action)
        assert action in allowed, (path, action)

import yaml

staging = yaml.safe_load(paths[1].read_text(encoding="utf-8"))
assert staging["permissions"] == {"actions": "read", "pull-requests": "read"}
steps = staging["jobs"]["validate-sign-and-distribute"]["steps"]
install_index = next(i for i, step in enumerate(steps) if step.get("name") == "Install and verify pinned Firebase CLI")
distribute_index = next(i for i, step in enumerate(steps) if step.get("name") == "Distribute signed staging APK")
assert install_index < distribute_index
install_run = steps[install_index]["run"]
install_text = repr(steps[install_index])
assert 'mkdir -p "$package_dir" "$cli_root"' in install_run
assert install_run.index('mkdir -p "$package_dir" "$cli_root"') < install_run.index('cp -- artifact/firebase-cli/package.json')
assert "15.28.2" in install_text
assert "ignore-scripts" in install_text
assert "npm ci --prefix" in install_text
assert "artifact/firebase-cli/package-lock.json" in install_text
assert "lock_sha256" in install_text
assert "sha256sum --check --strict" in install_text
assert "GITHUB_ENV" in install_text and "FIREBASE_CLI_PATH" in install_text
assert "test -x \"$cli\"" in install_text
assert "tar -xzf" not in install_text
assert "secrets." not in install_text
assert "FIREBASE_SERVICE_ACCOUNT_JSON" not in install_text
distribute_text = repr(steps[distribute_index])
assert "secrets.FIREBASE_SERVICE_ACCOUNT_JSON" in distribute_text
assert "$FIREBASE_CLI_PATH" in distribute_text
assert "npx" not in distribute_text and "npm" not in distribute_text
print("GitHub Actions pinning and staging secret separation passed")
PY

"$CLI_INSTALL_TEST"
echo "Android deploy configuration tests passed"
