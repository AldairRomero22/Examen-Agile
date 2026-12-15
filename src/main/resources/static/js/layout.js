// Menú lateral común a todas las pantallas internas (diseño Fortress Neo-Editorial).
// En celular y tablet vertical se vuelve una barra superior con el botón "Menú".
// Uso en cada página: <header id="barra"></header> ... const yo = await iniciarPagina('panel');
async function iniciarPagina(activa) {
  // Navegación fluida: si ya conocemos al usuario (guardado en esta pestaña), el menú se dibuja
  // al instante y se confirma con el servidor en segundo plano. Si algo cambió, se recarga.
  let guardado = null;
  try { guardado = JSON.parse(sessionStorage.getItem('castillo_yo') || 'null'); } catch (e) { guardado = null; }
  const yo = guardado || await usuarioActual();
  if (!guardado) {
    try { sessionStorage.setItem('castillo_yo', JSON.stringify({ correo: yo.correo, rol: yo.rol })); } catch (e) { /* sin almacenamiento: no pasa nada */ }
  }

  const icono = (trazos) =>
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + trazos + '</svg>';
  const iconos = {
    panel: icono('<rect x="3" y="3" width="7" height="9"/><rect x="14" y="3" width="7" height="5"/><rect x="14" y="12" width="7" height="9"/><rect x="3" y="16" width="7" height="5"/>'),
    pagos: icono('<path d="M8 6h12M8 12h12M8 18h12"/><path d="M3.5 6h.01M3.5 12h.01M3.5 18h.01"/>'),
    obligacion: icono('<circle cx="12" cy="12" r="9"/><path d="M12 8v8M8 12h8"/>'),
    prestamos: icono('<path d="M3 21h18M5 21V10M19 21V10M9 21V10M15 21V10M2 10l10-6 10 6z"/>'),
    reporte: icono('<path d="M4 20V11M10 20V4M16 20v-6M22 20H2"/>'),
    tarjeta: icono('<rect x="3" y="5" width="18" height="14" rx="2"/><path d="M3 10h18M7 15h4"/>'),
    proveedores: icono('<path d="M3 21V8l9-5 9 5v13"/><path d="M9 21v-6h6v6"/>'),
    menu: icono('<path d="M4 7h16M4 12h16M4 17h16"/>')
  };

  const barra = document.getElementById('barra');
  barra.className = 'barra';
  barra.innerHTML =
    '<div class="marca-bloque">' +
      '<span class="logo-c">C</span>' +
      '<div><span class="marca">Castillo</span><span class="marca-sub">Control de pagos</span></div>' +
    '</div>' +
    '<button type="button" class="barra-abrir" id="barra-abrir" aria-expanded="false" aria-controls="barra-cuerpo">' + iconos.menu + '<span>Menú</span></button>' +
    '<div class="barra-cuerpo" id="barra-cuerpo">' +
    '<div class="menu-titulo">Menú principal</div>' +
    '<nav class="menu" aria-label="Menú principal">' +
      '<a href="/panel.html" data-pagina="panel">' + iconos.panel + '<span>Panel</span></a>' +
      '<a href="/pagos.html" data-pagina="pagos">' + iconos.pagos + '<span>Pagos</span></a>' +
      '<a href="/prestamos.html" data-pagina="prestamos">' + iconos.prestamos + '<span>Préstamos</span></a>' +
      '<a href="/reporte.html" data-pagina="reporte" class="solo-gerente">' + iconos.reporte + '<span>Reporte</span></a>' +
      '<a href="/metodos-pago.html" data-pagina="metodos-pago" class="solo-gerente">' + iconos.tarjeta + '<span>Tarjeta de pago</span></a>' +
      '<a href="/proveedores.html" data-pagina="proveedores" class="solo-asistente">' + iconos.proveedores + '<span>Proveedores</span></a>' +
      '<a href="/reporte-enviar.html" data-pagina="reporte-enviar" class="solo-asistente">' + iconos.reporte + '<span>Enviar reporte</span></a>' +
      '<a href="/obligacion-nueva.html" data-pagina="obligacion" class="solo-asistente">' + iconos.obligacion + '<span>Nueva obligación</span></a>' +
    '</nav>' +
    '<div class="usuario">' +
      '<div class="usuario-fila">' +
        '<span class="avatar" id="usuario-inicial"></span>' +
        '<div class="usuario-datos"><span id="usuario-correo"></span><span id="usuario-rol" class="insignia"></span></div>' +
      '</div>' +
      '<button type="button" class="boton boton-secundario" id="boton-avisos" hidden>Activar avisos</button>' +
      '<button type="button" class="boton boton-secundario" id="boton-salir">Cerrar sesión</button>' +
    '</div>' +
    '</div>';

  // En pantallas chicas el menú se abre y se cierra con el botón "Menú" (o con Escape)
  const abrir = document.getElementById('barra-abrir');
  const cerrarMenu = () => { barra.classList.remove('barra-abierta'); abrir.setAttribute('aria-expanded', 'false'); };
  abrir.addEventListener('click', () => {
    const abierta = barra.classList.toggle('barra-abierta');
    abrir.setAttribute('aria-expanded', String(abierta));
    document.dispatchEvent(new CustomEvent('castillo:menu', { detail: { abierta } }));
  });
  document.addEventListener('keydown', e => {
    if (e.key === 'Escape' && barra.classList.contains('barra-abierta')) { cerrarMenu(); abrir.focus(); }
  });
  window.matchMedia('(min-width: 901px)').addEventListener('change', e => { if (e.matches) cerrarMenu(); });

  document.getElementById('usuario-correo').textContent = yo.correo;
  document.getElementById('usuario-inicial').textContent = (yo.correo || '?').charAt(0).toUpperCase();
  document.getElementById('usuario-rol').textContent = yo.rol === 'GERENTE' ? 'Gerente' : 'Asistente';
  document.getElementById('boton-salir').addEventListener('click', () => {
    try { sessionStorage.removeItem('castillo_yo'); } catch (e) { /* nada */ }
    cerrarSesion();
  });
  const enlace = barra.querySelector('[data-pagina="' + activa + '"]');
  if (enlace) {
    enlace.classList.add('activo');
    enlace.setAttribute('aria-current', 'page');
  }

  // HU-01 criterio 3: el gerente solo consulta. Todo elemento con la clase "solo-asistente"
  // (crear, editar, subir comprobante) se quita para él. El servidor además rechaza esas acciones.
  if (yo.rol === 'GERENTE') {
    document.querySelectorAll('.solo-asistente').forEach(el => el.remove());
  } else {
    // HU-10: poner en espera y liberar son solo del gerente
    document.querySelectorAll('.solo-gerente').forEach(el => el.remove());
  }
  if (guardado) {
    usuarioActual().then(real => {
      if (real.correo !== guardado.correo || real.rol !== guardado.rol) {
        try { sessionStorage.setItem('castillo_yo', JSON.stringify({ correo: real.correo, rol: real.rol })); } catch (e) { /* nada */ }
        window.location.reload();
      }
    }).catch(() => {});
  }
  iniciarAvisos();
  return yo;
}

function iniciarAvisos() {
  const boton = document.getElementById('boton-avisos');
  if (!boton || !('Notification' in window) || !('serviceWorker' in navigator)) return;
  const CLAVE = 'castillo_avisos';
  const CADA_MS = 5 * 60 * 1000;
  let registro = null;
  let remoto = false;

  function vistos() {
    try {
      const guardado = JSON.parse(localStorage.getItem(CLAVE) || '{}');
      return guardado.fecha === hoyIso() ? guardado.ids : [];
    } catch (e) { return []; }
  }

  function recordar(ids) {
    try { localStorage.setItem(CLAVE, JSON.stringify({ fecha: hoyIso(), ids })); } catch (e) { return; }
  }

  function pintar() {
    boton.hidden = false;
    if (Notification.permission === 'granted') {
      boton.textContent = 'Avisos activados';
      boton.disabled = true;
    } else if (Notification.permission === 'denied') {
      boton.textContent = 'Avisos bloqueados';
      boton.disabled = true;
      boton.title = 'Act\u00edvalos desde los permisos del navegador';
    } else {
      boton.textContent = 'Activar avisos';
      boton.disabled = false;
    }
  }

  function aBytes(base64Url) {
    const relleno = '='.repeat((4 - base64Url.length % 4) % 4);
    const binario = atob((base64Url + relleno).replace(/-/g, '+').replace(/_/g, '/'));
    return Uint8Array.from(binario, c => c.charCodeAt(0));
  }

  function mismaClave(suscripcion, bytes) {
    const actual = new Uint8Array((suscripcion.options && suscripcion.options.applicationServerKey) || []);
    return actual.length === bytes.length && actual.every((v, i) => v === bytes[i]);
  }

  async function suscribirPush() {
    if (!registro || !('PushManager' in window)) return false;
    try {
      const rc = await api('/api/avisos/clave');
      if (!rc.ok) return false;
      const bytes = aBytes((await rc.json()).publica);
      let suscripcion = await registro.pushManager.getSubscription();
      if (suscripcion && !mismaClave(suscripcion, bytes)) {
        await suscripcion.unsubscribe();
        suscripcion = null;
      }
      if (!suscripcion) {
        suscripcion = await registro.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: bytes });
      }
      const r = await api('/api/avisos/suscribir', { method: 'POST', body: JSON.stringify(suscripcion.toJSON()) });
      return r.ok;
    } catch (e) { return false; }
  }

  async function revisar() {
    if (remoto || Notification.permission !== 'granted' || !registro) return;
    let lista;
    try {
      const r = await api('/api/obligaciones/urgentes');
      if (!r.ok) return;
      lista = await r.json();
    } catch (e) { return; }
    const ya = vistos();
    const nuevas = lista.filter(o => o.diasParaVencer === 0 && o.estado !== 'PAGADO' && !ya.includes(o.id));
    if (nuevas.length === 0) return;
    if (nuevas.length <= 3) {
      for (const o of nuevas) {
        await registro.showNotification('Hoy vence una deuda', {
          body: o.concepto + ' - ' + o.beneficiario + ' - ' + formatearMonto(o.monto),
          tag: 'castillo-' + o.id,
          icon: '/img/favicon-192.png',
          data: { url: '/pagos.html' }
        });
      }
    } else {
      await registro.showNotification('Hoy vencen ' + nuevas.length + ' deudas', {
        body: 'Total ' + formatearMonto(sumarMontos(nuevas)),
        tag: 'castillo-resumen',
        icon: '/img/favicon-192.png',
        data: { url: '/pagos.html' }
      });
    }
    recordar(ya.concat(nuevas.map(o => o.id)));
  }

  async function activar() {
    remoto = await suscribirPush();
    revisar();
  }

  boton.addEventListener('click', async () => {
    await Notification.requestPermission();
    pintar();
    if (Notification.permission === 'granted') {
      mostrarAviso('Avisos activados: te avisaremos cuando una deuda venza hoy', 'ok');
      activar();
    }
  });

  navigator.serviceWorker.register('/sw.js').then(() => navigator.serviceWorker.ready).then(async r => {
    registro = r;
    if (Notification.permission === 'granted') await activar();
    setInterval(revisar, CADA_MS);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) revisar(); });
  }).catch(() => {});
  pintar();
}
