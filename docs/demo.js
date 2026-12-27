// O motor AVS da app no topo da página, com uma batida simulada ou o microfone do visitante.
(function () {
  'use strict';

  const NAMES = [ // os mais calmos
    'new taste', 'justin and tag - brainbug 2 remix', 'justin - spiro', 'lone - Gold shower 3D (justinmod)',
    'lone - Living power ball', 'justin - pulsing orb of love', 'justin - joy',
  ];
  const PIXELS = 120000;
  const byId = (id) => document.getElementById(id);
  const canvas = byId('demo');
  const hero = byId('topo');
  const context = canvas.getContext('2d', { alpha: false });
  const pcm = new Uint8Array(1024);
  const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
  let avs;
  let image;
  let rgba;
  let index = 0;
  let frame = 0;
  let due = 0;
  let visible = true;
  let playing = !still;
  let listen = null; // com o microfone ligado, preenche pcm e devolve se há batida

  function resize() {
    const box = canvas.getBoundingClientRect();
    const ratio = Math.sqrt(PIXELS / (box.width * box.height));
    const w = Math.round((box.width * ratio) / 4) * 4;
    const h = Math.round((box.height * ratio) / 2) * 2;
    if (avs && Math.abs(w - avs.w) < 8 && Math.abs(h - avs.h) < 8) return;
    canvas.width = w;
    canvas.height = h;
    image = context.createImageData(w, h);
    rgba = new Uint32Array(image.data.buffer);
    if (avs) avs.resize(w, h); else avs = new Avs(w, h);
  }

  function simulate() {
    for (let i = 0; i < pcm.length; i++) {
      const t = frame / 30 + i / 44100;
      const q = t % 0.5;
      pcm[i] = 128 + 120 * (0.6 * Math.exp(-q * 10) * Math.sin(377 * q) +
        0.2 * Math.sin(1382 * t) * Math.sin(3 * t) + 0.12 * Math.sin(3500 * t));
    }
    return frame % 15 === 0;
  }
  function step() {
    const beat = listen ? listen() : simulate();
    avs.render(pcm, beat, (frame++ * 1000) / 30);
  }
  function show() {
    avs.copyTo(rgba);
    context.putImageData(image, 0, 0);
  }
  /** Avança uns fotogramas de uma vez, para haver imagem mesmo em pausa. */
  function warmUp() {
    for (let i = 0; i < 90; i++) step();
    show();
  }
  function load(change) {
    index = (index + change + NAMES.length) % NAMES.length;
    avs.load(AVS_PRESETS.find((p) => p.name === NAMES[index]));
    byId('demo-name').textContent = NAMES[index];
    warmUp();
  }
  function play(on) {
    playing = on;
    hero.classList.toggle('paused', !on);
    byId('toggle').setAttribute('aria-label', on ? 'Pausar' : 'Continuar');
  }
  function loop(now) {
    requestAnimationFrame(loop);
    if (!visible || !playing || now < due - 4) return;
    due = Math.max(due + 1000 / 30, now);
    step();
    show();
  }

  function source(text, button) {
    byId('demo-source').textContent = text;
    byId('microphone').textContent = button;
  }
  let stop = null;
  async function microphone() {
    if (stop) {
      stop();
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: true },
      });
      const audio = new AudioContext();
      const analyser = audio.createAnalyser();
      analyser.fftSize = 1024;
      audio.createMediaStreamSource(stream).connect(analyser);
      let average = 0;
      let last = 0;
      listen = () => {
        analyser.getByteTimeDomainData(pcm);
        let energy = 0;
        for (const v of pcm) energy += (v - 128) ** 2;
        const beat = energy > average * 1.6 && energy > 4000 && frame - last > 8;
        if (beat) last = frame;
        average += (energy - average) * 0.05;
        return beat;
      };
      stop = () => {
        stream.getTracks().forEach((t) => t.stop());
        audio.close();
        listen = null;
        stop = null;
        source('Ao vivo, com uma batida simulada', 'Usar o meu microfone');
      };
      source('A seguir o teu microfone. O som não sai desta página.', 'Desligar o microfone');
      play(true);
    } catch (e) {
      source('Sem acesso ao microfone. Autoriza-o no browser e tenta de novo.', 'Usar o meu microfone');
    }
  }

  resize();
  play(playing);
  load(0);
  new ResizeObserver(() => {
    resize();
    if (!playing) warmUp();
  }).observe(canvas);
  new IntersectionObserver((entries) => { visible = entries[entries.length - 1].isIntersecting; }).observe(canvas);
  byId('previous').addEventListener('click', () => load(-1));
  byId('next').addEventListener('click', () => load(1));
  byId('toggle').addEventListener('click', () => play(!playing));
  byId('microphone').addEventListener('click', microphone);
  requestAnimationFrame(loop);
})();
