#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

find_jdk25() {
  if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]]; then
    if "$JAVA_HOME/bin/java" -version 2>&1 | grep -q 'version "25'; then
      echo "$JAVA_HOME"
      return 0
    fi
  fi
  local candidates=(
    "$HOME"/.jdks/*25*
    "$HOME"/.sdkman/candidates/java/25*
    "/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home"
    "/opt/homebrew/opt/openjdk@25"
    /Library/Java/JavaVirtualMachines/*25*/Contents/Home
    /usr/lib/jvm/*25*
  )
  for d in "${candidates[@]}"; do
    if [[ -x "$d/bin/java" ]]; then
      echo "$d"
      return 0
    fi
  done
  return 1
}

JDK25="$(find_jdk25 || true)"
if [[ -z "$JDK25" ]]; then
  echo "[WorkutaDLC] JDK 25 not found. Please install JDK 25 or set JAVA_HOME." >&2
  exit 1
fi

export JAVA_HOME="$JDK25"
export PATH="$JAVA_HOME/bin:$PATH"
echo "[WorkutaDLC] Using JDK: $JAVA_HOME"
echo "[WorkutaDLC] Building mod..."
chmod +x ./gradlew
./gradlew build "$@"
echo "[WorkutaDLC] Build succeeded! Output JAR is in \"$(pwd)/build/libs/WorkutaDLC.jar\""
