#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DOC="$ROOT/.github/README.md"
DEPENDABOT="$ROOT/.github/dependabot.yml"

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
    if grep -Eiq "$pattern" "$file"; then
        echo "unexpected '$pattern' in $file" >&2
        exit 1
    fi
}

test -f "$DOC"
test -f "$DEPENDABOT"
assert_contains "$DOC" 'android-production\.yml'
assert_contains "$DOC" 'android-play-internal\.yml'
assert_contains "$DOC" 'workflow_dispatch'
assert_contains "$DOC" 'contents: read'
assert_contains "$DOC" 'actions: read'
assert_contains "$DOC" 'production'
assert_contains "$DOC" 'API 31'
assert_contains "$DOC" 'API 36'
assert_contains "$DOC" '14日'
assert_contains "$DOC" '90日'
assert_contains "$DOC" 'PRODUCTION_API_BASE_URL'
assert_contains "$DOC" 'FIREBASE_APP_ID_PRODUCTION'
assert_contains "$DOC" 'PRODUCTION_GOOGLE_SERVICES_JSON_BASE64'
assert_contains "$DOC" 'PLAY_SERVICE_ACCOUNT_JSON'
assert_contains "$DOC" 'firebase --version'
assert_contains "$DOC" 'checksum'
assert_contains "$DOC" 'npm pack --ignore-scripts'
assert_contains "$DOC" 'sha256sum --check --status'
assert_contains "$DOC" 'npm install --prefix'
assert_contains "$DOC" 'versionName'
assert_contains "$DOC" 'versionCode'
assert_contains "$DOC" '1\.4\.27'
assert_contains "$DOC" 'versionName は `1\.4\.27`、versionCode は `27`'
assert_contains "$DOC" '0\.1'
assert_contains "$DOC" 'versionName `0\.1`、versionCode `1`'
assert_contains "$DOC" 'localVersionCode'
assert_contains "$DOC" 'STAGING_API_BASE_URL'
assert_contains "$DOC" 'local\.properties'
assert_contains "$DOC" 'stagingApiBaseUrl'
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
assert_contains "$DOC" 'Firebase 障害'
assert_contains "$DOC" 'Play 障害'
assert_contains "$DOC" '漏えい'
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

python3 - "$ROOT/.github/workflows/android-production.yml" "$ROOT/.github/workflows/android-play-internal.yml" "$DOC" <<'PY'
import sys
from pathlib import Path
import yaml

production = yaml.safe_load(Path(sys.argv[1]).read_text())
play = yaml.safe_load(Path(sys.argv[2]).read_text())
doc_lines = Path(sys.argv[3]).read_text().splitlines()
play_rows = [line for line in doc_lines if "`android-play-internal.yml`" in line]
assert len(play_rows) == 1
assert "`actions: read`" in play_rows[0]
assert "`contents: read`" in play_rows[0]

def events(document):
    # PyYAML 5.x follows YAML 1.1 and parses the unquoted workflow key `on` as True.
    return document.get("on", document.get(True))

production_events = events(production)
play_events = events(play)
assert production["permissions"] == {"contents": "read"}
assert "push" in production_events and "workflow_dispatch" in production_events
assert production_events["push"]["branches"] == ["main"]
assert production["jobs"]["production-quality-gate"]["environment"]["name"] == "production"
assert play["permissions"] == {"actions": "read", "contents": "read"}
assert list(play_events) == ["workflow_dispatch"]
assert play["jobs"]["verify-and-upload"]["environment"]["name"] == "production"
assert play["concurrency"]["cancel-in-progress"] is False
print("Workflow documentation contract passed")
PY

echo "GitHub documentation and Dependabot configuration tests passed"
