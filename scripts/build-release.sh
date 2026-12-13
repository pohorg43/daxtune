#!/bin/sh
set -eu
cd "$(dirname "$0")/.."

if [ -n "${JAVA_HOME:-}" ]; then
    set -- "-Dorg.gradle.java.home=$JAVA_HOME" "$@"
fi

if [ "${ONLINE:-0}" = "1" ]; then
    exec ./gradlew "$@" :app:assembleRelease --daemon
else
    exec ./gradlew "$@" :app:assembleRelease --daemon --offline
fi
