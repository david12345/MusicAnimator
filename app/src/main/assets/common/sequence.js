// Ordem aleatória de presets, que mudam sozinhos em cima da batida. Um preset escolhido na
// galeria fica fixo até se pedir o seguinte.
// "load" recebe o nome e se é a primeira vez; se falhar, passa ao seguinte.
function createSequence(names, load) {
  'use strict';
  const MIN_SECONDS = 18; // a partir daqui, muda na próxima batida
  const MAX_SECONDS = 35;

  const order = names.slice();
  for (let i = order.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [order[i], order[j]] = [order[j], order[i]];
  }

  let position = -1;
  let shownAt = 0;
  let lastBeats = 0;
  let pinned = false;

  function show(name, options) {
    load(name, options);
    shownAt = performance.now();
    Android.onPreset(name, pinned);
  }

  function next(automatic) {
    pinned = false;
    for (let tries = 0; tries < order.length; tries++) {
      const first = position < 0;
      position = (position + 1) % order.length;
      try {
        show(order[position], { first, automatic });
        return;
      } catch (e) {
        console.warn('Preset ignorado: ' + order[position], e);
      }
    }
    throw new Error('Nenhum preset funciona');
  }

  function choose(name) {
    const first = position < 0;
    position = order.indexOf(name);
    if (position < 0) return next(true);
    pinned = true;
    try {
      show(name, { first, automatic: false });
    } catch (e) {
      console.warn('Preset ignorado: ' + name, e);
      next(false);
    }
  }

  window.nextPreset = () => next(false);
  window.showPreset = choose;

  return {
    /** Começa pelo preset que estava fixo da última vez, se houver. */
    start: () => choose(Android.chosen()),
    /** Chamar em cada fotograma. Devolve true se houve uma batida nova. */
    tick(now) {
      const beats = Android.beats();
      const beat = beats > lastBeats;
      lastBeats = beats;
      const seconds = (now - shownAt) / 1000;
      if (!pinned && (seconds > MAX_SECONDS || (beat && seconds > MIN_SECONDS))) next(true);
      return beat;
    },
  };
}

/** Copia para "pcm" as 1024 amostras mais recentes (8 bits, 128 = silêncio). */
function readSamples(pcm) {
  const wave = Android.samples();
  for (let i = 0; i < pcm.length; i++) pcm[i] = wave.charCodeAt(i);
}

/** Avisa quando o desenho está lento há algum tempo, para se baixar a resolução. */
function createPace(slowMs, onSlow) {
  let last = 0;
  let slow = 0;
  return (now) => {
    const ms = now - last;
    last = now;
    if (ms > 1000) return; // esteve em pausa
    slow = ms > slowMs ? slow + 1 : Math.max(0, slow - 1);
    if (slow > 60) {
      slow = 0;
      onSlow();
    }
  };
}
