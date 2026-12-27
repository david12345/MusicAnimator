#!/usr/bin/env node
// Gera as miniaturas da galeria: desenha cada preset com música simulada e guarda o
// fotograma com mais contraste em assets/PASTA/thumbs/N.webp, com os nomes em names.txt.
//
// Uso (precisa do Playwright com o Chromium): make_thumbs.js milkdrop|avs [páginas em paralelo]
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');

const folder = process.argv[2];
const parallel = Number(process.argv[3] || 4);
const assets = path.join(__dirname, '../app/src/main/assets', folder);
const scripts = [...fs.readFileSync(path.join(assets, 'index.html'), 'utf8').matchAll(/src="([^"]+)"/g)]
  .map((m) => m[1]).filter((s) => s !== 'player.js' && !s.startsWith('../'));

/** Corre no browser. Deixa window.presetNames e window.thumbnail(nome). */
function prepare() {
  const W = 240;
  const H = 320;
  const FRAMES = [70, 110, 150, 190];
  const lib = (x) => x.default || x;
  const pcm = new Uint8Array(1024);
  const canvas = Object.assign(document.createElement('canvas'), { width: W, height: H });
  const small = Object.assign(document.createElement('canvas'), { width: 24, height: 32 })
    .getContext('2d', { willReadFrequently: true });

  function music(frame) {
    for (let i = 0; i < 1024; i++) {
      const t = frame / 30 + i / 44100;
      const q = t % 0.5;
      const v = 0.6 * Math.exp(-q * 10) * Math.sin(377 * q) + 0.2 * Math.sin(1382 * t) * Math.sin(3 * t) +
        0.12 * Math.sin(3500 * t) + 0.1 * (Math.random() - 0.5);
      pcm[i] = Math.max(1, Math.min(255, 128 + 127 * v));
    }
  }
  function contrast() {
    small.drawImage(canvas, 0, 0, 24, 32);
    const d = small.getImageData(0, 0, 24, 32).data;
    let sum = 0;
    let squares = 0;
    for (let i = 0; i < d.length; i++) {
      if (i % 4 === 3) continue;
      sum += d[i];
      squares += d[i] * d[i];
    }
    const n = (d.length * 3) / 4;
    return Math.sqrt(squares / n - (sum / n) ** 2);
  }
  /** "draw(i)" desenha o fotograma i na tela. */
  function best(draw) {
    let image = '';
    let top = -1;
    for (let i = 0; i <= FRAMES[FRAMES.length - 1]; i++) {
      music(i);
      draw(i);
      if (!FRAMES.includes(i)) continue;
      const c = contrast();
      if (c > top) {
        top = c;
        image = canvas.toDataURL('image/webp', 0.72);
      }
    }
    return { image, contrast: top };
  }

  if (window.Avs) {
    const context = canvas.getContext('2d');
    const image = context.createImageData(W, H);
    const rgba = new Uint32Array(image.data.buffer);
    window.presetNames = AVS_PRESETS.map((p) => p.name);
    window.thumbnail = (name) => {
      const avs = new Avs(W, H);
      avs.load(AVS_PRESETS.find((p) => p.name === name));
      return best((i) => {
        avs.render(pcm, i % 15 === 0, (i * 1000) / 30);
        avs.copyTo(rgba);
        context.putImageData(image, 0, 0);
      });
    };
  } else {
    const presets = {
      ...lib(window.butterchurnPresets).getPresets(), ...lib(window.butterchurnPresetsExtra).getPresets(),
    };
    const visualizer = lib(window.butterchurn).createVisualizer(null, canvas, {
      width: W, height: H, pixelRatio: 1, textureRatio: 1,
    });
    visualizer.loadExtraImages(lib(window.butterchurnExtraImages).getImages());
    window.presetNames = Object.keys(presets);
    window.thumbnail = (name) => {
      visualizer.loadPreset(presets[name], 0);
      return best(() => visualizer.render({
        elapsedTime: 1 / 30,
        audioLevels: { timeByteArray: pcm, timeByteArrayL: pcm, timeByteArrayR: pcm },
      }));
    };
  }
}

(async () => {
  const thumbs = path.join(assets, 'thumbs');
  fs.mkdirSync(thumbs, { recursive: true });
  let names;
  let next = 0;
  async function worker() {
    const browser = await chromium.launch({
      args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader', '--ignore-gpu-blocklist'],
    });
    const page = await browser.newPage();
    for (const s of scripts) await page.addScriptTag({ path: path.join(assets, s) });
    await page.evaluate(prepare);
    const sorted = (await page.evaluate(() => presetNames))
      .sort((a, b) => a.toLowerCase() < b.toLowerCase() ? -1 : 1);
    names = names || sorted;
    while (next < names.length) {
      const i = next++;
      const { image, contrast } = await page.evaluate((n) => thumbnail(n), names[i]);
      fs.writeFileSync(path.join(thumbs, `${i}.webp`), Buffer.from(image.split(',')[1], 'base64'));
      if (contrast < 6) console.log(`Pouco contraste (${contrast.toFixed(1)}): ${i} ${names[i]}`);
    }
    await browser.close();
  }
  await Promise.all(Array.from({ length: parallel }, worker));
  fs.writeFileSync(path.join(thumbs, 'names.txt'), names.join('\n'));
  console.log(`${names.length} miniaturas em ${thumbs}`);
})();
