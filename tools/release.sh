#!/bin/sh
# Compila o APK assinado, copia-o para dist/ e atualiza a página em docs/ com a versão.
# Precisa de musicanimator.jks e keystore.properties na raiz (ver README).
set -eu
cd "$(dirname "$0")/.."
[ -f keystore.properties ] || { echo "Falta keystore.properties" >&2; exit 1; }

./gradlew testDebugUnitTest lintDebug assembleRelease
cp app/build/outputs/apk/release/app-release.apk dist/MusicAnimator.apk
cp app/src/main/assets/avs/avs.js app/src/main/assets/avs/presets.js app/src/main/assets/avs/LICENSE-avs.txt docs/demo/

version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
size=$(awk "BEGIN { printf \"%.1f\", $(wc -c < dist/MusicAnimator.apk) / 1000000 }" | tr . ,)
sed -i \
  -e "s|<b data-version>[^<]*|<b data-version>$version|" \
  -e "s|<span data-date>[^<]*|<span data-date>$(date +%d/%m/%Y)|" \
  -e "s|<span data-size>[^<]*|<span data-size>$size MB|" docs/index.html
grep -q "<dt>$version</dt>" docs/index.html || echo "Aviso: falta a versão $version na lista de docs/index.html" >&2
echo "Versão $version pronta: dist/MusicAnimator.apk e docs/"
