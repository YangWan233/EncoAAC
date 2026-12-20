#!/usr/bin/env bash
# Run the one-time setup helper via an already-authorized ADB connection.
set -euo pipefail
cd "$(dirname "$0")"

usage() {
    echo 'Usage: ./tools/sbc.sh ADB_SERIAL HEADSET_MAC [status|sbc|optional|default]' >&2
    exit 2
}
[[ $# == 2 || $# == 3 ]] || usage
serial=$1
[[ -n "$serial" && "$2" =~ ^([[:xdigit:]]{2}:){5}[[:xdigit:]]{2}$ ]] || usage
mac="$(printf '%s' "$2" | tr '[:lower:]' '[:upper:]')"
mode=${3:-status}
case "$mode" in status|sbc|optional|default) ;; *) usage ;; esac

sdk=${ANDROID_HOME:-"$HOME/Android/Sdk"}
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$sdk/platform-tools:$PATH"
library="$sdk/platforms/android-37.0/android.jar"
d8="$sdk/build-tools/36.0.0/d8"
if [[ ! -r "$library" || ! -x "$d8" ]]; then
    echo 'Set ANDROID_HOME to the SDK containing Platform 37.0 and Build Tools 36.0.0.' >&2
    exit 1
fi
target() { adb -s "$serial" "$@"; }
work=$(mktemp -d)
remote=
cleanup() {
    if [[ "$remote" =~ ^/data/local/tmp/enco-pref\.[a-zA-Z0-9]+$ ]]; then
        target shell "rm -f '$remote/pref.jar' && rmdir '$remote'" || true
    fi
    rm -rf "$work"
}
trap cleanup EXIT
javac --release 11 -cp "$library" -d "$work" SbcPreference.java
"$d8" --min-api 35 --lib "$library" --output "$work/pref.jar" "$work"/*.class
remote=$(target shell 'mktemp -d /data/local/tmp/enco-pref.XXXXXXXX' | tr -d '\r')
[[ "$remote" =~ ^/data/local/tmp/enco-pref\.[a-zA-Z0-9]+$ ]] || exit 1
target push "$work/pref.jar" "$remote/pref.jar"
target shell "chmod 444 '$remote/pref.jar' && CLASSPATH='$remote/pref.jar' app_process /system/bin SbcPreference '$mac' '$mode'"
