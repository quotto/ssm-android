#!/usr/bin/env bash

# Shared, side-effect-free checks used by the manual Play distribution workflow
# and its fixture tests. The workflow owns all GitHub API calls and invokes these
# functions with the API responses it received.

require_main_ref() {
    test "${GITHUB_REF:?}" = "refs/heads/main"
}

require_expected_version_code() {
    local version_code="${1:-}"
    [[ "$version_code" =~ ^[1-9][0-9]*$ ]]
}

require_quality_gate_run_id() {
    local run_id="${1:-}"
    [[ "$run_id" =~ ^[1-9][0-9]*$ ]]
}

verify_quality_gate_source_run() {
    local source_run="$1"
    local expected_run_id="$2"
    local expected_run_number="$3"
    local expected_head_sha="$4"

    require_quality_gate_run_id "$expected_run_id"
    require_expected_version_code "$expected_run_number"
    jq -e \
        --arg expected_run_id "$expected_run_id" \
        --arg expected_run_number "$expected_run_number" \
        --arg expected_head_sha "$expected_head_sha" \
        '.name == "Android production quality gate"
         and .path == ".github/workflows/android-production.yml"
         and (.event == "push" or .event == "workflow_dispatch")
         and .head_branch == "main"
         and .status == "completed"
         and .conclusion == "success"
         and (.id | tostring) == $expected_run_id
         and .head_sha == $expected_head_sha
         and (.run_number | tostring) == $expected_run_number
         and (.run_attempt | tostring) == "1"' <<<"$source_run" > /dev/null
}

select_exact_quality_gate_artifact() {
    local artifacts="$1"
    local expected_name="$2"
    jq -r --arg expected "$expected_name" '
        [.artifacts[] | select(.name == $expected and .expired == false)]
        | if length == 1 then .[0].id else empty end
    ' <<<"$artifacts"
}

verify_aab_artifact() {
    local artifact_dir="$1"
    local repository="$2"
    local quality_gate_run_id="$3"
    local quality_gate_head_sha="$4"
    local quality_gate_run_number="$5"
    local expected_version_code="$6"
    local bundletool_jar="$7"

    require_quality_gate_run_id "$quality_gate_run_id"
    require_expected_version_code "$expected_version_code"
    require_expected_version_code "$quality_gate_run_number"
    test -d "$artifact_dir"
    test -z "$(find "$artifact_dir" -type l -print -quit)"
    test "$(find "$artifact_dir" -mindepth 1 -maxdepth 1 -type f | wc -l | tr -d '[:space:]')" = "3"

    local aab="$artifact_dir/production-release.aab"
    local metadata="$artifact_dir/production-release.metadata.json"
    local digest="$artifact_dir/production-release.aab.sha256"
    test -f "$aab" && test ! -L "$aab"
    test -f "$metadata" && test ! -L "$metadata"
    test -f "$digest" && test ! -L "$digest"
    jq -e \
        --arg repository "$repository" \
        --arg workflow "Android production quality gate" \
        --arg run_id "$quality_gate_run_id" \
        --arg commit_sha "$quality_gate_head_sha" \
        --arg expected_version "$expected_version_code" \
        --arg quality_run_number "$quality_gate_run_number" \
        '.repository == $repository
         and .workflow == $workflow
         and (.workflow_run_id | tostring) == $run_id
         and (.run_number | tostring) == $quality_run_number
         and .commit_sha == $commit_sha
         and .ref == "main"
         and .variant == "productionRelease"
         and .application_id == "com.simplesubscriptionmanager"
         and (.version_code | tostring) == $expected_version
         and (.version_code | tostring) == $quality_run_number
         and (.version_name | test("\\.[0-9]+$"))
         and .artifact == "production-release.aab"' "$metadata" > /dev/null

    local actual_sha
    actual_sha="$(sha256sum "$aab" | awk '{print $1}')"
    test "$actual_sha" = "$(jq -r '.sha256' "$metadata")"
    test "$actual_sha" = "$(tr -d '[:space:]' < "$digest")"
    unzip -tq "$aab"

    local bundle_package
    local bundle_version_code
    test -s "$bundletool_jar"
    bundle_package="$(java -jar "$bundletool_jar" dump manifest \
        --bundle="$aab" --xpath='/manifest/@package' | tr -d '\r\n')"
    bundle_version_code="$(java -jar "$bundletool_jar" dump manifest \
        --bundle="$aab" --xpath='/manifest/@android:versionCode' | tr -d '\r\n')"
    test "$bundle_package" = "com.simplesubscriptionmanager"
    test "$bundle_version_code" = "$expected_version_code"
    test "$bundle_version_code" = "$quality_gate_run_number"
}

record_duplicate_fields() {
    local record_json="$1"
    local quality_gate_run_id="$2"
    local source_commit_sha="$3"
    local version_code="$4"
    jq -r \
        --arg gate "$quality_gate_run_id" \
        --arg sha "$source_commit_sha" \
        --arg version "$version_code" '
          [
            (if .quality_gate_run_id == $gate then "quality_gate_run_id" else empty end),
            (if .source_commit_sha == $sha then "source_commit_sha" else empty end),
            (if .version_code == $version then "version_code" else empty end)
          ] | join(", ")' "$record_json"
}

verify_distribution_record_schema() {
    local record_json="$1"
    jq -e '
        (.quality_gate_run_id | type == "string" and test("^[0-9]+$"))
        and (.source_commit_sha | type == "string" and test("^[0-9a-f]{40}$"))
        and (.version_code | type == "string" and test("^[0-9]+$"))
        and (.workflow_ref == "refs/heads/main")
    ' "$record_json" > /dev/null
}

write_distribution_record() {
    local output_path="${1:?record output path is required}"
    : "${QUALITY_GATE_RUN_ID:?QUALITY_GATE_RUN_ID is required}"
    : "${QUALITY_GATE_HEAD_SHA:?QUALITY_GATE_HEAD_SHA is required}"
    : "${EXPECTED_VERSION_CODE:?EXPECTED_VERSION_CODE is required}"
    : "${GITHUB_REF:?GITHUB_REF is required}"
    : "${QUALITY_GATE_RUN_NUMBER:?QUALITY_GATE_RUN_NUMBER is required}"
    : "${GITHUB_RUN_ID:?GITHUB_RUN_ID is required}"
    require_main_ref
    require_expected_version_code "$EXPECTED_VERSION_CODE"
    jq -n \
        --arg quality_gate_run_id "$QUALITY_GATE_RUN_ID" \
        --arg source_commit_sha "$QUALITY_GATE_HEAD_SHA" \
        --arg version_code "$EXPECTED_VERSION_CODE" \
        --arg workflow_ref "$GITHUB_REF" \
        --arg source_run_number "$QUALITY_GATE_RUN_NUMBER" \
        --arg play_workflow_run_id "$GITHUB_RUN_ID" \
        '{quality_gate_run_id: $quality_gate_run_id,
          source_commit_sha: $source_commit_sha,
          version_code: $version_code,
          workflow_ref: $workflow_ref,
          source_run_number: $source_run_number,
          play_workflow_run_id: $play_workflow_run_id}' \
        > "$output_path"
}
