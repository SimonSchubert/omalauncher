#!/usr/bin/env bash
set -euo pipefail

usage() {
    cat >&2 <<'EOF'
Reads crashes and ANRs of the Play build from Play Console's Android vitals
(Play Developer Reporting API), with the service account fastlane uses.

  scripts/play-crashes.sh issues [days, default 30] [CRASH|APPLICATION_NOT_RESPONDING|all, default all]
      one JSON object per line, most reports first, each with its triage from
      docs/crashes.tsv: new (no row), back (reports from a version newer than
      the row covers) or known, and the row's status and note
  scripts/play-crashes.sh todo [days, default 30]
      only the issues that are new or back
  scripts/play-crashes.sh reports <issue id> [count, default 5] [days, default 30]
      the newest reports of one issue: device, Android version, versionCode,
      the git revision it was built from, and the stack trace

Needs curl, jq, openssl and fastlane/play-store-key.json (PLAY_KEY to use another).
Its service account needs "View app information" in Play Console.
EOF
    exit 2
}

root=$(cd "$(dirname "$0")/.." && pwd)
key=${PLAY_KEY:-$root/fastlane/play-store-key.json}
triage_file=$root/docs/crashes.tsv
app=dev.omalauncher
api=https://playdeveloperreporting.googleapis.com/v1beta1/apps/$app

[ -f "$key" ] || { echo "No service account key at $key (see docs/RELEASING.md)" >&2; exit 1; }

b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }

token() {
    local now header claims signature
    now=$(date +%s)
    header=$(printf '{"alg":"RS256","typ":"JWT"}' | b64url)
    claims=$(jq -nc --arg iss "$(jq -r .client_email "$key")" --argjson now "$now" \
        '{iss: $iss, scope: "https://www.googleapis.com/auth/playdeveloperreporting",
          aud: "https://oauth2.googleapis.com/token", iat: $now, exp: ($now + 3600)}' | b64url)
    signature=$(printf '%s.%s' "$header" "$claims" | openssl dgst -sha256 -sign <(jq -r .private_key "$key") | b64url)
    curl -sf https://oauth2.googleapis.com/token \
        --data-urlencode grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer \
        --data-urlencode "assertion=$header.$claims.$signature" | jq -er .access_token
}

interval_args() {
    local days=$1 y m d
    read -r y m d < <(date -u -d "-$days days" '+%Y %-m %-d')
    printf '%s\n' "interval.startTime.year=$y" "interval.startTime.month=$m" "interval.startTime.day=$d"
    read -r y m d < <(date -u '+%Y %-m %-d')
    printf '%s\n' "interval.endTime.year=$y" "interval.endTime.month=$m" "interval.endTime.day=$d"
}

search() {
    local path=$1 field=$2 limit=$3 page='' response items seen=0
    shift 3
    local args=()
    for a in "$@"; do args+=(--data-urlencode "$a"); done
    while :; do
        response=$(curl -sS -G -H "Authorization: Bearer $access" "$api/$path" "${args[@]}" \
            ${page:+--data-urlencode "pageToken=$page"})
        if jq -e .error >/dev/null <<<"$response"; then
            jq -r '.error | "Play Developer Reporting API: \(.status): \(.message)"' <<<"$response" >&2
            exit 1
        fi
        items=$(jq -c ".${field}[]?" <<<"$response")
        [ -z "$items" ] || { printf '%s\n' "$items"; seen=$((seen + $(wc -l <<<"$items"))); }
        page=$(jq -r '.nextPageToken // empty' <<<"$response")
        [ -n "$page" ] && { [ "$limit" = 0 ] || [ "$seen" -lt "$limit" ]; } || break
    done
}

with_triage() {
    jq -c --rawfile rows "$triage_file" '
        ($rows | split("\n") | .[1:] | map(select(length > 0) | split("\t")
            | {key: .[0], value: {status: .[1], version: (.[2] | tonumber), note: .[3]}}) | from_entries) as $known
        | $known[.id] as $row
        | if $row == null then . + {triage: "new"}
          else . + {triage: (if .lastVersionCode > $row.version
                                 or ($row.status == "fixed-in" and .lastVersionCode == $row.version)
                             then "back" else "known" end),
                    status: $row.status, note: $row.note}
          end'
}

cmd=${1:-}
case $cmd in
todo)
    "$0" issues "${2:-30}" | jq -c 'select(.triage != "known")'
    ;;
issues)
    days=${2:-30}
    type=${3:-all}
    access=$(token)
    mapfile -t interval < <(interval_args "$days")
    filter=()
    [ "$type" = all ] || filter=("filter=errorIssueType = $type")
    search errorIssues:search errorIssues 0 pageSize=50 "${interval[@]}" "${filter[@]}" |
        jq -c '{id: (.name | split("/") | last), type, location, cause,
                reports: (.errorReportCount | tonumber), users: (.distinctUsers | tonumber),
                firstVersionCode: (.firstAppVersion.versionCode | tonumber),
                lastVersionCode: (.lastAppVersion.versionCode | tonumber),
                firstApi: .firstOsVersion.apiLevel, lastApi: .lastOsVersion.apiLevel,
                lastSeen: .lastErrorReportTime, url: .issueUri}' |
        jq -sc 'sort_by(-.reports)[]' | with_triage
    ;;
reports)
    [ -n "${2:-}" ] || usage
    id=$2
    count=${3:-5}
    days=${4:-30}
    access=$(token)
    mapfile -t interval < <(interval_args "$days")
    search errorReports:search errorReports "$count" "filter=errorIssueId = $id" "pageSize=$count" "${interval[@]}" |
        jq -sr --argjson n "$count" '.[:$n][] | "=== \(.eventTime)  \(.deviceModel.marketingName // .deviceModel.deviceId.buildDevice)  API \(.osVersion.apiLevel)  versionCode \(.appVersion.versionCode)  revision \(.vcsInformation // "" | capture("revision: \"(?<r>[0-9a-f]+)\"").r // "unknown")\n\(.reportText)\n"'
    ;;
*)
    usage
    ;;
esac
