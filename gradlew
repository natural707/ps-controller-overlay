# Minimal gradlew script wrapper for POSIX
#!/bin/sh
set -e
DIR="$(cd "$(dirname "$0")" && pwd)"
exec "$DIR/gradle/wrapper/gradle-wrapper.jar" "$@"
