#!/bin/sh
set -eu
repo=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
if [ -d "$repo/.toolchain/android" ]; then
    export ANDROID_HOME="$repo/.toolchain/android"
fi
if [ -x "$repo/.toolchain/jdk/bin/java" ]; then
    export JAVA_HOME="$repo/.toolchain/jdk"
fi
export ANDROID_USER_HOME="${ANDROID_USER_HOME:-$repo/.android-local}"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-$repo/.gradle-user}"
java=java
if [ -n "${JAVA_HOME:-}" ]; then java="$JAVA_HOME/bin/java"; fi
exec "$java" -classpath "$repo/gradle/wrapper/gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain "$@"
