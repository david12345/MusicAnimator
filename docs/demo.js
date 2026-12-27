// Demonstração: o motor AVS da app, com uma música simulada em vez do som do telemóvel.
(function () {
  'use strict';

  const NAMES = [ // os mais calmos
    'justin - pulsing orb of love', 'lone - Living power ball', 'justin - mirrored neatness',
    'justin - spiro', 'new taste', 'lone - Gold shower 3D (justinmod)',
  ];
  const canvas = document.getElementById('demo');
  const context = canvas.getContext('2d');
  const label = document.getElementById('demo-name');
  const image = context.createImageData(canvas.width, canvas.height);
  const rgba = new Uint32Array(image.data.buffer);
  const pcm = new Uint8Array(1024);
  const avs = new Avs(canvas.width, canvas.height);
  const still = matchMedia('(prefers-reduced-motion: reduce)');
  let index = 0;
  let frame = 0;
  let due = 0;
  let visible = true;

  function load() {
    avs.load(AVS_PRESETS.find((p) => p.name === NAMES[index]));
    label.textContent = NAMES[index];
    if (still.matches) {
      for (let i = 0; i < 120; i++) render();
      show();
    }
  }
  function render() {
    for (let i = 0; i < pcm.length; i++) {
      const t = frame / 30 + i / 44100;
      const q = t % 0.5;
      pcm[i] = 128 + 120 * (0.6 * Math.exp(-q * 10) * Math.sin(377 * q) +
        0.2 * Math.sin(1382 * t) * Math.sin(3 * t) + 0.12 * Math.sin(3500 * t));
    }
    avs.render(pcm, frame % 15 === 0, (frame * 1000) / 30);
    frame++;
  }
  function show() {
    avs.copyTo(rgba);
    context.putImageData(image, 0, 0);
  }
  function loop(now) {
    requestAnimationFrame(loop);
    if (!visible || still.matches || now < due - 4) return;
    due = Math.max(due + 1000 / 30, now);
    render();
    show();
  }

  new IntersectionObserver((entries) => { visible = entries[entries.length - 1].isIntersecting; }).observe(canvas);
  canvas.parentElement.addEventListener('click', () => {
    index = (index + 1) % NAMES.length;
    load();
  });
  load();
  requestAnimationFrame(loop);
})();
