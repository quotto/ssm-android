#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORKFLOW="$ROOT/.github/workflows/android-play-internal.yml"
README="$ROOT/README.md"
VERIFICATION="$ROOT/scripts/play_internal_verification.sh"

assert_contains() {
    local file="$1"
    local pattern="$2"
    grep -Eq "$pattern" "$file" || {
        echo "missing '$pattern' in $file" >&2
        exit 1
    }
}

assert_not_contains() {
    local file="$1"
    local pattern="$2"
    if grep -Eq "$pattern" "$file"; then
        echo "unexpected '$pattern' in $file" >&2
        exit 1
    fi
}

test -f "$WORKFLOW"
test -f "$README"
test -f "$VERIFICATION"
assert_contains "$WORKFLOW" 'actions/checkout@11d5960a326750d5838078e36cf38b85af677262'
assert_contains "$WORKFLOW" 'workflow_dispatch:'
assert_not_contains "$WORKFLOW" '^  push:'
assert_not_contains "$WORKFLOW" '^  pull_request:'
assert_not_contains "$WORKFLOW" '^  workflow_run:'
assert_contains "$WORKFLOW" 'actions: read'
assert_contains "$WORKFLOW" 'contents: read'
assert_not_contains "$WORKFLOW" 'contents: write'
assert_contains "$WORKFLOW" 'cancel-in-progress: false'
assert_contains "$WORKFLOW" 'environment:'
assert_contains "$WORKFLOW" 'name: production'
assert_contains "$WORKFLOW" 'quality_gate_run_id:'
assert_contains "$WORKFLOW" 'inputs.quality_gate_run_id'
assert_contains "$WORKFLOW" 'actions/runs/'
assert_not_contains "$WORKFLOW" 'actions/workflows/android-production.yml/runs'
assert_not_contains "$WORKFLOW" 'select_latest_quality_gate'
assert_contains "$VERIFICATION" 'refs/heads/main'
assert_contains "$VERIFICATION" 'head_branch == "main"'
assert_contains "$VERIFICATION" 'path == ".github/workflows/android-production.yml"'
assert_contains "$VERIFICATION" 'conclusion == "success"'
assert_contains "$VERIFICATION" 'workflow_dispatch'
assert_contains "$WORKFLOW" 'actions/download-artifact@d3f86a106a0bac45b974a628896c90dbdf5c8093'
assert_contains "$WORKFLOW" 'production-release-'
assert_contains "$VERIFICATION" 'production-release.metadata.json'
assert_contains "$VERIFICATION" 'sha256sum'
assert_contains "$VERIFICATION" 'unzip -tq'
assert_contains "$WORKFLOW" 'run_attempt'
assert_contains "$WORKFLOW" 'expected_version_code'
assert_not_contains "$WORKFLOW" 'prior_runs'
assert_contains "$WORKFLOW" 'actions/artifacts\?per_page=100'
assert_contains "$VERIFICATION" 'quality_gate_run_id'
assert_contains "$VERIFICATION" 'source_commit_sha'
assert_contains "$VERIFICATION" 'version_code'
assert_contains "$VERIFICATION" 'run_number'
assert_contains "$WORKFLOW" '安全停止'
assert_contains "$WORKFLOW" 'source scripts/play_internal_verification.sh'
assert_contains "$WORKFLOW" 'write_distribution_record play-internal-deployment-record.json'
assert_contains "$WORKFLOW" 'EXPECTED_VERSION_CODE:'
assert_contains "$WORKFLOW" 'inputs.expected_version_code'
assert_contains "$VERIFICATION" 'dump manifest'
assert_contains "$WORKFLOW" 'bundletool_version="1.17.2"'
assert_contains "$WORKFLOW" 'bundletool-all-\$\{bundletool_version\}\.jar'
assert_contains "$WORKFLOW" '2d4ad908faea64047c1cc9cb747e6aa667c6ab192e09607bd16b67246a8cd6ae'
assert_contains "$WORKFLOW" 'actions/upload-artifact@ea165f8d65b6e75b540449e92b4886f43607fa02'
assert_contains "$WORKFLOW" 'retention-days: 90'
assert_contains "$WORKFLOW" 'r0adkll/upload-google-play@e738b9dd8f2476ea806d921b64aacd24f34515a5'
assert_contains "$WORKFLOW" 'packageName: com.simplesubscriptionmanager'
assert_contains "$WORKFLOW" 'track: internal'
assert_contains "$WORKFLOW" 'status: completed'
assert_contains "$WORKFLOW" 'PLAY_SERVICE_ACCOUNT_JSON'
assert_not_contains "$WORKFLOW" 'google-services.json'
assert_contains "$README" '品質ゲートrun ID、配布元コミットSHA、versionCode'
assert_contains "$README" '90日間保存'

secret_env_count="$(grep -c 'secrets\.PLAY_SERVICE_ACCOUNT_JSON' "$WORKFLOW")"
test "$secret_env_count" = "1"
upload_line="$(grep -n 'Upload verified production AAB' "$WORKFLOW" | cut -d: -f1)"
secret_line="$(grep -n 'secrets\.PLAY_SERVICE_ACCOUNT_JSON' "$WORKFLOW" | cut -d: -f1)"
test "$secret_line" -gt "$upload_line"

# Execute the shared verification implementation with synthetic, non-secret fixtures.
fixture_dir="$(mktemp -d)"
jq -n '{id: 101, name: "Android production quality gate", path: ".github/workflows/android-production.yml", event: "workflow_dispatch", head_branch: "main", status: "completed", conclusion: "success", run_number: 101, run_attempt: 1, head_sha: ("b" * 40)}' > "$fixture_dir/run.json"
jq -n '{artifacts: [{id: 777, name: "production-release-101", expired: false}]}' > "$fixture_dir/artifacts.json"

source "$VERIFICATION"
require_quality_gate_run_id 101
for invalid_integer in " 1" "1 " $'1\n2' "1/../2" "%0a1" "01" "0"; do
  if require_quality_gate_run_id "$invalid_integer"; then
    echo "require_quality_gate_run_id unexpectedly accepted invalid input" >&2
    exit 1
  fi
  if require_expected_version_code "$invalid_integer"; then
    echo "require_expected_version_code unexpectedly accepted invalid input" >&2
    exit 1
  fi
done
verify_quality_gate_source_run "$(<"$fixture_dir/run.json")" 101 101 "$(printf 'b%.0s' {1..40})"
verify_quality_gate_source_run \
  "$(jq '.event = "push"' "$fixture_dir/run.json")" 101 101 "$(printf 'b%.0s' {1..40})"
if verify_quality_gate_source_run \
  "$(jq '.event = "pull_request"' "$fixture_dir/run.json")" 101 101 "$(printf 'b%.0s' {1..40})"; then
  echo 'verify_quality_gate_source_run unexpectedly accepted pull_request' >&2
  exit 1
fi
if verify_quality_gate_source_run \
  "$(jq '.head_branch = "release"' "$fixture_dir/run.json")" 101 101 "$(printf 'b%.0s' {1..40})"; then
  echo 'verify_quality_gate_source_run unexpectedly accepted a non-main branch' >&2
  exit 1
fi
if verify_quality_gate_source_run \
  "$(jq '.conclusion = "failure"' "$fixture_dir/run.json")" 101 101 "$(printf 'b%.0s' {1..40})"; then
  echo 'verify_quality_gate_source_run unexpectedly accepted a failed run' >&2
  exit 1
fi
if verify_quality_gate_source_run \
  "$(jq '.run_attempt = 2' "$fixture_dir/run.json")" 101 101 "$(printf 'b%.0s' {1..40})"; then
  echo 'verify_quality_gate_source_run unexpectedly accepted a rerun attempt' >&2
  exit 1
fi
if verify_quality_gate_source_run \
  "$(jq '.path = ".github/workflows/other.yml"' "$fixture_dir/run.json")" 101 101 "$(printf 'b%.0s' {1..40})"; then
  echo 'verify_quality_gate_source_run unexpectedly accepted a different workflow path' >&2
  exit 1
fi
test "$(select_exact_quality_gate_artifact "$(<"$fixture_dir/artifacts.json")" production-release-101)" = "777"

jq -n '{quality_gate_run_id: "100", source_commit_sha: ("a" * 40), version_code: "42", workflow_ref: "refs/heads/main"}' \
  > "$fixture_dir/prior.json"
jq -n '{quality_gate_run_id: "101", source_commit_sha: ("b" * 40), version_code: "43", workflow_ref: "refs/heads/main"}' \
  > "$fixture_dir/distinct.json"
test "$(record_duplicate_fields "$fixture_dir/prior.json" 100 "c$(printf 'a%.0s' {1..39})" 99)" = "quality_gate_run_id"
test "$(record_duplicate_fields "$fixture_dir/prior.json" 999 "$(printf 'a%.0s' {1..40})" 99)" = "source_commit_sha"
test "$(record_duplicate_fields "$fixture_dir/prior.json" 999 "$(printf 'c%.0s' {1..40})" 42)" = "version_code"
test -z "$(record_duplicate_fields "$fixture_dir/distinct.json" 999 "$(printf 'c%.0s' {1..40})" 99)"
verify_distribution_record_schema "$fixture_dir/prior.json"

record_path="$fixture_dir/generated-record.json"
(
    set -u
    export QUALITY_GATE_RUN_ID=101
    export QUALITY_GATE_HEAD_SHA="$(printf 'b%.0s' {1..40})"
    export EXPECTED_VERSION_CODE=101
    export GITHUB_REF=refs/heads/main
    export QUALITY_GATE_RUN_NUMBER=101
    export GITHUB_RUN_ID=900
    source "$VERIFICATION"
    write_distribution_record "$record_path"
)
verify_distribution_record_schema "$record_path"
test "$(jq -r '.version_code' "$record_path")" = "101"
if env -u EXPECTED_VERSION_CODE \
    QUALITY_GATE_RUN_ID=101 QUALITY_GATE_HEAD_SHA="$(printf 'b%.0s' {1..40})" \
    GITHUB_REF=refs/heads/main QUALITY_GATE_RUN_NUMBER=101 GITHUB_RUN_ID=901 \
    bash -uc 'source "$1"; write_distribution_record "$2"' _ "$VERIFICATION" "$fixture_dir/missing.json" 2>/dev/null; then
    echo 'write_distribution_record unexpectedly accepted a missing EXPECTED_VERSION_CODE' >&2
    exit 1
fi

test "$(grep -Eo 'r0adkll/upload-google-play@[0-9a-f]{40}' "$WORKFLOW" | cut -d@ -f2)" = 'e738b9dd8f2476ea806d921b64aacd24f34515a5'
test "$(grep -Eo 'r0adkll/upload-google-play@[0-9a-f]{40}' "$WORKFLOW" | cut -d@ -f2 | wc -c | tr -d '[:space:]')" = "41"

if grep -ERq 'uses: [^[:space:]]+@v[0-9]+' "$ROOT/.github/workflows"; then
    echo "GitHub Actions must be pinned to commit SHAs" >&2
    exit 1
fi

echo "Android Play internal distribution configuration tests passed"
