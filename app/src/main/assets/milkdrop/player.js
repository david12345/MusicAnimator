// Liga o Butterchurn (MilkDrop em WebGL 2) ao som analisado pela app.
// A ponte "Android" é a classe MilkdropView.Bridge.
(function () {
  'use strict';

  const SAMPLES = 1024;
  const MIN_SECONDS = 18; // a partir daqui, muda na próxima batida
  const MAX_SECONDS = 35;
  const MAX_PIXELS = 1000000;

  const lib = (x) => x.default || x;
  const canvas = document.getElementById('canvas');
  const pcm = new Uint8Array(SAMPLES);

  let visualizer;
  let presets;
  let order = [];
  let position = -1;
  let shownAt = 0;
  let lastBeats = 0;
  let scale = 1;
  let slowFrames = 0;
  let last = 0;

  function shuffle(list) {
    for (let i = list.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [list[i], list[j]] = [list[j], list[i]];
    }
    return list;
  }

  function show(step, blendSeconds) {
    // Um preset que não compile nesta GPU não pode parar a sequência.
    for (let tries = 0; tries < order.length; tries++) {
      position = (position + step + order.length) % order.length;
      const name = order[position];
      try {
        visualizer.loadPreset(presets[name], blendSeconds);
        shownAt = performance.now();
        Android.onPreset(name);
        return;
      } catch (e) {
        console.warn('Preset ignorado: ' + name, e);
      }
    }
  }

  function resize() {
    const w = Math.max(1, window.innerWidth);
    const h = Math.max(1, window.innerHeight);
    const ratio = Math.min(window.devicePixelRatio || 1, Math.sqrt(MAX_PIXELS / (w * h))) * scale;
    canvas.width = Math.round(w * ratio);
    canvas.height = Math.round(h * ratio);
    if (visualizer) visualizer.setRendererSize(canvas.width, canvas.height);
  }

  // Em telemóveis lentos, baixa a resolução em vez de perder fluidez.
  function adapt(now) {
    const ms = now - last;
    last = now;
    if (ms > 1000) return; // esteve em pausa
    slowFrames = ms > 30 ? slowFrames + 1 : Math.max(0, slowFrames - 1);
    if (slowFrames > 60 && scale > 0.45) {
      scale *= 0.75;
      slowFrames = 0;
      resize();
    }
  }

  function draw(now) {
    requestAnimationFrame(draw);
    adapt(now);

    const wave = Android.samples();
    for (let i = 0; i < SAMPLES; i++) pcm[i] = wave.charCodeAt(i);

    const beats = Android.beats();
    const beat = beats > lastBeats;
    lastBeats = beats;
    const seconds = (now - shownAt) / 1000;
    if (seconds > MAX_SECONDS || (beat && seconds > MIN_SECONDS)) show(1, 2.7);

    visualizer.render({
      audioLevels: { timeByteArray: pcm, timeByteArrayL: pcm, timeByteArrayR: pcm },
    });
  }

  window.nextPreset = () => visualizer && show(1, 1);
  window.previousPreset = () => visualizer && show(-1, 1);

  try {
    presets = Object.assign(
      {},
      lib(window.butterchurnPresets).getPresets(),
      lib(window.butterchurnPresetsExtra).getPresets()
    );
    resize();
    visualizer = lib(window.butterchurn).createVisualizer(null, canvas, {
      width: canvas.width,
      height: canvas.height,
      pixelRatio: 1,
      textureRatio: 1,
    });
    visualizer.loadExtraImages(lib(window.butterchurnExtraImages).getImages());
    order = shuffle(Object.keys(presets));
    show(1, 0);
    window.addEventListener('resize', resize);
    requestAnimationFrame(draw);
  } catch (e) {
    console.error(e);
    Android.onError(String(e));
  }
})();
