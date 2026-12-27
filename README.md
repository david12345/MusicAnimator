# Music Animator

App Android que segue o som do que está a tocar no telemóvel (Spotify, YouTube, etc.) e mostra
uma animação ou uma sequência de fotos da galeria ao ritmo da música.

Requer Android 10 ou superior.

## Instalar

Página da app: <https://david12345.github.io/MusicAnimator/>

Descarrega [dist/MusicAnimator.apk](dist/MusicAnimator.apk), abre-o no telemóvel e
permite a instalação de apps desconhecidas.

## Utilização

1. Põe música a tocar noutra app e abre o Music Animator.
2. Autoriza o áudio. O Android chama-lhe permissão de microfone, mesmo para ler o som do telemóvel.
3. Toca no ecrã para mostrar os controlos, ou desliza para o lado para mudar de animação.

Animações: MilkDrop, AVS, Círculo, Barras, Ondas, Partículas e Fotos.

**Fotos**: em «Configurar fotos» escolhe-se o efeito (fade in/out, fundir, zoom in, zoom out, os dois
alternados ou aleatório), quando troca a foto (na batida ou a cada 5 s a 1 min), a duração da
transição e se aparecem as barras do som. As fotos não abanam com a música.

**MilkDrop** são os efeitos clássicos do Winamp: presets originais da comunidade, desenhados pelo
[Butterchurn](https://github.com/jberg/butterchurn) (licença MIT).

No MilkDrop e no AVS, «Aleatório» vai mudando de efeito sem repetir até passarem todos; tocar outra vez
fica no efeito atual. Em «Configurar» escolhe-se a ordem (aleatório, por ordem ou não mudar), o tempo de
cada efeito (na batida, a cada 18 a 35 segundos, ou de 10 s a 5 min) e, no MilkDrop, a transição. Um
efeito escolhido na «Galeria» fica no ecrã até voltares a ligar «Aleatório». Cada visualizador guarda as
suas opções.

**AVS** é o outro visualizador do Winamp (Advanced Visualization Studio), com 35 presets originais.
O motor em `app/src/main/assets/avs/avs.js` foi escrito para esta app a partir do código que a
Nullsoft publicou em 2005 (licença BSD, incluída em `LICENSE-avs.txt`) e só tem os efeitos que esses
presets usam. O plugin FyrewurX nunca teve código publicado, por isso o fogo de artifício é uma
recriação. Os presets são convertidos com `tools/convert_avs.py`.

## Origens do som

| Origem | Como funciona | Limitações |
| --- | --- | --- |
| Som do telemóvel | `Visualizer` na mistura de saída | Alguns telemóveis não o permitem ou devolvem silêncio |
| Captura de apps | `AudioPlaybackCapture`, com a autorização de captura de ecrã | Cada app pode bloquear a captura; nesse caso chega silêncio |
| Microfone | Ouve o som da coluna | Não funciona com auscultadores e apanha ruído ambiente |

O som é analisado em memória. A app não grava nada e não tem permissão de Internet.

## Compilar

Precisa de JDK 17+ e do Android SDK 36.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest lintDebug
```

### Versão assinada

Copia `musicanimator.jks` e `keystore.properties` para a raiz do projeto (o git ignora-os) e corre
`./gradlew assembleRelease`. Sem estes ficheiros, o APK de release sai sem assinatura.

Para publicar: sobe `versionCode` e `versionName` em `app/build.gradle.kts`, junta a versão à lista de
`docs/index.html` e corre `tools/release.sh`, que atualiza o APK em `dist/` e a página em `docs/`.
O `index.html` da raiz só encaminha para `docs/`, porque o GitHub Pages publica a raiz do repositório.

Se mudarem os presets, `node tools/make_thumbs.js milkdrop` (ou `avs`) refaz as miniaturas da galeria.

## Código

- `audio/` – origens do som, FFT, deteção de batida (`AudioAnalyzer`) e serviço de captura
- `render/` – `MusicView` e as cenas; uma animação nova é uma classe `Scene` registada na `MainActivity`
- `PhotoLibrary` – fotos escolhidas e carregamento em segundo plano
- `.claude/skills/ui-ux-pro-max` – skill de design usado na página, cópia de
  [ui-ux-pro-max-skill](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) (licença MIT); não faz parte da app
