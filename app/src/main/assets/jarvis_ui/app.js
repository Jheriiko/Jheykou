// Puente con la app. No borres la última línea: sin ella vuelve la pantalla original.
const $ = id => document.getElementById(id);
function onEstado(texto, ocupado) {
  $('estado').textContent = texto;
  document.body.classList.toggle('ocupado', ocupado);
  $('detener').hidden = !ocupado;
}
function onMensaje(tipo, texto) {
  const p = document.createElement('p');
  p.className = tipo;
  p.textContent = texto;
  $('chat').append(p);
  $('chat').scrollTop = $('chat').scrollHeight;
}
function onParcial(texto) { $('texto').value = texto; icono(); }
function icono() { $('enviar').textContent = $('texto').value.trim() ? '➤' : '🎙'; }
function enviar() {
  const t = $('texto').value.trim();
  if (!t) return Jarvis.escuchar();
  Jarvis.enviar(t);
  onParcial('');
}
$('enviar').onclick = enviar;
$('texto').oninput = icono;
$('texto').onkeydown = e => { if (e.key === 'Enter') enviar(); };
$('orbe').onclick = () => Jarvis.escuchar();
$('detener').onclick = () => Jarvis.detener();
document.querySelectorAll('[data-ir]').forEach(b => b.onclick = () => Jarvis.abrir(b.dataset.ir));
Jarvis.lista();
