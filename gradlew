#!/bin/sh
set -eu
project_dir=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
cd "$project_dir"

if [ -n "${JAVA_HOME:-}" ]; then
    java_command="$JAVA_HOME/bin/java"
elif [ -x "$HOME/opt/android-studio/jbr/bin/java" ]; then
    java_command="$HOME/opt/android-studio/jbr/bin/java"
else
    java_command=java
fi

wrapper="$project_dir/gradle/wrapper/gradle-wrapper.jar"
"$java_command" "$project_dir/tools/PrepareGradle.java" "$wrapper"
if [ "${1:-}" = "--prepare" ]; then
    printf '%s\n' 'Gradle wrapper is ready. Open the OledDeskClock folder in Android Studio.'
    exit 0
fi
exec "$java_command" -classpath "$wrapper" org.gradle.wrapper.GradleWrapperMain "$@"
