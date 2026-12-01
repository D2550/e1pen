#!/usr/bin/env bash
# Codespace 首次创建时执行：装 Android SDK 34 + Gradle 8.9，生成 gradlew 并构建 debug APK
set -euo pipefail

export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/android-sdk}"
GRADLE_VERSION=8.9

if ! command -v unzip >/dev/null 2>&1; then
  echo ">> install unzip"
  sudo apt-get update -qq && sudo apt-get install -y -qq unzip >/dev/null
fi

if [ ! -x "$ANDROID_SDK_ROOT/cmdline-tools/latest/bin/sdkmanager" ]; then
  echo ">> install Android cmdline-tools"
  mkdir -p "$ANDROID_SDK_ROOT/cmdline-tools"
  curl -fsSL -o /tmp/clt.zip \
    https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip
  unzip -q /tmp/clt.zip -d "$ANDROID_SDK_ROOT/cmdline-tools"
  mv "$ANDROID_SDK_ROOT/cmdline-tools/cmdline-tools" "$ANDROID_SDK_ROOT/cmdline-tools/latest"
fi

SDK="$ANDROID_SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
echo ">> accept licenses"
yes | "$SDK" --licenses >/dev/null 2>&1 || true
echo ">> install platform 34 / build-tools"
"$SDK" --install "platforms;android-34" "build-tools;34.0.0" "platform-tools" >/dev/null

echo "sdk.dir=$ANDROID_SDK_ROOT" > local.properties

if ! command -v gradle >/dev/null 2>&1; then
  echo ">> install gradle $GRADLE_VERSION"
  curl -fsSL -o /tmp/gradle.zip \
    "https://services.gradle.org/distributions/gradle-${GRADLE_VERSION}-bin.zip"
  sudo unzip -q /tmp/gradle.zip -d /opt
  echo 'export PATH=/opt/gradle-8.9/bin:$PATH' >> "$HOME/.bashrc"
  export PATH="/opt/gradle-8.9/bin:$PATH"
fi

cd "$(dirname "$0")/.."

if [ -f gradle/wrapper/gradle-wrapper.jar ]; then
  echo ">> build (wrapper)"
  ./gradlew :app:assembleDebug
else
  echo ">> generate wrapper then build"
  gradle wrapper --gradle-version "$GRADLE_VERSION"
  chmod +x gradlew
  ./gradlew :app:assembleDebug
fi

echo ">> APK: app/build/outputs/apk/debug/app-debug.apk"
