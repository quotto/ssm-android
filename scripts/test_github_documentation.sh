#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DOC="$ROOT/docs/ci-cd-runbook.md"
DEPENDABOT="$ROOT/.github/dependabot.yml"

assert_contains() {
    local file="$1"
    local pattern="$2"
    grep -Eq -- "$pattern" "$file" || {
        echo "missing '$pattern' in $file" >&2
        exit 1
    }
}

assert_not_contains() {
    local file="$1"
    local pattern="$2"
    if grep -Eiq -- "$pattern" "$file"; then
        echo "unexpected '$pattern' in $file" >&2
        exit 1
    fi
}

test -f "$DOC"
test -f "$DEPENDABOT"
assert_contains "$DOC" 'android-production\.yml'
assert_contains "$DOC" 'android-play-internal\.yml'
assert_contains "$DOC" 'android-pr\.yml'
assert_contains "$DOC" 'android-staging-distribute\.yml'
assert_contains "$DOC" 'workflow_dispatch'
assert_contains "$DOC" 'contents: read'
assert_contains "$DOC" 'actions: read'
assert_contains "$DOC" 'production'
assert_contains "$DOC" 'API 31'
assert_contains "$DOC" 'API 36'
assert_contains "$DOC" '14日'
assert_contains "$DOC" '90日'
assert_contains "$DOC" 'API_BASE_URL'
assert_contains "$DOC" 'FIREBASE_APP_ID_PRODUCTION'
assert_contains "$DOC" 'PRODUCTION_GOOGLE_SERVICES_JSON_BASE64'
assert_contains "$DOC" 'PLAY_SERVICE_ACCOUNT_JSON'
assert_contains "$DOC" 'firebase --version'
assert_contains "$DOC" 'checksum'
assert_contains "$DOC" 'npm pack --ignore-scripts'
assert_contains "$DOC" 'sha256sum --check --status'
assert_contains "$DOC" 'npm install --prefix'
assert_contains "$DOC" 'SRI integrity'
assert_contains "$DOC" 'npm ci --ignore-scripts'
assert_contains "$DOC" '\.github/firebase-cli/package-lock\.json'
assert_contains "$DOC" '--save-exact'
assert_contains "$DOC" 'versionName'
assert_contains "$DOC" 'versionCode'
assert_contains "$DOC" '/actions/runs/<ID>'
assert_contains "$DOC" 'run number #23'
assert_contains "$DOC" 'versionCode 23'
assert_contains "$DOC" '1\.4\.27'
assert_contains "$DOC" 'versionName は `1\.4\.27`、versionCode は `27`'
assert_contains "$DOC" '0\.1'
assert_contains "$DOC" 'versionName `0\.1`、versionCode `1`'
assert_contains "$DOC" 'localVersionCode'
assert_contains "$DOC" 'API_BASE_URL'
assert_contains "$DOC" 'https://ssm-stg\.wackwack\.net'
assert_contains "$DOC" 'STAGING_GOOGLE_SERVICES_JSON_BASE64'
assert_contains "$DOC" 'FIREBASE_APP_ID_STAGING'
assert_contains "$DOC" 'FIREBASE_TESTER_GROUPS_STAGING'
assert_contains "$DOC" 'FIREBASE_SERVICE_ACCOUNT_JSON'
assert_contains "$DOC" 'ANDROID_UPLOAD_KEYSTORE_BASE64'
assert_contains "$DOC" 'local\.properties'
assert_contains "$DOC" 'API_BASE_URL'
assert_contains "$DOC" 'staging flavor'
assert_contains "$DOC" 'staging API'
assert_contains "$DOC" 'staging Firebase Android 設定'
assert_contains "$DOC" 'assembleStagingDebug'
assert_contains "$DOC" 'connectedStagingDebugAndroidTest'
assert_contains "$DOC" 'internal track'
assert_contains "$DOC" '配布後'
assert_contains "$DOC" '再実行'
assert_contains "$DOC" '未設定'
assert_contains "$DOC" 'UI テストが遅延'
assert_contains "$DOC" 'E2E失敗は非ブロッキング'
assert_contains "$DOC" 'FTL.*診断補完'
assert_not_contains "$DOC" 'FTLを実施しても、API 31/36の本番品質ゲート成功条件は変更しません'
assert_contains "$DOC" 'Firebase 障害'
assert_contains "$DOC" 'Play 障害'
assert_contains "$DOC" '漏えい'
assert_contains "$DOC" 'cancel-in-progress: true'
assert_not_contains "$DOC" 'BEGIN (RSA|OPENSSH|PRIVATE) KEY'
assert_not_contains "$DOC" 'AIza[0-9A-Za-z_-]{20,}'

python3 - "$DEPENDABOT" <<'PY'
import sys
from pathlib import Path
import yaml

config = yaml.safe_load(Path(sys.argv[1]).read_text())
updates = config.get("updates", [])
assert len(updates) == 1
entry = updates[0]
assert entry["package-ecosystem"] == "github-actions"
assert entry["directory"] == "/"
assert entry["schedule"]["interval"] == "monthly"
assert entry["schedule"]["timezone"] == "Asia/Tokyo"
assert "day" not in entry["schedule"]
print("Dependabot configuration passed")
PY

python3 - "$ROOT/.github/workflows/android-pr.yml" "$ROOT/.github/workflows/android-staging-distribute.yml" "$ROOT/.github/workflows/android-production.yml" "$ROOT/.github/workflows/android-play-internal.yml" "$DOC" <<'PY'
import sys
from pathlib import Path
import yaml

pr = yaml.safe_load(Path(sys.argv[1]).read_text())
staging = yaml.safe_load(Path(sys.argv[2]).read_text())
production = yaml.safe_load(Path(sys.argv[3]).read_text())
play = yaml.safe_load(Path(sys.argv[4]).read_text())
doc_lines = Path(sys.argv[5]).read_text().splitlines()
pr_rows = [line for line in doc_lines if line.startswith("| `android-pr.yml` ")]
staging_rows = [line for line in doc_lines if line.startswith("| `android-staging-distribute.yml` ")]
play_rows = [line for line in doc_lines if line.startswith("| `android-play-internal.yml` ")]
assert len(pr_rows) == 1
assert "`contents: read`" in pr_rows[0]
assert len(staging_rows) == 1
assert "`actions: read`" in staging_rows[0]
assert "`pull-requests: read`" in staging_rows[0]
assert "`contents: read`" not in staging_rows[0]
assert len(play_rows) == 1
assert "`actions: read`" in play_rows[0]
assert "`contents: read`" in play_rows[0]

def events(document):
    # PyYAML 5.x follows YAML 1.1 and parses the unquoted workflow key `on` as True.
    return document.get("on", document.get(True))

production_events = events(production)
play_events = events(play)
pr_events = events(pr)
staging_events = events(staging)
assert pr["permissions"] == {"contents": "read"}
assert "pull_request" in pr_events
assert pr["jobs"]["quality-and-staging-apk"]["env"]["API_BASE_URL"]
assert pr["concurrency"]["cancel-in-progress"] is True
assert staging["permissions"] == {"actions": "read", "pull-requests": "read"}
assert "pull_request_target" in staging_events
assert "workflow_run" not in staging_events
assert staging_events["pull_request_target"]["branches"] == ["main"]
assert set(staging_events["pull_request_target"]["types"]) == {"opened", "synchronize", "reopened", "ready_for_review"}
assert staging["concurrency"]["cancel-in-progress"] is False
staging_steps = staging["jobs"]["validate-sign-and-distribute"]["steps"]
assert any(step.get("name") == "Install and verify pinned Firebase CLI" for step in staging_steps)
assert any(step.get("name") == "Distribute signed staging APK" for step in staging_steps)
assert production["permissions"] == {"contents": "read"}
assert "push" in production_events and "workflow_dispatch" in production_events
assert production_events["push"]["branches"] == ["main"]
assert production_events["workflow_dispatch"] is None
assert production["jobs"]["production-quality-gate"]["environment"]["name"] == "production"
assert set(production["jobs"]["production-release"]["needs"]) == {"production-quality-gate", "staging-ui-tests"}
ui_job = production["jobs"]["staging-ui-tests"]
assert ui_job["continue-on-error"] is True
assert ui_job["environment"]["name"] == "staging"
assert ui_job["env"]["SHARING_TERMS_URL"]
assert ui_job["env"]["SHARING_PRIVACY_URL"]
assert ui_job["env"]["SHARING_LINK_BASE_URL"]
restore_staging = next(step for step in ui_job["steps"] if step.get("name") == "Restore staging Firebase configuration without logging it")
assert restore_staging["env"]["STAGING_GOOGLE_SERVICES_JSON_BASE64"] == "${{ vars.STAGING_GOOGLE_SERVICES_JSON_BASE64 }}"
for required_job in ("production-quality-gate", "production-release"):
    assert "continue-on-error" not in production["jobs"][required_job]
play_inputs = play_events["workflow_dispatch"]["inputs"]
assert play_inputs["quality_gate_run_id"]["required"] is True
assert play_inputs["expected_version_code"]["required"] is True
assert play["permissions"] == {"actions": "read", "contents": "read"}
assert list(play_events) == ["workflow_dispatch"]
assert play["jobs"]["verify-and-upload"]["environment"]["name"] == "production"
assert play["concurrency"]["cancel-in-progress"] is False
print("Workflow documentation contract passed")
PY

echo "GitHub documentation and Dependabot configuration tests passed"
