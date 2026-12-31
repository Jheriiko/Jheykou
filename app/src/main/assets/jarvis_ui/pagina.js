// Acciones, Memoria y Ajustes dentro de la pantalla editable.
// Para cambiar su estilo usa #pagina en estilo.css.
(() => {
  const estilo = document.createElement('style');
  estilo.textContent = '#pagina{position:fixed;inset:0;z-index:5;background:#020711;overflow-y:auto;padding:14px}'
    + '#pagina div{display:flex;flex-wrap:wrap;align-items:center;gap:8px;margin-bottom:8px;padding:12px;'
    + 'background:rgba(8,30,56,.85);border-left:3px solid var(--acento,#38e8ff);white-space:pre-wrap}'
    + '#pagina span{flex:1}#pagina button{border-radius:4px;text-align:left}';
  document.head.prepend(estilo);
  const boton = (texto, accion) => {
    const b = document.createElement('button');
    b.textContent = texto;
    b.onclick = accion;
    return b;
  };
  const caja = document.createElement('section');
  caja.id = 'pagina';
  caja.hidden = true;
  document.body.append(caja);
  window.onPagina = json => {
    caja.hidden = !json;
    if (!json) return;
    caja.replaceChildren(boton('← Volver', () => caja.hidden = true));
    for (const fila of JSON.parse(json)) {
      const div = document.createElement('div');
      if (fila.t) {
        const s = document.createElement('span');
        s.textContent = fila.t;
        div.append(s);
      }
      fila.b.forEach(b => div.append(boton(b.t, () => Jarvis.tocar(b.i))));
      caja.append(div);
    }
  };
  const nav = document.querySelector('nav');
  if (nav && !nav.querySelector('[data-ir="chat"]')) nav.prepend(boton('🎵', () => Jarvis.reproductor()));
  else if (nav) nav.querySelector('[data-ir="chat"]').onclick = () => Jarvis.reproductor();
  // app.js también asigna los data-ir; este botón debe seguir abriendo el reproductor.
})();
