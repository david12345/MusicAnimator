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
sed -i -E \
  -e "s#(<[^>]* data-version>)[^<]*#\1$version#g" \
  -e "s#(<[^>]* data-date>)[^<]*#\1$(date +%d/%m/%Y)#" \
  -e "s#(<[^>]* data-size>)[^<]*#\1$size MB#" docs/index.html
grep -q "<dt>$version</dt>" docs/index.html || echo "Aviso: falta a versão $version na lista de docs/index.html" >&2
echo "Versão $version pronta: dist/MusicAnimator.apk e docs/"
