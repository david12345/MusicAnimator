// Liga o Butterchurn (MilkDrop em WebGL 2) ao som analisado pela app.
// A ponte "Android" é a classe WinampView.Bridge.
(function () {
  'use strict';

  const MAX_PIXELS = 1000000;
  const lib = (x) => x.default || x;
  const canvas = document.getElementById('canvas');
  const pcm = new Uint8Array(1024);
  let visualizer;
  let scale = 1;

  function resize() {
    const w = Math.max(1, window.innerWidth);
    const h = Math.max(1, window.innerHeight);
    const ratio = Math.min(window.devicePixelRatio || 1, Math.sqrt(MAX_PIXELS / (w * h))) * scale;
    canvas.width = Math.round(w * ratio);
    canvas.height = Math.round(h * ratio);
    if (visualizer) visualizer.setRendererSize(canvas.width, canvas.height);
  }

  try {
    const presets = Object.assign(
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

    const sequence = createSequence(Object.keys(presets), (name, { first, automatic }) =>
      visualizer.loadPreset(presets[name], first ? 0 : automatic ? 2.7 : 1));
    const pace = createPace(30, () => {
      if (scale > 0.45) {
        scale *= 0.75;
        resize();
      }
    });

    const draw = (now) => {
      requestAnimationFrame(draw);
      pace(now);
      sequence.tick(now);
      readSamples(pcm);
      visualizer.render({
        audioLevels: { timeByteArray: pcm, timeByteArrayL: pcm, timeByteArrayR: pcm },
      });
    };
    sequence.next(true);
    window.addEventListener('resize', resize);
    requestAnimationFrame(draw);
  } catch (e) {
    console.error(e);
    Android.onError(String(e));
  }
})();
