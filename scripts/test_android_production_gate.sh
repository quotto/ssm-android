#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORKFLOW="$ROOT/.github/workflows/android-production.yml"
GRADLE="$ROOT/app/build.gradle.kts"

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

assert_contains "$WORKFLOW" 'push:'
assert_contains "$WORKFLOW" 'branches:'
assert_contains "$WORKFLOW" 'main'
assert_contains "$WORKFLOW" 'cancel-in-progress: false'
assert_contains "$WORKFLOW" '^  workflow_dispatch:$'
assert_not_contains "$WORKFLOW" 'allow_ui_test_failure'
assert_contains "$WORKFLOW" 'continue-on-error: true'
assert_not_contains "$WORKFLOW" 'UI_TEST_FAILURE_OVERRIDE_ENABLED'
assert_not_contains "$WORKFLOW" 'ui_test_failure_override_enabled'
assert_contains "$WORKFLOW" 'PRODUCTION_API_BASE_URL'
assert_contains "$WORKFLOW" 'FIREBASE_APP_ID_PRODUCTION'
assert_contains "$WORKFLOW" 'PRODUCTION_GOOGLE_SERVICES_JSON_BASE64'
assert_contains "$WORKFLOW" 'android-actions/setup-android@40fd30fb8d7440372e1316f5d1809ec01dcd3699'
assert_contains "$WORKFLOW" "packages: ''"
assert_contains "$WORKFLOW" 'PIPESTATUS\[1\]'
assert_contains "$WORKFLOW" 'sdkmanager_status'
assert_contains "$WORKFLOW" 'set \+e'
assert_contains "$WORKFLOW" 'test "\$sdkmanager_status" -eq 0'
assert_contains "$WORKFLOW" 'test -c /dev/kvm'
assert_contains "$WORKFLOW" 'sudo chmod 666 /dev/kvm'
assert_contains "$WORKFLOW" '"\$ANDROID_HOME/emulator/emulator" -accel-check'
assert_contains "$WORKFLOW" 'Free disk space for Gradle Managed Devices'
assert_contains "$WORKFLOW" 'sudo rm -rf --'
assert_contains "$WORKFLOW" '/usr/share/dotnet'
assert_contains "$WORKFLOW" '/opt/ghc'
assert_contains "$WORKFLOW" '/usr/local/.ghcup'
assert_contains "$WORKFLOW" '"\$ANDROID_HOME/ndk"'
assert_contains "$WORKFLOW" '"\$ANDROID_HOME/cmake"'
assert_contains "$WORKFLOW" 'available_kib=.*df --output=avail'
assert_contains "$WORKFLOW" 'minimum_available_kib=18874368'
assert_contains "$WORKFLOW" 'mobilesdk_app_id'
assert_contains "$WORKFLOW" 'parsed.username is not None'
assert_contains "$WORKFLOW" 'parsed.password is not None'
assert_contains "$WORKFLOW" 'pixelApi31ProductionDebugAndroidTest'
assert_contains "$WORKFLOW" 'pixelApi36ProductionDebugAndroidTest'
assert_contains "$WORKFLOW" 'swiftshader_indirect'
assert_contains "$WORKFLOW" 'production-ui-tests:'
assert_contains "$WORKFLOW" 'fail-fast: false'
assert_contains "$WORKFLOW" 'matrix.gradle-task.*--info'
assert_contains "$WORKFLOW" 'production-release:'
assert_contains "$WORKFLOW" 'bundleProductionRelease'
assert_contains "$WORKFLOW" 'retention-days: 14'
assert_contains "$WORKFLOW" 'if: failure\(\)'
assert_contains "$WORKFLOW" 'Record non-blocking UI test failure'
assert_contains "$WORKFLOW" 'echo "::warning::API'
assert_not_contains "$WORKFLOW" 'manual recovery override'
assert_contains "$WORKFLOW" 'jarsigner -verify'
assert_not_contains "$WORKFLOW" 'jarsigner -verify -strict'
assert_contains "$WORKFLOW" 'production-release.metadata.json'
assert_contains "$WORKFLOW" '"run_number": int'
assert_contains "$GRADLE" 'create\("pixelApi31"\)'
assert_contains "$GRADLE" 'apiLevel = 31'
assert_contains "$GRADLE" 'create\("pixelApi36"\)'
assert_contains "$GRADLE" 'apiLevel = 36'
test "$(grep -c 'testedAbi = "x86_64"' "$GRADLE")" = "2"
assert_contains "$GRADLE" 'create\("production"\)'
assert_contains "$GRADLE" 'productionGate'
assert_contains "$ROOT/buildSrc/src/main/kotlin/BuildConfiguration.kt" 'uri.userInfo == null'

secret_env_count="$(grep -c 'PRODUCTION_GOOGLE_SERVICES_JSON_BASE64:.*secrets\.' "$WORKFLOW")"
test "$secret_env_count" = "3"
restore_line="$(grep -n 'Restore production Firebase configuration' "$WORKFLOW" | head -n 1 | cut -d: -f1)"
secret_line="$(grep -n 'PRODUCTION_GOOGLE_SERVICES_JSON_BASE64:.*secrets\.' "$WORKFLOW" | head -n 1 | cut -d: -f1)"
test "$secret_line" -gt "$restore_line"

android_setup_line="$(grep -n 'android-actions/setup-android@40fd30fb8d7440372e1316f5d1809ec01dcd3699' "$WORKFLOW" | head -n 1 | cut -d: -f1)"
sdkmanager_line="$(grep -n 'yes | sdkmanager --licenses' "$WORKFLOW" | cut -d: -f1)"
test "$android_setup_line" -lt "$sdkmanager_line"

disk_cleanup_line="$(grep -n 'Free disk space for Gradle Managed Devices' "$WORKFLOW" | head -n 1 | cut -d: -f1)"
disk_check_line="$(grep -n 'minimum_available_kib=18874368' "$WORKFLOW" | cut -d: -f1)"
test "$android_setup_line" -lt "$disk_cleanup_line"
test "$disk_cleanup_line" -lt "$sdkmanager_line"
test "$sdkmanager_line" -lt "$disk_check_line"

kvm_check_line="$(grep -n 'test -c /dev/kvm' "$WORKFLOW" | cut -d: -f1)"
first_gmd_line="$(grep -n 'matrix.gradle-task.*--info' "$WORKFLOW" | cut -d: -f1)"
test "$kvm_check_line" -lt "$first_gmd_line"

if grep -ERq 'uses: [^[:space:]]+@v[0-9]+' "$ROOT/.github/workflows"; then
    echo "GitHub Actions must be pinned to commit SHAs" >&2
    exit 1
fi

echo "Android production gate configuration tests passed"
