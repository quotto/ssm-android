#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APP_GRADLE="$ROOT/app/build.gradle.kts"
BUILD_CONFIGURATION="$ROOT/buildSrc/src/main/kotlin/BuildConfiguration.kt"
PR_WORKFLOW="$ROOT/.github/workflows/android-pr.yml"
DIST_WORKFLOW="$ROOT/.github/workflows/android-staging-distribute.yml"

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
assert_contains "$APP_GRADLE" 'STAGING_API_BASE_URL'
assert_contains "$APP_GRADLE" 'PRODUCTION_API_BASE_URL'

assert_contains "$PR_WORKFLOW" 'pull_request:'
assert_contains "$PR_WORKFLOW" 'opened'
assert_contains "$PR_WORKFLOW" 'synchronize'
assert_contains "$PR_WORKFLOW" 'reopened'
assert_contains "$PR_WORKFLOW" 'ready_for_review'
assert_contains "$PR_WORKFLOW" 'STAGING_GOOGLE_SERVICES_JSON_BASE64'
assert_contains "$PR_WORKFLOW" 'pull_request\.head\.sha'
assert_contains "$PR_WORKFLOW" 'retention-days: 14'
assert_contains "$PR_WORKFLOW" 'StagingRelease'
assert_not_contains "$PR_WORKFLOW" 'FIREBASE_SERVICE_ACCOUNT_JSON'
assert_not_contains "$PR_WORKFLOW" 'ANDROID_UPLOAD_KEYSTORE'

assert_contains "$DIST_WORKFLOW" 'workflow_run:'
assert_contains "$DIST_WORKFLOW" 'actions/download-artifact'
assert_contains "$DIST_WORKFLOW" 'apksigner'
assert_contains "$DIST_WORKFLOW" 'firebase-tools@'
assert_contains "$DIST_WORKFLOW" 'FIREBASE_SERVICE_ACCOUNT_JSON'
assert_contains "$DIST_WORKFLOW" 'pull-requests: read'
assert_contains "$DIST_WORKFLOW" 'firebase-tools@15\.28\.2'
assert_contains "$DIST_WORKFLOW" 'manifest application-id'
assert_contains "$DIST_WORKFLOW" 'com\.simplesubscriptionmanager\.staging'
assert_contains "$DIST_WORKFLOW" 'manifest debuggable'
assert_not_contains "$DIST_WORKFLOW" 'actions/checkout'
assert_not_contains "$DIST_WORKFLOW" './gradlew'

if grep -ERq 'uses: [^[:space:]]+@v[0-9]+' "$ROOT/.github/workflows"; then
  echo "GitHub Actions must be pinned to commit SHAs" >&2
  exit 1
fi

echo "Android deploy configuration tests passed"
