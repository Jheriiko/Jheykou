// Fondo animado: rejilla, partículas y anillos. Usa los colores de estilo.css.
const lienzo = document.getElementById('fondo'), g = lienzo.getContext('2d');
const puntos = Array.from({length: 34}, () => [Math.random(), Math.random(), Math.random() - .5, Math.random() - .5]);
let color = '', cuadro = 0;
function dibujar(ms) {
  // Mientras se escribe no se dibuja, para dejarle el procesador al teclado.
  if (document.activeElement && document.activeElement.id === 'texto') return siguiente();
  const t = Jarvis.animaciones() ? ms / 1000 : 0;
  const w = innerWidth, h = innerHeight;
  if (lienzo.width !== w || lienzo.height !== h) { lienzo.width = w; lienzo.height = h; }
  else g.clearRect(0, 0, w, h);
  if (cuadro++ % 50 === 0) color = getComputedStyle(document.documentElement).getPropertyValue('--acento');
  g.strokeStyle = g.fillStyle = color;
  const linea = (a, b, c, d) => { g.beginPath(); g.moveTo(a, b); g.lineTo(c, d); g.stroke(); };
  const horizonte = h * .62;
  g.globalAlpha = .25;
  for (let i = -10; i <= 10; i++) linea(w / 2 + i * w * .03, horizonte, w / 2 + i * w * .22, h);
  for (let i = 0; i < 12; i++) {
    const z = (i + (t * .6) % 1) / 12, y = horizonte + (h - horizonte) * z * z;
    linea(0, y, w, y);
  }
  g.globalAlpha = .6;
  const p = puntos.map(([x, y, a, b]) => [(((x + a * t * .02) % 1 + 1) % 1) * w, (((y + b * t * .02) % 1 + 1) % 1) * h]);
  p.forEach(([x, y], i) => {
    g.fillRect(x, y, 2, 2);
    for (const [u, v] of p.slice(i + 1)) {
      const d = Math.hypot(x - u, y - v);
      if (d < 90) { g.globalAlpha = .35 * (1 - d / 90); linea(x, y, u, v); g.globalAlpha = .6; }
    }
  });
  g.globalAlpha = .3;
  for (let i = 0; i < 4; i++) {
    const giro = t * (.4 - i * .07) * (i % 2 ? -1 : 1) + i;
    for (let k = 0; k < 3; k++) {
      g.beginPath();
      g.arc(w / 2, 110, 66 + i * 26, giro + k * 2.1, giro + k * 2.1 + 1.1);
      g.stroke();
    }
  }
  siguiente();
}
// Unos 25 cuadros por segundo para cuidar la batería.
function siguiente() { setTimeout(() => requestAnimationFrame(dibujar), 40); }
requestAnimationFrame(dibujar);
