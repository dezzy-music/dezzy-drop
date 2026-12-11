#!/bin/sh
set -eu

repo_root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
if [ -z "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" ] && [ -r "$repo_root/local.properties" ]; then
    ANDROID_HOME=$(sed -n 's/^sdk\.dir[[:space:]]*=[[:space:]]*//p' "$repo_root/local.properties" | sed -n '1{s/\r$//;s/\\\([\\: ]\)/\1/g;p;}')
    if [ -n "$ANDROID_HOME" ]; then
        export ANDROID_HOME
    fi
fi
cd "$repo_root/modules/cloudstream"
exec sh ./gradlew :library:publishAllPublicationsToDezzyRepository \
    :shared:publishAllPublicationsToDezzyRepository \
    :app:publishAllPublicationsToDezzyRepository "$@"
