// Mostra os presets AVS ao som analisado pela app.
// A ponte "Android" é a classe WinampView.Bridge.
(function () {
  'use strict';

  // Os presets são de uma época de ecrãs pequenos e contam o tempo em fotogramas.
  const FRAME_MS = 1000 / 30;
  const canvas = document.getElementById('canvas');
  const context = canvas.getContext('2d', { alpha: false });
  const pcm = new Uint8Array(1024);
  let pixels = 130000;
  let avs;
  let image;
  let rgba;

  function resize() {
    const ratio = Math.sqrt(pixels / Math.max(1, window.innerWidth * window.innerHeight));
    const w = Math.max(64, Math.round((window.innerWidth * ratio) / 4) * 4);
    const h = Math.max(64, Math.round((window.innerHeight * ratio) / 2) * 2);
    canvas.width = w;
    canvas.height = h;
    image = context.createImageData(w, h);
    rgba = new Uint32Array(image.data.buffer);
    if (avs) avs.resize(w, h); else avs = new Avs(w, h);
  }

  try {
    resize();
    const byName = new Map(AVS_PRESETS.map((p) => [p.name, p]));
    const sequence = createSequence([...byName.keys()], (name) => avs.load(byName.get(name)));
    const pace = createPace(FRAME_MS * 1.6, () => {
      if (pixels > 45000) {
        pixels *= 0.7;
        resize();
      }
    });

    let due = 0;
    let beat = false;
    const draw = (now) => {
      requestAnimationFrame(draw);
      beat = sequence.tick(now) || beat;
      if (now < due - 4) return;
      due = Math.max(due + FRAME_MS, now);
      pace(now);
      readSamples(pcm);
      avs.render(pcm, beat, now);
      beat = false;
      avs.copyTo(rgba);
      context.putImageData(image, 0, 0);
    };
    sequence.next(true);
    window.addEventListener('resize', resize);
    requestAnimationFrame(draw);
  } catch (e) {
    console.error(e);
    Android.onError(String(e));
  }
})();
