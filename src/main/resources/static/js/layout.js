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
      '<a href="/obligacion-nueva.html" data-pagina="obligacion" class="solo-asistente">' + iconos.obligacion + '<span>Nueva obligación</span></a>' +
    '</nav>' +
    '<div class="usuario">' +
      '<div class="usuario-fila">' +
        '<span class="avatar" id="usuario-inicial"></span>' +
        '<div class="usuario-datos"><span id="usuario-correo"></span><span id="usuario-rol" class="insignia"></span></div>' +
      '</div>' +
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
  return yo;
}
