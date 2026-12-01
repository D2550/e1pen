#!/usr/bin/env bash
# 一键构建 debug APK（本地 / Codespace 通用）
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f local.properties ] && [ -n "${ANDROID_SDK_ROOT:-}" ]; then
  echo "sdk.dir=$ANDROID_SDK_ROOT" > local.properties
fi

if [ -f gradle/wrapper/gradle-wrapper.jar ]; then
  ./gradlew :app:assembleDebug "$@"
elif command -v gradle >/dev/null 2>&1; then
  gradle :app:assembleDebug "$@"
else
  echo "需要 gradle（或已生成的 gradlew）。在 Codespace 里会由 .devcontainer/setup.sh 自动安装。" >&2
  exit 1
fi

echo ">> APK: app/build/outputs/apk/debug/app-debug.apk"
