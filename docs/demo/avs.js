// Motor AVS (Advanced Visualization Studio, o visualizador do Winamp) em JavaScript.
// Os efeitos seguem os algoritmos do código-fonte publicado pela Nullsoft em 2005
// (licença BSD, ver LICENSE-avs.txt). Tal como no original, tudo é desenhado no
// processador, num buffer de píxeis 0x00RRGGBB.
(function (root) {
  'use strict';

  const rand = (n) => Math.floor(Math.random() * n);
  const clamp = (v, lo, hi) => (v < lo ? lo : v > hi ? hi : v);

  // ---------------------------------------------------------------- Cores

  function add(a, b) {
    const r = (a & 0xff0000) + (b & 0xff0000);
    const g = (a & 0xff00) + (b & 0xff00);
    const c = (a & 0xff) + (b & 0xff);
    return (r > 0xff0000 ? 0xff0000 : r) | (g > 0xff00 ? 0xff00 : g) | (c > 0xff ? 0xff : c);
  }
  function sub(a, b) {
    const r = (a & 0xff0000) - (b & 0xff0000);
    const g = (a & 0xff00) - (b & 0xff00);
    const c = (a & 0xff) - (b & 0xff);
    return (r < 0 ? 0 : r) | (g < 0 ? 0 : g) | (c < 0 ? 0 : c);
  }
  const max = (a, b) =>
    Math.max(a & 0xff0000, b & 0xff0000) | Math.max(a & 0xff00, b & 0xff00) | Math.max(a & 0xff, b & 0xff);
  const min = (a, b) =>
    Math.min(a & 0xff0000, b & 0xff0000) | Math.min(a & 0xff00, b & 0xff00) | Math.min(a & 0xff, b & 0xff);
  const avg = (a, b) => ((a >> 1) & 0x7f7f7f) + ((b >> 1) & 0x7f7f7f);
  const mul = (a, b) =>
    ((((a >> 16) & 255) * ((b >> 16) & 255) / 255) << 16) |
    ((((a >> 8) & 255) * ((b >> 8) & 255) / 255) << 8) |
    ((a & 255) * (b & 255) / 255);
  /** Mistura com peso v (0 a 255) para a cor a. */
  function adjust(a, b, v) {
    const u = 255 - v;
    return (((((a >> 16) & 255) * v + ((b >> 16) & 255) * u) / 255) << 16) |
      (((((a >> 8) & 255) * v + ((b >> 8) & 255) * u) / 255) << 8) |
      (((a & 255) * v + (b & 255) * u) / 255);
  }
  /** Mistura com peso d (0 a 16) para a cor b. */
  const adapt = (a, b, d) => adjust(b, a, (d * 255 / 16) | 0);

  /** Lê um píxel entre quatro vizinhos; fx e fy vão de 0 a 255. */
  function bilinear(src, at, w, fx, fy) {
    const d = (fx * fy) >> 8;
    const b = fx - d;
    const c = fy - d;
    const a = 256 - fx - c;
    const p = src[at];
    const q = src[at + 1];
    const r = src[at + w];
    const s = src[at + w + 1];
    const rb = Math.imul(p & 0xff00ff, a) + Math.imul(q & 0xff00ff, b) +
      Math.imul(r & 0xff00ff, c) + Math.imul(s & 0xff00ff, d);
    const g = (p & 0xff00) * a + (q & 0xff00) * b + (r & 0xff00) * c + (s & 0xff00) * d;
    return ((rb >>> 8) & 0xff00ff) | ((g >>> 8) & 0xff00);
  }

  const blendDot = [
    (a, b) => b, add, max, avg, sub, (a, b) => sub(b, a), mul, null, (a, b) => a ^ b, min,
  ];

  // ---------------------------------------------------------------- Expressões

  const EPS = 0.00001;
  const LIB = {
    sin: Math.sin, cos: Math.cos, tan: Math.tan, asin: Math.asin, acos: Math.acos, atan: Math.atan,
    atan2: Math.atan2, sqr: (x) => x * x, sqrt: (x) => Math.sqrt(Math.abs(x)), pow: Math.pow,
    exp: Math.exp, log: Math.log, log10: Math.log10, abs: Math.abs, min: Math.min, max: Math.max,
    floor: Math.floor, ceil: Math.ceil, sign: Math.sign, invsqrt: (x) => 1 / Math.sqrt(x),
    sigmoid: (x, c) => 1 / (1 + Math.exp(-x * c)),
    rand: (x) => rand(Math.max(1, Math.floor(x))),
    band: (a, b) => (Math.abs(a) > EPS && Math.abs(b) > EPS ? 1 : 0),
    bor: (a, b) => (Math.abs(a) > EPS || Math.abs(b) > EPS ? 1 : 0),
    bnot: (a) => (Math.abs(a) > EPS ? 0 : 1),
    equal: (a, b) => (Math.abs(a - b) < EPS ? 1 : 0),
    below: (a, b) => (a < b ? 1 : 0),
    above: (a, b) => (a > b ? 1 : 0),
    // Como no original, os dois ramos são avaliados.
    if: (c, a, b) => (Math.abs(c) > EPS ? a : b),
    mod: (a, b) => { const n = Math.trunc(b); return n ? Math.trunc(a) % n : 0; },
  };

  /** Traduz código AVS para JavaScript. Devolve null se estiver vazio ou tiver erros. */
  function compile(code) {
    const text = code.replace(/\/\/[^\n]*/g, '').replace(/\/\*[\s\S]*?\*\//g, '').toLowerCase();
    const tokens = text.match(/\d+\.?\d*|\.\d+|\$?[a-z_][a-z0-9_]*|[^\s]/g) || [];
    let at = 0;
    const peek = () => tokens[at];
    const take = (t) => {
      if (t !== undefined && tokens[at] !== t) throw new Error('esperava ' + t);
      return tokens[at++];
    };

    function primary() {
      const t = take();
      if (t === undefined) throw new Error('fim inesperado');
      if (/^[\d.]/.test(t)) return String(parseFloat(t));
      if (t === '(') { const e = expression(); take(')'); return '(' + e + ')'; }
      if (t === '-') return '(-' + primary() + ')';
      if (t === '+') return primary();
      if (t === '$pi') return 'Math.PI';
      if (t === '$e') return 'Math.E';
      if (!/^[a-z_]/.test(t)) throw new Error('inesperado: ' + t);
      if (peek() !== '(') return 'v._' + t;
      if (!Object.prototype.hasOwnProperty.call(LIB, t)) throw new Error('função desconhecida: ' + t);
      take('(');
      const args = [];
      while (peek() !== ')') {
        args.push(expression());
        if (peek() !== ')') take(',');
      }
      take(')');
      if (args.length !== LIB[t].length && t !== 'min' && t !== 'max') throw new Error('argumentos de ' + t);
      return 'f.' + t + '(' + args.join(',') + ')';
    }
    function binary(ops, next) {
      let left = next();
      while (ops.includes(peek())) {
        const op = take();
        const right = next();
        left = op === '%' ? 'f.mod(' + left + ',' + right + ')' : '(' + left + op + right + ')';
      }
      return left;
    }
    const product = () => binary(['*', '/', '%'], primary);
    const sum = () => binary(['+', '-'], product);
    function expression() {
      if (/^[a-z_]/.test(peek() || '') && tokens[at + 1] === '=') {
        const name = take();
        take('=');
        return '(v._' + name + '=' + expression() + ')';
      }
      return sum();
    }

    try {
      const lines = [];
      while (at < tokens.length) {
        if (peek() === ';') { at++; continue; }
        lines.push(expression());
        if (at < tokens.length) take(';');
      }
      if (!lines.length) return null;
      const run = new Function('v', 'f', lines.join(';\n') + ';');
      return (v) => run(v, LIB);
    } catch (e) {
      // O AVS também ignora em silêncio o código que não compila.
      return null;
    }
  }

  /** Variáveis de um efeito: começam a zero e guardam o valor entre fotogramas. */
  function variables(codes, names) {
    const v = {};
    for (const n of names) v['_' + n] = 0;
    for (const code of codes) {
      for (const n of code.toLowerCase().match(/[a-z_][a-z0-9_]*/g) || []) v['_' + n] = 0;
    }
    return v;
  }

  // ---------------------------------------------------------------- Desenho

  function dot(c, x, y, color) {
    if (x < 0 || y < 0 || x >= c.w || y >= c.h) return;
    const at = x + y * c.w;
    const mode = c.lineMode & 255;
    c.fb[at] = mode === 7
      ? adjust(c.fb[at], color, (c.lineMode >> 8) & 255)
      : (blendDot[mode] || blendDot[0])(c.fb[at], color);
  }

  function line(c, x1, y1, x2, y2, color, width) {
    const lw = clamp(width === undefined ? (c.lineMode >> 16) & 255 : width, 1, 255);
    const half = lw >> 1;
    const dx = x2 - x1;
    const dy = y2 - y1;
    const steps = Math.max(Math.abs(dx), Math.abs(dy));
    if (steps > 8192) return;
    const wide = Math.abs(dy) <= Math.abs(dx);
    for (let i = 0; i <= steps; i++) {
      const x = steps ? Math.round(x1 + (dx * i) / steps) : x1;
      const y = steps ? Math.round(y1 + (dy * i) / steps) : y1;
      for (let k = -half; k < lw - half; k++) {
        if (wide) dot(c, x, y + k, color); else dot(c, x + k, y, color);
      }
    }
  }

  /** Percorre a lista de cores, 64 fotogramas em cada uma. */
  function colorCycle(colors) {
    let pos = 0;
    return () => {
      if (++pos >= colors.length * 64) pos = 0;
      const a = colors[pos >> 6];
      const b = colors[((pos >> 6) + 1) % colors.length];
      const r = pos & 63;
      const part = (s) => ((((a >> s) & 255) * (63 - r) + ((b >> s) & 255) * r) >> 6) << s;
      return part(0) | part(8) | part(16);
    };
  }

  /** Interpola um dos 576 pontos do som. */
  function sample(data, r) {
    const i = r | 0;
    const f = r - i;
    return data[i] * (1 - f) + (i < 575 ? data[i + 1] : data[i]) * f;
  }

  const blendOut = (mode, a, b) => (mode === 1 ? add(a, b) : mode === 2 ? avg(a, b) : b);

  // ---------------------------------------------------------------- Efeitos
  // Cada função recebe a configuração e devolve o que corre por fotograma.
  // Devolver true significa que o resultado ficou em c.out.

  function simple([effect, count, ...rest]) {
    const next = colorCycle(rest.slice(0, count));
    const where = (effect >> 4) & 3;
    return (c) => {
      const { w, h } = c;
      const color = next();
      const scale = h / 512;
      const type = effect & 3;
      const dots = effect & 64;
      if (type >= 2) {
        const top = where === 2 ? h >> 2 : (where * h) >> 1;
        const y = (r) => top + ((sample(c.osc, r) * scale) | 0);
        if (dots) {
          for (let x = 0; x < w; x++) dot(c, x, y((x * 288) / w), color);
        } else if (type === 2) {
          for (let x = 1; x < 288; x++) {
            line(c, ((x - 1) * w / 288) | 0, y(x - 1), (x * w / 288) | 0, y(x), color);
          }
        } else {
          const mid = top + ((scale * 128) | 0);
          for (let x = 0; x < w; x++) line(c, x, mid - 1, x, y((x * 288) / w), color);
        }
        return false;
      }
      const up = where !== 1;
      const s = up ? -scale : scale;
      const base = (h >> 1) - (where === 2 ? (s * 128) | 0 : 0);
      const adj = up ? 0 : 1;
      if (type === 1 && !dots) {
        for (let x = 1; x < 200; x++) {
          line(c, ((x - 1) * w / 200) | 0, base + ((c.spec[x - 1] * s) | 0),
            (x * w / 200) | 0, base + ((c.spec[x] * s) | 0), color);
        }
        return false;
      }
      for (let x = 0; x < w; x++) {
        const y = base + adj + ((sample(c.spec, (x * 200) / w) * s - 1) | 0);
        if (dots) dot(c, x, y, color); else line(c, x, base - adj, x, y, color);
      }
      return false;
    };
  }

  function centreX(effect, w) {
    const pos = effect >> 4;
    return pos === 2 ? w >> 1 : pos === 0 ? w >> 2 : (w >> 1) + (w >> 2);
  }

  function star([effect, count, ...rest]) {
    const next = colorCycle(rest.slice(0, count));
    const [size, rot] = rest.slice(count);
    let angle = 0;
    return (c) => {
      const color = next();
      const cx = centreX(effect, c.w);
      const cy = c.h >> 1;
      const reach = (Math.min(c.w, c.h) * size / 32) | 0;
      let i = 0;
      for (let q = 0; q < 5; q++) {
        const s = Math.sin(angle + (q * Math.PI * 2) / 5);
        const k = Math.cos(angle + (q * Math.PI * 2) / 5);
        let factor = 1 / 1024;
        let lx = cx;
        let ly = cy;
        for (let t = 0; t < 64; t++) {
          const p = (reach * t) / 64;
          const side = (c.osc[i++] - 128) * factor * reach;
          const x = cx + ((k * p) | 0) - ((s * side) | 0);
          const y = cy + ((s * p) | 0) + ((k * side) | 0);
          line(c, x, y, lx, ly, color);
          lx = x;
          ly = y;
          factor -= (1 / 1024 - 1 / 128) / 64;
        }
      }
      angle = (angle + 0.01 * rot) % (Math.PI * 2);
      return false;
    };
  }

  function ring([effect, count, ...rest]) {
    const next = colorCycle(rest.slice(0, count));
    const [size, source] = rest.slice(count);
    return (c) => {
      const color = next();
      const cx = centreX(effect, c.w);
      const reach = Math.min(c.w, c.h) * size / 32;
      let lx = 0;
      let ly = 0;
      for (let q = 0; q <= 80; q++) {
        const i = q > 40 ? 80 - q : q;
        const v = source ? (c.spec[i * 2] + c.spec[i * 2 + 1]) / 2 : c.osc[i];
        const r = reach * (0.1 + (v / 255) * 0.9);
        const a = (-q * Math.PI * 2) / 80;
        const x = (cx + Math.cos(a) * r) | 0;
        const y = ((c.h >> 1) + Math.sin(a) * r) | 0;
        if (q) line(c, x, y, lx, ly, color);
        lx = x;
        ly = y;
      }
      return false;
    };
  }

  function fadeOut([length, target]) {
    const tab = [16, 8, 0].map((s) => {
      const goal = (target >> s) & 255;
      return Int32Array.from({ length: 256 }, (_, x) =>
        (x <= goal - length ? x + length : x >= goal + length ? x - length : goal) << s);
    });
    return ({ fb }) => {
      for (let i = 0; i < fb.length; i++) {
        const p = fb[i];
        fb[i] = tab[0][(p >> 16) & 255] | tab[1][(p >> 8) & 255] | tab[2][p & 255];
      }
      return false;
    };
  }

  function blitterFeedback([scale, scale2, blend, onBeat, subpixel]) {
    let pos = scale;
    return (c) => {
      const { fb, out, w, h } = c;
      if (c.beat && onBeat) pos = scale2;
      let f;
      if (scale < scale2) { f = Math.max(pos, scale); pos -= 3; } else { f = Math.min(pos, scale); pos += 3; }
      f = Math.max(f, 0);
      if (f === 32) return false;
      if (f < 32) { // aproximar
        const step = (((f + 32) << 16) / 64) | 0;
        const startX = ((w << 16) - step * w) >> 1;
        let sy = ((h << 16) - step * h) >> 1;
        let at = 0;
        for (let y = 0; y < h; y++, sy += step) {
          const row = (sy >> 16) * w;
          let sx = startX;
          for (let x = 0; x < w; x++, at++, sx += step) {
            const from = row + (sx >> 16);
            const p = subpixel ? bilinear(fb, from, w, (sx >> 8) & 255, (sy >> 8) & 255) : fb[from];
            out[at] = blend ? avg(p, fb[at]) : p;
          }
        }
        return true;
      }
      const step = (f + 96) << 9; // afastar
      const lenX = Math.floor((w * 65536) / step) & ~3;
      const lenY = Math.floor((h * 65536) / step);
      if (lenX >= w || lenY >= h) return false;
      const x0 = (w - lenX) >> 1;
      const y0 = (h - lenY) >> 1;
      for (let y = 0; y < lenY; y++) {
        const row = ((32768 + y * step) >> 16) * w;
        const to = (y + y0) * w + x0;
        for (let x = 0; x < lenX; x++) {
          const p = fb[row + ((32768 + x * step) >> 16)];
          out[to + x] = blend ? avg(fb[to + x], p) : p;
        }
      }
      for (let y = 0; y < lenY; y++) {
        const to = (y + y0) * w + x0;
        fb.set(out.subarray(to, to + lenX), to);
      }
      return false;
    };
  }

  function clearOnBeat([color, blend, every]) {
    let beats = 0;
    return (c) => {
      if (!c.beat || !every || ++beats < every) return false;
      beats = 0;
      if (blend) for (let i = 0; i < c.fb.length; i++) c.fb[i] = avg(c.fb[i], color);
      else c.fb.fill(color);
      return false;
    };
  }

  function blur([amount, round]) {
    if (!amount) return null;
    // Pesos em dezasseis avos: centro e cada um dos quatro vizinhos.
    const [centre, side] = { 1: [8, 2], 2: [12, 1], 3: [0, 4] }[amount] || [8, 2];
    const extra = round ? 0x00080008 : 0;
    const extraG = round ? 0x0800 : 0;
    return ({ fb, out, w, h }) => {
      for (let y = 0, i = 0; y < h; y++) {
        const up = y ? -w : 0;
        const down = y < h - 1 ? w : 0;
        for (let x = 0; x < w; x++, i++) {
          const p = fb[i];
          const a = fb[x ? i - 1 : i];
          const b = fb[x < w - 1 ? i + 1 : i];
          const d = fb[i + up];
          const e = fb[i + down];
          const rb = (p & 0xff00ff) * centre +
            ((a & 0xff00ff) + (b & 0xff00ff) + (d & 0xff00ff) + (e & 0xff00ff)) * side + extra;
          const g = (p & 0xff00) * centre +
            ((a & 0xff00) + (b & 0xff00) + (d & 0xff00) + (e & 0xff00)) * side + extraG;
          out[i] = ((rb >>> 4) & 0xff00ff) | ((g >>> 4) & 0xff00);
        }
      }
      return true;
    };
  }

  function movingParticle([enabled, color, distance, size, sizeBeat, blend]) {
    if (!(enabled & 1)) return null;
    const goal = [0, 0];
    const v = [-0.01551, 0];
    const p = [-0.6, 0.3];
    let now = size;
    const mix = blend === 0 ? (a, b) => b : blend === 2 ? avg : add;
    return (c) => {
      const { fb, w, h } = c;
      const span = Math.min(h >> 1, (w * 3) >> 3) * distance / 32;
      for (let k = 0; k < 2; k++) {
        if (c.beat) goal[k] = (rand(33) - 16) / 48;
        v[k] -= 0.004 * (p[k] - goal[k]);
        p[k] += v[k];
        v[k] *= 0.991;
      }
      const cx = ((p[0] * span) | 0) + (w >> 1);
      let cy = ((p[1] * span) | 0) + (h >> 1);
      if (c.beat && enabled & 2) now = sizeBeat;
      const s = Math.min(now, 128);
      now = (now + size) >> 1;
      if (s <= 1) {
        if (cx >= 0 && cy >= 0 && cx < w && cy < h) fb[cx + cy * w] = mix(fb[cx + cy * w], color);
        return false;
      }
      cy -= s >> 1;
      for (let y = Math.max(0, -cy); y < s && cy + y < h; y++) {
        const d = y - s * 0.5;
        const half = Math.max(1, (Math.sqrt(Math.max(0, s * s * 0.25 - d * d)) + 0.99) | 0);
        const row = (cy + y) * w;
        for (let x = Math.max(0, cx - half); x < Math.min(w, cx + half); x++) fb[row + x] = mix(fb[row + x], color);
      }
      return false;
    };
  }

  function rotoBlitter([zoom, rotate, blend, reverse, speed, zoomBeat, scaleBeat, subpixel]) {
    let dir = 1;
    let dirPos = 1;
    let pos = zoom;
    return (c) => {
      const { fb, out, w, h } = c;
      if (c.beat && reverse) dir = -dir;
      if (!reverse) dir = 1;
      dirPos += (dir - dirPos) / (1 + speed * 4);
      if (c.beat && scaleBeat) pos = zoomBeat;
      let f;
      if (zoom < zoomBeat) {
        f = Math.max(pos, zoom);
        if (pos > zoom) pos -= 3;
      } else {
        f = Math.min(pos, zoom);
        if (pos < zoom) pos += 3;
      }
      const scale = 1 + (f - 31) / 31;
      const theta = ((rotate - 32) * dirPos * Math.PI) / 180;
      const k = Math.cos(theta) * scale;
      const s = Math.sin(theta) * scale;
      const spanX = w - 1;
      const spanY = h - 1;
      const cx = (w - 1) >> 1;
      const cy = (h - 1) >> 1;
      if (Math.abs(k) >= spanX || Math.abs(s) >= spanY) return false;
      for (let y = 0, at = 0; y < h; y++) {
        let u = -(cx * k) + (cy - y) * s + spanX * 0.5;
        let t = -(cx * s) - (cy - y) * k + spanY * 0.5;
        u = ((u % spanX) + spanX) % spanX;
        t = ((t % spanY) + spanY) % spanY;
        for (let x = 0; x < w; x++, at++) {
          const iu = u | 0;
          const it = t | 0;
          const from = iu + it * w;
          const p = subpixel ? bilinear(fb, from, w, ((u - iu) * 256) | 0, ((t - it) * 256) | 0) : fb[from];
          out[at] = blend ? avg(fb[at], p) : p;
          u += k;
          t += s;
          if (u >= spanX) u -= spanX; else if (u < 0) u += spanX;
          if (t >= spanY) t -= spanY; else if (t < 0) t += spanY;
          // O arredondamento pode deixar o valor exatamente no limite.
          if (u >= spanX) u = 0;
          if (t >= spanY) t = 0;
        }
      }
      return true;
    };
  }

  function colorFade([mode, f0, f1, f2, b0 = f0, b1 = f1, b2 = f2]) {
    if (!mode) return null;
    let pos = [f0, f1, f2];
    const toward = (v, goal) => (v < goal ? v + 1 : v > goal ? v - 1 : v);
    return (c) => {
      if (!(mode & 4)) {
        pos = [f0, f1, f2];
      } else {
        pos = [toward(pos[0], f0), toward(pos[1], f2), toward(pos[2], f1)];
        if (c.beat && mode & 2) {
          let m = rand(64) - 32;
          if (m < 0 && m > -16) m = -32;
          if (m >= 0 && m < 16) m = 32;
          pos = [rand(32) - 6, m, rand(32) - 6];
        } else if (c.beat) {
          pos = [b0, b1, b2];
        }
      }
      const [x, y, z] = pos;
      const { fb } = c;
      for (let i = 0; i < fb.length; i++) {
        const p = fb[i];
        let r = p & 255; // "r" é o byte baixo, como no original
        let g = (p >> 8) & 255;
        let b = (p >> 16) & 255;
        if (g > b && g > r) { r += z; g += y; b += x; }
        else if (b < r && g < r) { r += y; g += x; b += z; }
        else if (g < b && b > r) { r += x; g += z; b += y; }
        else { r += z; g += z; b += z; }
        fb[i] = clamp(r, 0, 255) | (clamp(g, 0, 255) << 8) | (clamp(b, 0, 255) << 16);
      }
      return false;
    };
  }

  // Movimentos predefinidos: alteram o ângulo e a distância (0 a 1) de cada píxel.
  const MOVES = {
    3: (p) => { p.r += 0.1 - 0.2 * p.d; p.d *= 0.96; },
    4: (p) => { p.d *= 0.99 * (1 - Math.sin(p.r) / 32); p.r += 0.03 * Math.sin(p.d * Math.PI * 4); },
    5: (p) => { p.d *= 0.94 + Math.cos(p.r * 32) * 0.06; },
    6: (p) => { p.d *= 1.01 + Math.cos(p.r * 4) * 0.04; p.r += 0.03 * Math.sin(p.d * Math.PI * 4); },
    8: (p) => { p.r += 0.1 * Math.sin(p.d * Math.PI * 5); },
    9: (p, m) => { p.d -= (8 * Math.sin(p.d * Math.PI) ** 5) / m; },
    10: (p, m) => {
      p.d -= (8 * Math.sin(p.d * Math.PI) ** 5) / m;
      p.r += 0.1 * Math.cos((p.d * Math.PI) / 2) ** 3;
    },
    11: (p) => { p.d *= 0.95 + Math.cos(p.r * 5 - Math.PI / 2.5) * 0.03; },
    12: (p) => { p.r += 0.04; p.d *= 0.96 + Math.cos(p.d * Math.PI) * 0.05; },
    13: (p) => { const t = Math.cos(p.d * Math.PI); p.r += 0.07 * t; p.d *= 0.98 + t * 0.1; },
    14: (p) => { p.r += 0.1 - 0.2 * p.d; p.d *= 0.96; p.shift = 8 / 256; },
    15: (p) => { p.d = 0.15; },
    16: (p) => { p.r = Math.cos(p.r * 3); },
    17: (p) => { p.d *= 1 - (p.d - 0.35) * 0.5; p.r += 0.1; },
  };

  /** Desloca a imagem por uma tabela calculada uma vez, ao abrir o preset. */
  function movement([kind, blend, mapped, rect, subpixel, wrap], [code], { w, h }) {
    const run = code === undefined ? null : compile(code);
    const move = MOVES[kind];
    if (!run && !move) return null;
    const table = new Int32Array(w * h);
    const part = new Uint16Array(w * h);
    const v = variables(code ? [code] : [], ['x', 'y', 'd', 'r', 'sw', 'sh']);
    v._sw = w;
    v._sh = h;
    const maxD = Math.sqrt(w * w + h * h) / 2;
    const w2 = w >> 1;
    const h2 = h >> 1;
    const p = { r: 0, d: 0, shift: 0 };
    for (let y = 0, i = 0; y < h; y++) {
      for (let x = 0; x < w; x++, i++) {
        const xd = x - w2;
        const yd = y - h2;
        const d = Math.sqrt(xd * xd + yd * yd) / maxD;
        const r = Math.atan2(yd, xd);
        let tx;
        let ty;
        if (run) {
          v._x = xd / w2;
          v._y = yd / h2;
          v._d = d;
          v._r = r + Math.PI / 2;
          run(v);
          if (rect) {
            tx = (v._x + 1) * w2;
            ty = (v._y + 1) * h2;
          } else {
            tx = w2 + Math.cos(v._r - Math.PI / 2) * v._d * maxD;
            ty = h2 + Math.sin(v._r - Math.PI / 2) * v._d * maxD;
          }
        } else {
          p.r = r;
          p.d = d;
          move(p, maxD);
          tx = w2 + Math.cos(p.r) * p.d * maxD + p.shift * w;
          ty = h2 + Math.sin(p.r) * p.d * maxD;
        }
        if (!Number.isFinite(tx)) tx = 0;
        if (!Number.isFinite(ty)) ty = 0;
        if (!subpixel) { tx += 0.5; ty += 0.5; }
        const lastX = subpixel ? w - 1 : w;
        const lastY = subpixel ? h - 1 : h;
        if (wrap) {
          tx = ((tx % lastX) + lastX) % lastX;
          ty = ((ty % lastY) + lastY) % lastY;
        } else {
          tx = clamp(tx, 0, lastX - 0.01);
          ty = clamp(ty, 0, lastY - 0.01);
        }
        const ix = Math.min(tx | 0, lastX - 1);
        const iy = Math.min(ty | 0, lastY - 1);
        table[i] = ix + iy * w;
        part[i] = (((tx - ix) * 32) | 0) << 3 | ((((ty - iy) * 32) | 0) << 11);
      }
    }
    let forward = mapped & 1;
    return (c) => {
      const { fb, out } = c;
      if (mapped & 2 && c.beat) forward ^= 1;
      if (forward) {
        if (blend) out.set(fb); else out.fill(0);
        for (let i = 0; i < fb.length; i++) out[table[i]] = max(fb[i], out[table[i]]);
        if (blend) for (let i = 0; i < fb.length; i++) out[i] = avg(out[i], fb[i]);
        return true;
      }
      for (let i = 0; i < fb.length; i++) {
        const q = subpixel ? bilinear(fb, table[i], w, part[i] & 255, part[i] >> 8) : fb[table[i]];
        out[i] = blend ? avg(fb[i], q) : q;
      }
      return true;
    };
  }

  function dotFountain([velocity, c0, c1, c2, c3, c4, angle, start]) {
    const DIV = 30;
    const HEIGHT = 256;
    const colors = [c0, c1, c2, c3, c4];
    const tab = Array.from({ length: 64 }, (_, i) => {
      const a = colors[i >> 4];
      const b = colors[(i >> 4) + 1];
      const f = (i & 15) / 16;
      const mix = (s) => (((a >> s) & 255) * (1 - f) + ((b >> s) & 255) * f) << s;
      return (mix(0) & 0xff) | (mix(8) & 0xff00) | (mix(16) & 0xff0000);
    });
    const rows = Array.from({ length: HEIGHT }, () =>
      Array.from({ length: DIV }, () => ({ r: 0, dr: 0, h: 0, dh: 0, ax: 0, ay: 0, c: 0 })));
    let turn = (start || 0) / 32;
    return (c) => {
      const { w, h } = c;
      const before = rows[0].map((p) => p.dh);
      const fresh = rows.pop(); // a linha mais antiga é reutilizada para os pontos novos
      for (let i = 0; i < rows.length; i++) {
        const boost = 1.3 / (i + 100);
        for (const p of rows[i]) {
          p.r += p.dr;
          p.dh += 0.05;
          p.dr += boost;
          p.h += p.dh;
        }
      }
      for (let i = 0; i < DIV; i++) {
        const p = fresh[i];
        let t = ((c.osc[i] * 5) >> 2) - 64;
        if (c.beat) t += 128;
        t = Math.min(t, 255);
        const push = Math.abs(t / 200) + 1;
        const a = (i * Math.PI * 2) / DIV;
        p.r = 1;
        p.dr = 0;
        p.h = 250;
        p.dh = -push * (100 + (rows[0][i].dh - before[i])) / 100 * 2.8;
        p.c = tab[clamp(t >> 2, 0, 63)];
        p.ax = Math.sin(a);
        p.ay = Math.cos(a);
      }
      rows.unshift(fresh);

      const ry = (turn * Math.PI) / 180;
      const rx = (angle * Math.PI) / 180;
      const [sy, ky, sx, kx] = [Math.sin(ry), Math.cos(ry), Math.sin(rx), Math.cos(rx)];
      const zoom = Math.min((w * 440) / 640, (h * 440) / 480);
      for (const row of rows) {
        for (const p of row) {
          if (!p.r) continue;
          const px = p.ax * p.r;
          const pz = p.ay * p.r;
          const x = px * ky + pz * sy;
          const z1 = -px * sy + pz * ky;
          const y = p.h * kx + z1 * sx - 20;
          const z = -p.h * sx + z1 * kx + 400;
          if (z > 0.001) dot(c, (((x * zoom) / z) | 0) + (w >> 1), (((y * zoom) / z) | 0) + (h >> 1), p.c);
        }
      }
      turn = (turn + velocity / 5 + 360) % 360;
      return false;
    };
  }

  function water([enabled], _, { w, h }) {
    if (!enabled) return null;
    const last = new Int32Array(w * h);
    return ({ fb, out }) => {
      for (let y = 0, i = 0; y < h; y++) {
        const inY = y > 0 && y < h - 1;
        for (let x = 0; x < w; x++, i++) {
          const inX = x > 0 && x < w - 1;
          let rb = 0;
          let g = 0;
          if (x > 0) { rb += fb[i - 1] & 0xff00ff; g += fb[i - 1] & 0xff00; }
          if (x < w - 1) { rb += fb[i + 1] & 0xff00ff; g += fb[i + 1] & 0xff00; }
          if (y > 0) { rb += fb[i - w] & 0xff00ff; g += fb[i - w] & 0xff00; }
          if (y < h - 1) { rb += fb[i + w] & 0xff00ff; g += fb[i + w] & 0xff00; }
          const s = inX || inY ? 1 : 0; // nos cantos só há dois vizinhos
          const p = last[i];
          let r = ((rb >> 16) >> s) - ((p >> 16) & 255);
          let b = ((rb & 0xffff) >> s) - (p & 255);
          let v = ((g >> 8) >> s) - ((p >> 8) & 255);
          r = r < 0 ? 0 : r > 255 ? 255 : r;
          v = v < 0 ? 0 : v > 255 ? 255 : v;
          b = b < 0 ? 0 : b > 255 ? 255 : b;
          out[i] = (r << 16) | (v << 8) | b;
        }
      }
      last.set(fb);
      return true;
    };
  }

  function brightness([enabled, blend, average, red, green, blue, , color, exclude, distance]) {
    if (!enabled) return null;
    const table = (amount, shift) => {
      const k = 1 + ((amount < 0 ? 1 : 16) * amount) / 4096;
      return Int32Array.from({ length: 256 }, (_, n) => clamp(Math.floor(n * k), 0, 255) << shift);
    };
    const [tr, tg, tb] = [table(red, 16), table(green, 8), table(blue, 0)];
    const near = (p, s) => Math.abs(((p >> s) & 255) - ((color >> s) & 255)) <= distance;
    const mode = blend ? 1 : average ? 2 : 0;
    return ({ fb }) => {
      for (let i = 0; i < fb.length; i++) {
        const p = fb[i];
        if (exclude && near(p, 0) && near(p, 8) && near(p, 16)) continue;
        const q = tr[(p >> 16) & 255] | tg[(p >> 8) & 255] | tb[p & 255];
        fb[i] = mode ? blendOut(mode, p, q) : q;
      }
      return false;
    };
  }

  function mirror([enabled, mode, onBeat, smooth, slower]) {
    if (!enabled) return null;
    const active = [0, 0, 0, 0]; // 0 a 16: quanto cada espelho já entrou
    let current = onBeat ? 0 : mode;
    let frames = 0;
    return (c) => {
      const { fb, w, h } = c;
      if (onBeat && c.beat) current = rand(16) & mode;
      const step = !smooth || ++frames % Math.max(1, slower) === 0;
      for (let k = 0; k < 4; k++) {
        const on = (current >> k) & 1;
        if (!smooth) active[k] = on * 16;
        else if (step) active[k] = clamp(active[k] + (on ? 1 : -1), 0, 16);
      }
      const copy = (to, from, d) => { fb[to] = d >= 16 ? fb[from] : adapt(fb[to], fb[from], d); };
      const [top, bottom, left, right] = active;
      if (left || right) {
        for (let y = 0; y < h; y++) {
          for (let a = y * w, b = a + w - 1; a < b; a++, b--) {
            if (left) copy(b, a, left);
            if (right) copy(a, b, right);
          }
        }
      }
      if (top || bottom) {
        for (let y = 0; y < h >> 1; y++) {
          for (let x = 0, a = y * w, b = (h - 1 - y) * w; x < w; x++, a++, b++) {
            if (top) copy(b, a, top);
            if (bottom) copy(a, b, bottom);
          }
        }
      }
      return false;
    };
  }

  function starfield([enabled, color, blend, average, warp, amount, onBeat, warpBeat, duration], _, { w, h }) {
    if (!enabled) return null;
    const stars = Array.from({ length: Math.min(4095, Math.round((amount * w * h) / (512 * 384))) }, () => ({
      x: rand(w) - (w >> 1), y: rand(h) - (h >> 1), z: rand(255), speed: (rand(9) + 1) / 10,
    }));
    const mode = blend ? 1 : average ? 2 : 0;
    let speed = warp;
    let change = 0;
    let left = 0;
    return (c) => {
      const { fb } = c;
      if (onBeat && c.beat) {
        speed = warpBeat;
        change = (warp - speed) / duration;
        left = duration;
      }
      for (const s of stars) {
        const z = s.z | 0;
        const x = z > 0 ? (((s.x * 128) / z) | 0) + (w >> 1) : 0;
        const y = z > 0 ? (((s.y * 128) / z) | 0) + (h >> 1) : 0;
        if (x > 0 && x < w && y > 0 && y < h) {
          const v = ((255 - z) * s.speed) | 0;
          const grey = v | (v << 8) | (v << 16);
          const p = (color & 0xffffff) === 0xffffff ? grey : adapt(grey, color, v >> 4);
          fb[y * w + x] = mode ? blendOut(mode, fb[y * w + x], p) : p;
          s.z -= s.speed * speed;
        } else {
          s.x = rand(w) - (w >> 1);
          s.y = rand(h) - (h >> 1);
          s.z = 255;
        }
      }
      if (left) { speed = Math.max(0, speed + change); left--; } else speed = warp;
      return false;
    };
  }

  function bump([enabled, onBeat, duration, depth, depthBeat, blend, average, light, invert, old = 1], codes) {
    if (!enabled) return null;
    const [frame, beat, init] = codes.map(compile);
    const v = variables(codes, ['x', 'y', 'isbeat', 'islbeat', 'bi']);
    v._bi = 1;
    if (init) init(v);
    let now = depth;
    let left = 0;
    const tone = (p) => {
      const t = Math.max(p & 255, (p >> 8) & 255, (p >> 16) & 255);
      return invert ? 255 - t : t;
    };
    const mode = blend ? 1 : average ? 2 : 0;
    return (c) => {
      const { fb, out, w, h } = c;
      if (frame) frame(v);
      if (c.beat && beat) beat(v);
      v._isbeat = c.beat ? -1 : 1;
      v._islbeat = left ? -1 : 1;
      if (onBeat && c.beat) { now = depthBeat; left = duration; } else if (!left) now = depth;
      out.fill(0);
      const unit = old ? 100 : 1;
      const cx = clamp(((v._x / unit) * w) | 0, 0, w);
      const cy = clamp(((v._y / unit) * h) | 0, 0, h);
      if (light && cx + cy * w < out.length) out[cx + cy * w] = 0xffffff;
      v._bi = clamp(v._bi, 0, 1);
      const scale = ((now * v._bi * 256) / 100) | 0;
      for (let y = 1; y < h - 1; y++) {
        for (let x = 1, i = y * w + 1; x < w - 1; x++, i++) {
          const a = fb[i - 1];
          const b = fb[i + 1];
          const d = fb[i - w];
          const e = fb[i + w];
          if (!(a | b | d | e)) continue;
          const kx = 127 - Math.abs(tone(b) - tone(a) - (x - cx));
          const ky = 127 - Math.abs(tone(e) - tone(d) - (y - cy));
          const lift = kx <= 0 || ky <= 0 ? 0 : (kx * ky * scale) >> 14;
          const p = fb[i];
          const q = Math.min((p & 255) + lift, 254) | (Math.min(((p >> 8) & 255) + lift, 254) << 8) |
            (Math.min(((p >> 16) & 255) + lift, 254) << 16);
          out[i] = mode ? blendOut(mode, p, q) : q;
        }
      }
      if (left && --left) {
        now += Math.trunc(Math.abs(depth - depthBeat) / duration) * (depthBeat > depth ? -1 : 1);
      }
      return true;
    };
  }

  function mosaic([enabled, quality, qualityBeat, blend, average, onBeat, duration]) {
    if (!enabled) return null;
    const mode = blend ? 1 : average ? 2 : 0;
    let now = quality;
    let left = 0;
    return (c) => {
      const { fb, out, w, h } = c;
      if (onBeat && c.beat) { now = qualityBeat; left = duration; } else if (!left) now = quality;
      const cells = Math.max(1, now);
      const swap = cells < 100;
      if (swap) {
        const cell = (n, size) => Math.min(size - 1, ((Math.floor((n * cells) / size) + 0.5) * size / cells) | 0);
        const columns = Int32Array.from({ length: w }, (_, x) => cell(x, w));
        for (let y = 0, i = 0; y < h; y++) {
          const row = cell(y, h) * w;
          for (let x = 0; x < w; x++, i++) out[i] = blendOut(mode, fb[i], fb[row + columns[x]]);
        }
      }
      if (left && --left) {
        now += Math.trunc(Math.abs(quality - qualityBeat) / duration) * (qualityBeat > quality ? -1 : 1);
      }
      return swap;
    };
  }

  /** Batida artificial a intervalos fixos. Só interessa o modo usado pelos presets incluídos. */
  function customBpm([enabled, , arbitrary, , interval]) {
    if (!enabled || !arbitrary) return null;
    let last = 0;
    return (c) => {
      c.beat = c.time - last >= interval;
      if (c.beat) last = c.time;
      return false;
    };
  }

  function distanceModifier([blend, subpixel], codes, { w, h }) {
    const [pixel, frame, beat, init] = codes.map(compile);
    const v = variables(codes, ['d', 'b']);
    if (init) init(v);
    const maxD = Math.sqrt((w * w + h * h) / 4);
    const table = new Int32Array(Math.floor(maxD) + 2);
    const w2 = w >> 1;
    const h2 = h >> 1;
    return (c) => {
      const { fb, out } = c;
      v._b = c.beat ? 1 : 0;
      if (frame) frame(v);
      if (c.beat && beat) beat(v);
      if (pixel) {
        for (let i = 0; i < table.length; i++) {
          v._d = i / (maxD - 1);
          pixel(v);
          table[i] = ((v._d * 256 * maxD) / (i + 1)) | 0;
        }
      }
      const edge = subpixel ? 2 : 1;
      for (let y = 0, i = 0; y < h; y++) {
        const yd = y - h2;
        for (let x = 0; x < w; x++, i++) {
          const xd = x - w2;
          const q = table[Math.sqrt(xd * xd + yd * yd) | 0];
          const px = q * xd + 128;
          const py = q * yd + 128;
          const ox = clamp(w2 + (px >> 8), 0, w - edge);
          const oy = clamp(h2 + (py >> 8), 0, h - edge);
          const p = subpixel ? bilinear(fb, ox + oy * w, w, px & 255, py & 255) : fb[ox + oy * w];
          out[i] = blend ? avg(p, fb[i]) : p;
        }
      }
      return true;
    };
  }

  function superScope([channel, count, ...rest], codes) {
    const next = colorCycle(rest.slice(0, count));
    const mode = rest[count];
    const [point, frame, beat, init] = codes.map(compile);
    const v = variables(codes, ['n', 'b', 'x', 'y', 'i', 'v', 'w', 'h', 'red', 'green', 'blue',
      'linesize', 'skip', 'drawmode']);
    v._n = 100;
    let ready = false;
    const byte = (t) => (t > 0 ? (t >= 1 ? 255 : (t * 255) | 0) : 0);
    return (c) => {
      if (!count) return false;
      const { w, h } = c;
      const color = next();
      const data = channel & 4 ? c.spec : c.osc;
      v._w = w;
      v._h = h;
      v._b = c.beat ? 1 : 0;
      v._blue = (color & 255) / 255;
      v._green = ((color >> 8) & 255) / 255;
      v._red = ((color >> 16) & 255) / 255;
      v._skip = 0;
      v._linesize = (c.lineMode >> 16) & 255;
      v._drawmode = mode ? 1 : 0;
      if (!ready) { if (init) init(v); ready = true; }
      if (frame) frame(v);
      if (c.beat && beat) beat(v);
      if (!point) return false;
      const n = Math.min(v._n | 0, 8192);
      let lx = 0;
      let ly = 0;
      for (let a = 0; a < n; a++) {
        v._v = sample(data, (a * 576) / n) / 128 - 1;
        v._i = n > 1 ? a / (n - 1) : 0;
        v._skip = 0;
        point(v);
        const x = ((v._x + 1) * w * 0.5) | 0;
        const y = ((v._y + 1) * h * 0.5) | 0;
        if (v._skip < EPS) {
          const p = byte(v._blue) | (byte(v._green) << 8) | (byte(v._red) << 16);
          if (v._drawmode < EPS) dot(c, x, y, p);
          else if (a && (p || (c.lineMode & 255) !== 1)) line(c, lx, ly, x, y, p, (v._linesize + 0.5) | 0);
        }
        lx = x;
        ly = y;
      }
      return false;
    };
  }

  function lineMode([mode]) {
    return (c) => {
      if (mode < 0) c.lineMode = mode & 0x7fffffff; // o bit de sinal indica "ativo"
      return false;
    };
  }

  function interferences([enabled, points, rotation, distance, alpha, spin, blend, average,
    distance2, alpha2, spin2, rgb, onBeat, speed]) {
    if (!enabled || !points) return null;
    let turn = rotation;
    let status = Math.PI;
    const lut = new Uint8Array(256);
    const split = rgb && (points === 3 || points === 6);
    return (c) => {
      const { fb, out, w, h } = c;
      if (onBeat && c.beat && status >= Math.PI) status = 0;
      const s = Math.sin(status);
      const mix = (a, b) => a + (((b - a) * s) | 0);
      const reach = mix(distance, distance2);
      const strength = clamp(mix(alpha, alpha2), 0, 255);
      for (let i = 0; i < 256; i++) lut[i] = (i * strength) / 255;
      out.fill(0);
      for (let k = 0; k < points; k++) {
        const a = (turn / 255) * Math.PI * 2 + (k * Math.PI * 2) / points;
        const ox = (Math.cos(a) * reach) | 0;
        const oy = (Math.sin(a) * reach) | 0;
        const mask = split ? 255 << ((k % 3) * 8) : 0xffffff;
        for (let y = Math.max(0, oy); y < Math.min(h, h + oy); y++) {
          for (let x = Math.max(0, ox), to = y * w + x, from = (y - oy) * w + x - ox;
            x < Math.min(w, w + ox); x++, to++, from++) {
            const p = fb[from] & mask;
            if (p) out[to] = add(out[to], lut[p & 255] | (lut[(p >> 8) & 255] << 8) | (lut[(p >> 16) & 255] << 16));
          }
        }
      }
      turn = (turn + mix(spin, spin2)) % 255;
      status = Math.min(status + speed, Math.PI);
      if (!blend && !average) return true;
      const mode = average ? 2 : 1;
      for (let i = 0; i < fb.length; i++) fb[i] = blendOut(mode, fb[i], out[i]);
      return false;
    };
  }

  function dynamicShift([blend, subpixel], codes, { w, h }) {
    const [init, frame, beat] = codes.map(compile);
    const v = variables(codes, ['x', 'y', 'w', 'h', 'b', 'alpha']);
    v._w = w;
    v._h = h;
    v._alpha = 0.5;
    if (init) init(v);
    return (c) => {
      const { fb, out } = c;
      v._b = c.beat ? 1 : 0;
      if (frame) frame(v);
      if (c.beat && beat) beat(v);
      const alpha = blend ? clamp((v._alpha * 255) | 0, 0, 255) : 255;
      if (!alpha) return false;
      const x0 = Math.floor(v._x) || 0;
      const y0 = Math.floor(v._y) || 0;
      const fx = subpixel ? 255 - (((v._x - x0) * 255) | 0) : 0;
      const fy = subpixel ? 255 - (((v._y - y0) * 255) | 0) : 0;
      const shiftX = subpixel ? x0 + 1 : Math.trunc(v._x);
      const shiftY = subpixel ? y0 + 1 : Math.trunc(v._y);
      const edge = subpixel ? 1 : 0;
      for (let y = 0, i = 0; y < h; y++) {
        const sy = y - shiftY;
        for (let x = 0; x < w; x++, i++) {
          const sx = x - shiftX;
          let p = 0;
          if (sx >= 0 && sy >= 0 && sx < w - edge && sy < h - edge) {
            p = subpixel ? bilinear(fb, sy * w + sx, w, fx, fy) : fb[sy * w + sx];
          }
          out[i] = alpha === 255 ? p : adjust(p, fb[i], alpha);
        }
      }
      return true;
    };
  }

  /** O plugin original (FunkyFX FyrewurX) nunca teve código publicado: isto é uma recriação. */
  function fyrewurx([enabled, color]) {
    if (!enabled) return null;
    let sparks = [];
    return (c) => {
      const { fb, w, h } = c;
      if (c.beat && sparks.length < 600) {
        const x = w * (0.15 + 0.7 * Math.random());
        const y = h * (0.15 + 0.5 * Math.random());
        const force = Math.min(w, h) * (0.012 + 0.012 * Math.random());
        for (let i = 0; i < 110; i++) {
          const a = Math.random() * Math.PI * 2;
          const s = force * Math.sqrt(Math.random());
          sparks.push({ x, y, vx: Math.cos(a) * s, vy: Math.sin(a) * s, life: 0.7 + 0.5 * Math.random() });
        }
      }
      for (const s of sparks) {
        s.x += s.vx;
        s.y += s.vy;
        s.vx *= 0.97;
        s.vy = s.vy * 0.97 + h * 0.0003;
        s.life -= 0.022;
        const p = adjust(color, 0, clamp((s.life * 255) | 0, 0, 255));
        const x = s.x | 0;
        const y = s.y | 0;
        for (let k = 0; k < 4; k++) {
          const px = x + (k & 1);
          const py = y + (k >> 1);
          if (px >= 0 && py >= 0 && px < w && py < h) fb[py * w + px] = add(fb[py * w + px], p);
        }
      }
      sparks = sparks.filter((s) => s.life > 0);
      return false;
    };
  }

  /** Lista com buffer próprio: ignora a imagem de entrada e substitui a de saída. */
  function effectList(_, children, size) {
    const run = chain(children, size);
    let own = new Int32Array(size.w * size.h);
    let spare = new Int32Array(size.w * size.h);
    return (c) => {
      const inner = { ...c, fb: own, out: spare };
      run(inner);
      own = inner.fb;
      spare = inner.out;
      c.fb.set(own);
      return false;
    };
  }

  const EFFECTS = {
    0: simple, 2: star, 3: fadeOut, 4: blitterFeedback, 5: clearOnBeat, 6: blur, 8: movingParticle,
    9: rotoBlitter, 11: colorFade, 14: ring, 15: movement, 19: dotFountain, 20: water, 22: brightness,
    26: mirror, 27: starfield, 29: bump, 30: mosaic, 33: customBpm, 35: distanceModifier,
    36: superScope, 40: lineMode, 41: interferences, 42: dynamicShift, fyrewurx, list: effectList,
  };

  /** Liga os efeitos em sequência, trocando os dois buffers quando necessário. */
  function chain(effects, size) {
    const steps = effects.map(([type, numbers, extra]) => {
      if (!EFFECTS[type]) throw new Error('Efeito não suportado: ' + type);
      return EFFECTS[type](numbers, extra, size);
    }).filter(Boolean);
    return (c) => {
      c.lineMode = 0;
      for (const step of steps) if (step(c)) [c.fb, c.out] = [c.out, c.fb];
    };
  }

  // ---------------------------------------------------------------- Som

  /** Converte 1024 amostras de 8 bits nos 576 pontos de onda e de espetro do AVS. */
  function analyse(pcm, osc, spec) {
    const N = 1024;
    const re = analyse.re || (analyse.re = new Float32Array(N));
    const im = analyse.im || (analyse.im = new Float32Array(N));
    for (let i = 0; i < 576; i++) osc[i] = pcm[i];
    for (let i = 0, j = 0; i < N; i++) {
      re[j] = ((pcm[i] - 128) / 128) * (0.5 - 0.5 * Math.cos((2 * Math.PI * i) / N));
      im[j] = 0;
      let bit = N >> 1;
      while (j & bit) { j ^= bit; bit >>= 1; }
      j |= bit;
    }
    for (let len = 2; len <= N; len *= 2) {
      const half = len / 2;
      for (let k = 0; k < half; k++) {
        const cr = Math.cos((2 * Math.PI * k) / len);
        const ci = -Math.sin((2 * Math.PI * k) / len);
        for (let a = k; a < N; a += len) {
          const b = a + half;
          const tr = re[b] * cr - im[b] * ci;
          const ti = re[b] * ci + im[b] * cr;
          re[b] = re[a] - tr;
          im[b] = im[a] - ti;
          re[a] += tr;
          im[a] += ti;
        }
      }
    }
    for (let i = 0; i < 576; i++) {
      const bin = ((i * 512) / 576) | 0;
      const level = Math.min(1, Math.hypot(re[bin], im[bin]) * (4 / N) * 2);
      spec[i] = (Math.log(level * 60 + 1) / Math.log(61)) * 255; // curva do Winamp
    }
  }

  // ---------------------------------------------------------------- Interface

  class Avs {
    constructor(w, h) {
      this.osc = new Uint8Array(576).fill(128);
      this.spec = new Uint8Array(576);
      this.resize(w, h);
    }

    resize(w, h) {
      this.w = w;
      this.h = h;
      this.fb = new Int32Array(w * h);
      this.out = new Int32Array(w * h);
      if (this.preset) this.load(this.preset);
    }

    /** A imagem atual fica no ecrã e o preset novo parte dela, como no Winamp. */
    load(preset) {
      this.run = chain(preset.effects, { w: this.w, h: this.h });
      this.preset = preset;
    }

    render(pcm, beat, time) {
      analyse(pcm, this.osc, this.spec);
      if (this.preset.clear) this.fb.fill(0);
      const c = {
        fb: this.fb, out: this.out, w: this.w, h: this.h, beat, time, osc: this.osc, spec: this.spec, lineMode: 0,
      };
      this.run(c);
      this.fb = c.fb;
      this.out = c.out;
    }

    /** Copia a imagem para um Uint32Array RGBA (o buffer de um ImageData). */
    copyTo(rgba) {
      const { fb } = this;
      for (let i = 0; i < fb.length; i++) {
        const p = fb[i];
        rgba[i] = 0xff000000 | ((p & 255) << 16) | (p & 0xff00) | ((p >> 16) & 255);
      }
    }
  }

  Avs.compile = compile;
  root.Avs = Avs;
})(typeof window === 'undefined' ? globalThis : window);
