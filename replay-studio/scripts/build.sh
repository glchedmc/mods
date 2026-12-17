#!/bin/bash
# Build under the shared Gradle lock (never --stop the daemon; always --no-daemon).
cd "$(dirname "$0")/.."
export JAVA_HOME=${JAVA_HOME:-/workspace/mc/jdk-25.0.5+8}
flock /workspace/mc-test.lock ./gradlew build --no-daemon "$@"
