#!/usr/bin/env bash
# Regression test for the command-line tools checksum gate in scripts/setup-android-env.sh.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
script="$here/../setup-android-env.sh"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
printf 'payload' > "$tmp/z"
sha1="$(sha1sum "$tmp/z" | cut -d' ' -f1)"
sha256="$(sha256sum "$tmp/z" | cut -d' ' -f1)"

# The function alone, so the installer's side effects do not run.
sed -n '/^verify_cmdline_tools_zip()/,/^}/p' "$script" > "$tmp/fn.sh"
[ -s "$tmp/fn.sh" ] || { echo "verify_cmdline_tools_zip not found" >&2; exit 1; }

check() { # want SHA1 SHA256
    local rc=0
    ( CMDLINE_TOOLS_SHA1="$2" CMDLINE_TOOLS_SHA256="$3"; . "$tmp/fn.sh"; verify_cmdline_tools_zip "$tmp/z" ) || rc=$?
    [ "$rc" = "$1" ] || { echo "want rc=$1 got $rc (sha1='$2' sha256='$3')" >&2; exit 1; }
}
check 0 "$sha1" ""
check 1 "deadbeef" ""
check 0 "" "$sha256"
check 1 "" "deadbeef"
check 1 "$sha1" "deadbeef"   # SHA-256, when given, is used in preference
check 2 "" ""

# The default build stays pinned to the checksum Google lists for it.
grep -q 'CMDLINE_TOOLS_BUILD" = "13114758"' "$script"
grep -q '5fdcc763663eefb86a5b8879697aa6088b041e70' "$script"
echo "setup-android checksum test passed"
