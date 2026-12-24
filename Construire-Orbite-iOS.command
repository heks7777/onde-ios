#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
if [[ "$(uname -s)" != Darwin ]] || ! command -v xcodebuild >/dev/null; then
  echo "La création de l’IPA nécessite macOS et Xcode."
  exit 1
fi
if [[ -z "${JAVA_HOME:-}" ]]; then export JAVA_HOME="$(/usr/libexec/java_home -v 25)"; fi
export CONFIGURATION=Release
chmod +x gradlew scripts/build_ios.sh
python3 scripts/test_build_ios.py
./gradlew --no-scan :shared:linkReleaseFrameworkIosArm64 --no-configuration-cache
./scripts/build_ios.sh --ipa
cp dist/Metrolist.ipa dist/Onde-Orbite.ipa
unzip -tq dist/Onde-Orbite.ipa
unzip -Z1 dist/Onde-Orbite.ipa | grep 'drawable/orbite_gims.png$'
if [[ -z "${CI:-}" ]]; then open -R dist/Onde-Orbite.ipa; fi
