// Decide que preset se vê e quando muda, segundo as opções da app (WinampSettings.kt):
//   mode: RANDOM (ao acaso, sem repetir até passarem todos), ORDER (alfabética) ou FIXED
//   seconds: tempo de cada preset; 0 muda em cima da batida
//   blend: segundos da mistura entre dois presets
// "load" recebe o nome e os segundos de mistura; se falhar, passa ao preset seguinte.
function createSequence(names, load) {
  'use strict';
  const BEAT_MIN_SECONDS = 18; // a partir daqui, muda na próxima batida
  const BEAT_MAX_SECONDS = 35;

  const sorted = names.slice().sort((a, b) => (a.toLowerCase() < b.toLowerCase() ? -1 : 1));
  const shuffled = names.slice();
  for (let i = shuffled.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [shuffled[i], shuffled[j]] = [shuffled[j], shuffled[i]];
  }

  let settings = JSON.parse(Android.settings());
  let current = null;
  let shownAt = 0;
  let lastBeats = 0;

  function show(name, blend) {
    load(name, current === null ? 0 : blend);
    current = name;
    shownAt = performance.now();
    Android.onPreset(name);
  }

  function next(blend) {
    const order = settings.mode === 'ORDER' ? sorted : shuffled;
    const from = order.indexOf(current);
    for (let i = 1; i <= order.length; i++) {
      const name = order[(from + i) % order.length];
      try {
        show(name, blend);
        return;
      } catch (e) {
        console.warn('Preset ignorado: ' + name, e);
      }
    }
    throw new Error('Nenhum preset funciona');
  }

  // Quando é a pessoa a mudar, a mistura é curta, para se ver logo o efeito.
  const quick = () => Math.min(1, settings.blend);

  function choose(name) {
    try {
      if (names.includes(name)) {
        show(name, quick());
        return;
      }
    } catch (e) {
      console.warn('Preset ignorado: ' + name, e);
    }
    next(quick());
  }

  function isDue(now, beat) {
    if (settings.mode === 'FIXED') return false;
    const seconds = (now - shownAt) / 1000;
    if (settings.seconds) return seconds >= settings.seconds;
    return seconds > BEAT_MAX_SECONDS || (beat && seconds > BEAT_MIN_SECONDS);
  }

  window.nextPreset = () => next(quick());
  window.showPreset = choose;
  window.configure = () => {
    settings = JSON.parse(Android.settings());
    shownAt = performance.now(); // o tempo novo conta a partir de agora
  };

  return {
    /** Começa pelo preset pedido pela app ou, se não houver, por um ao acaso. */
    start: () => choose(Android.start()),
    /** Chamar em cada fotograma. Devolve true se houve uma batida nova. */
    tick(now) {
      const beats = Android.beats();
      const beat = beats > lastBeats;
      lastBeats = beats;
      if (isDue(now, beat)) next(settings.blend);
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
