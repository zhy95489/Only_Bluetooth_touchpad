#!/usr/bin/env bash
# 构建 Debug APK。源码已直接包含在本仓库的 src/ 目录，无需子模块或补丁。
# 用法：./build.sh [Gradle 任务，默认 assembleDefaultDebug]
set -euo pipefail

TASK="${1:-assembleDefaultDebug}"
cd "$(dirname "$0")/src"
./gradlew "$TASK"
