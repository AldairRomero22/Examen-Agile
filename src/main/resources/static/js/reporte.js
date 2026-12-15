(async () => {
  const yo = await iniciarPagina('reporte');
  if (yo.rol !== 'GERENTE') {
    window.location.href = '/acceso-denegado.html';
    return;
  }

  const params = new URLSearchParams(window.location.search);
  const caja = document.getElementById('grafico-caja');
  const grafico = document.getElementById('grafico');
  const nota = document.getElementById('grafico-nota');
  const detalle = document.getElementById('detalle');
  const sinMovimiento = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  let elegido = '';
  let primeraVez = true;

  const r = await api('/api/obligaciones?mes=todos');
  document.getElementById('cargando').hidden = true;
  if (!r.ok) {
    mostrarAviso('No se pudo cargar el reporte', 'error');
    return;
  }
  const todos = await r.json();
  document.getElementById('contenido-reporte').hidden = false;

  const hoy = hoyIso().slice(0, 7);
  const meses = [];
  let anio = Number(hoy.slice(0, 4));
  let mes = Number(hoy.slice(5, 7));
  for (let i = 0; i < 12; i++) {
    meses.unshift(anio + '-' + String(mes).padStart(2, '0'));
    mes--;
    if (mes === 0) { mes = 12; anio--; }
  }

  const mesDe = o => String(o.fechaVencimiento).slice(0, 7);
  const redondear = v => Math.round(v * 100) / 100;
  const plural = (n, uno, varios) => n + ' ' + (n === 1 ? uno : varios);

  const resumen = meses.map(m => {
    const items = todos.filter(o => mesDe(o) === m);
    const pagado = sumarMontos(items.filter(o => o.estado === 'PAGADO'));
    const vencido = sumarMontos(items.filter(o => o.estado === 'VENCIDO'));
    const pendiente = sumarMontos(items.filter(o => o.estado !== 'PAGADO' && o.estado !== 'VENCIDO'));
    return { mes: m, items, pagado, pendiente, vencido, total: redondear(pagado + pendiente + vencido) };
  });

  document.getElementById('subtitulo-reporte').textContent =
    'Total de deudas de ' + nombreMes(meses[0]).toLowerCase() + ' a ' + nombreMes(meses[11]).toLowerCase() + '. Toca un mes para ver su detalle.';

  const suma = clave => redondear(resumen.reduce((t, x) => t + x[clave], 0));
  const cantidad = resumen.reduce((t, x) => t + x.items.length, 0);
  const mayor = resumen.reduce((p, x) => (x.total > p.total ? x : p), resumen[0]);
  const porcentajePagado = suma('total') > 0 ? Math.round(suma('pagado') * 100 / suma('total')) : 0;

  document.getElementById('cifras').innerHTML = [
    ['Total del último año', formatearMonto(suma('total')), plural(cantidad, 'deuda', 'deudas')],
    ['Pagado', formatearMonto(suma('pagado')), porcentajePagado + '% del total'],
    ['Pendiente', formatearMonto(redondear(suma('pendiente') + suma('vencido'))), suma('vencido') > 0 ? formatearMonto(suma('vencido')) + ' vencido' : (100 - porcentajePagado) + '% del total'],
    ['Mes más alto', mayor.total > 0 ? nombreMes(mayor.mes) : '—', mayor.total > 0 ? formatearMonto(mayor.total) : 'Sin deudas']
  ].map(([etiqueta, valor, sub]) =>
    '<div class="cifra"><span class="cifra-etiqueta">' + esc(etiqueta) + '</span>' +
    '<span class="cifra-valor">' + esc(valor) + '</span>' +
    '<span class="cifra-sub">' + esc(sub) + '</span></div>').join('');

  const compacto = v => (v >= 1000
    ? (v / 1000).toFixed(v >= 10000 ? 0 : 1).replace(/\.0$/, '') + 'k'
    : String(Math.round(v)));

  function escala(maximo) {
    if (maximo <= 0) return { tope: 100, paso: 25 };
    const crudo = maximo / 4;
    const magnitud = Math.pow(10, Math.floor(Math.log10(crudo)));
    const factor = [1, 2, 2.5, 5, 10].find(f => f * magnitud >= crudo);
    return { tope: factor * magnitud * 4, paso: factor * magnitud };
  }

  function dibujar() {
    const ancho = Math.max(320, Math.min(960, caja.clientWidth || 960));
    const angosto = ancho < 560;
    const alto = angosto ? 300 : 380;
    const izq = angosto ? 52 : 76;
    const der = 12;
    const arriba = 30;
    const abajo = 54;
    const areaAncho = ancho - izq - der;
    const areaAlto = alto - arriba - abajo;
    const columna = areaAncho / 12;
    const barra = Math.min(52, columna * 0.64);
    const base = arriba + areaAlto;
    const { tope, paso } = escala(Math.max(...resumen.map(x => x.total)));
    const y = v => arriba + areaAlto - (v / tope) * areaAlto;
    const n = v => v.toFixed(1);

    let svg = '<svg class="' + (angosto ? 'angosto' : '') + '" viewBox="0 0 ' + ancho + ' ' + alto + '" role="img" aria-label="Total de deudas por mes de los últimos 12 meses">';
    for (let i = 0; i <= 4; i++) {
      const v = paso * i;
      svg += '<line class="g-linea" x1="' + izq + '" x2="' + (ancho - der) + '" y1="' + n(y(v)) + '" y2="' + n(y(v)) + '"/>' +
        '<text class="g-eje" x="' + (izq - 8) + '" y="' + n(y(v) + 4) + '" text-anchor="end">S/ ' + compacto(v) + '</text>';
    }
    resumen.forEach((x, i) => {
      const cx = izq + columna * i + columna / 2;
      const hPagado = (x.pagado / tope) * areaAlto;
      const hPendiente = (x.pendiente / tope) * areaAlto;
      const hVencido = (x.vencido / tope) * areaAlto;
      const [a, m] = x.mes.split('-');
      const mostrarAnio = i === 0 || m === '01';
      svg += '<g class="g-col' + (x.mes === elegido ? ' activo' : '') + '" tabindex="0" role="button" data-mes="' + x.mes + '"' +
        ' aria-label="' + esc(nombreMes(x.mes) + ': ' + formatearMonto(x.total)) + '" style="--i:' + i + '">' +
        '<rect class="g-zona" x="' + n(cx - columna / 2) + '" y="' + arriba + '" width="' + n(columna) + '" height="' + n(areaAlto) + '"/>' +
        '<g class="g-barra">' +
        (hPagado > 0 ? '<rect class="g-seg g-pagado" x="' + n(cx - barra / 2) + '" y="' + n(base - hPagado) + '" width="' + n(barra) + '" height="' + n(hPagado) + '"/>' : '') +
        (hPendiente > 0 ? '<rect class="g-seg g-pendiente" x="' + n(cx - barra / 2) + '" y="' + n(base - hPagado - hPendiente) + '" width="' + n(barra) + '" height="' + n(hPendiente) + '"/>' : '') +
        (hVencido > 0 ? '<rect class="g-seg g-vencido" x="' + n(cx - barra / 2) + '" y="' + n(base - hPagado - hPendiente - hVencido) + '" width="' + n(barra) + '" height="' + n(hVencido) + '"/>' : '') +
        '</g>' +
        (x.total > 0 && columna >= 34 ? '<text class="g-valor" x="' + n(cx) + '" y="' + n(base - hPagado - hPendiente - hVencido - 7) + '" text-anchor="middle">' + (columna >= 56 ? 'S/ ' : '') + compacto(x.total) + '</text>' : '') +
        '<text class="g-mes" x="' + n(cx) + '" y="' + (base + 20) + '" text-anchor="middle">' + MESES_CORTOS[Number(m) - 1].replace('.', '') + '</text>' +
        (mostrarAnio ? '<text class="g-anio" x="' + n(cx) + '" y="' + (base + 36) + '" text-anchor="middle">' + a + '</text>' : '') +
        '</g>';
    });
    svg += '</svg>';
    grafico.innerHTML = svg;

    grafico.querySelectorAll('.g-col').forEach(g => {
      g.addEventListener('click', () => elegir(g.dataset.mes, true));
      g.addEventListener('keydown', e => {
        if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); elegir(g.dataset.mes, true); }
      });
      g.addEventListener('pointerenter', () => mostrarNota(g));
      g.addEventListener('focus', () => mostrarNota(g));
      g.addEventListener('pointerleave', ocultarNota);
      g.addEventListener('blur', ocultarNota);
    });

    if (primeraVez && !sinMovimiento) {
      requestAnimationFrame(() => requestAnimationFrame(() => grafico.classList.add('listo')));
    } else {
      grafico.classList.add('listo', 'sin-animar');
    }
    primeraVez = false;
  }

  function mostrarNota(g) {
    const x = resumen.find(z => z.mes === g.dataset.mes);
    nota.innerHTML =
      '<strong>' + esc(nombreMes(x.mes)) + '</strong>' +
      '<span>Total: ' + formatearMonto(x.total) + '</span>' +
      '<span><i class="leyenda-color leyenda-pagado"></i>Pagado: ' + formatearMonto(x.pagado) + '</span>' +
      '<span><i class="leyenda-color leyenda-pendiente"></i>Pendiente: ' + formatearMonto(x.pendiente) + '</span>' +
      '<span><i class="leyenda-color leyenda-vencido"></i>Vencido: ' + formatearMonto(x.vencido) + '</span>' +
      '<small>' + plural(x.items.length, 'deuda', 'deudas') + ' · toca para ver el detalle</small>';
    nota.hidden = false;
    const zona = g.querySelector('.g-zona').getBoundingClientRect();
    const marco = caja.getBoundingClientRect();
    const mitad = nota.offsetWidth / 2;
    const centro = zona.left - marco.left + zona.width / 2;
    nota.style.left = Math.max(mitad + 4, Math.min(marco.width - mitad - 4, centro)) + 'px';
    nota.style.top = Math.max(4, zona.top - marco.top + 6) + 'px';
  }

  function irA(elemento, margen) {
    if (window.castilloLenis) {
      requestAnimationFrame(() => {
        window.castilloLenis.resize();
        window.castilloLenis.scrollTo(elemento, { offset: margen });
      });
    } else {
      elemento.scrollIntoView({ behavior: sinMovimiento ? 'auto' : 'smooth', block: 'start' });
    }
  }

  function ocultarNota() {
    nota.hidden = true;
  }

  function elegir(m, desdeUsuario) {
    elegido = m;
    grafico.querySelectorAll('.g-col').forEach(g => g.classList.toggle('activo', g.dataset.mes === m));
    detalle.hidden = false;
    pintarDetalle(resumen.find(x => x.mes === m));
    document.getElementById('detalle-pdf').href = '/api/reportes/mensual.pdf?mes=' + m;
    actualizarEnvio();
    history.replaceState(null, '', '/reporte.html?mes=' + m);
    if (desdeUsuario) irA(detalle, -16);
  }

  function actualizarEnvio() {
    const x = resumen.find(z => z.mes === elegido);
    const periodo = Number(document.getElementById('detalle-periodo').value) || 1;
    const sinDeudas = periodo === 1 && (!x || x.items.length === 0);
    enviar.disabled = enviando || sinDeudas;
    enviar.textContent = enviando ? 'Enviando…' : 'Enviar por correo';
    enviar.title = sinDeudas ? 'Este mes no tiene deudas: no hay nada que enviar' : '';
  }

  function emergentePantalla(estado, titulo, texto) {
    const icono = document.getElementById('emergente-icono');
    document.getElementById('emergente-titulo').textContent = titulo;
    document.getElementById('emergente-texto').textContent = texto;
    document.getElementById('emergente-giro').hidden = estado !== 'cargando';
    icono.hidden = estado === 'cargando';
    icono.className = 'emergente-icono emergente-' + estado;
    icono.textContent = estado === 'ok' ? '✓' : '!';
    cerrarEmergente.hidden = estado === 'cargando';
    emergente.hidden = false;
    if (estado !== 'cargando') cerrarEmergente.focus();
  }

  function comparar(x) {
    let a = Number(x.mes.slice(0, 4));
    let m = Number(x.mes.slice(5, 7)) - 1;
    if (m === 0) { m = 12; a--; }
    const anterior = a + '-' + String(m).padStart(2, '0');
    const previo = sumarMontos(todos.filter(o => mesDe(o) === anterior));
    const nombre = nombreMes(anterior).split(' de ')[0].toLowerCase();
    if (previo === 0) return x.total === 0 ? '' : 'Sin deudas en ' + nombre;
    const dif = redondear(x.total - previo);
    if (dif === 0) return 'Igual que ' + nombre;
    const pct = Math.round(Math.abs(dif) * 100 / previo);
    return (dif > 0 ? '+' : '−') + formatearMonto(Math.abs(dif)) + ' (' + (dif > 0 ? '+' : '−') + pct + '%) vs ' + nombre;
  }

  function pintarDetalle(x) {
    document.getElementById('detalle-titulo').textContent = nombreMes(x.mes);
    document.getElementById('detalle-contador').textContent = plural(x.items.length, 'deuda', 'deudas') + ' · ' + formatearMonto(x.total);
    document.getElementById('detalle-cifras').innerHTML = [
      ['Total', x.total, comparar(x)], ['Pagado', x.pagado, ''], ['Pendiente', x.pendiente, ''], ['Vencido', x.vencido, '']
    ].map(([etiqueta, valor, sub]) =>
      '<div class="cifra"><span class="cifra-etiqueta">' + etiqueta + '</span><span class="cifra-valor">' + formatearMonto(valor) + '</span>' +
      (sub ? '<span class="cifra-sub">' + esc(sub) + '</span>' : '') + '</div>').join('');

    const porCategoria = new Map();
    x.items.forEach(o => {
      const actual = porCategoria.get(o.categoria) || { items: [] };
      actual.items.push(o);
      porCategoria.set(o.categoria, actual);
    });
    const categorias = [...porCategoria.entries()]
      .map(([nombre, v]) => ({ nombre, n: v.items.length, total: sumarMontos(v.items) }))
      .sort((p, q) => q.total - p.total);
    const maximo = categorias.length ? categorias[0].total : 0;
    document.getElementById('detalle-categorias').innerHTML = categorias.map(c =>
      '<div class="cat-fila"><span class="cat-nombre">' + esc(c.nombre) + ' <small>' + plural(c.n, 'deuda', 'deudas') + '</small></span>' +
      '<span class="cat-barra"><i style="width:' + (maximo > 0 ? Math.max(2, Math.round(c.total * 100 / maximo)) : 0) + '%"></i></span>' +
      '<span class="cat-monto">' + formatearMonto(c.total) + '</span></div>').join('');

    const ordenadas = [...x.items].sort((p, q) =>
      String(p.fechaVencimiento).localeCompare(String(q.fechaVencimiento)) || String(p.concepto).localeCompare(String(q.concepto)));
    document.getElementById('detalle-vacio').hidden = ordenadas.length > 0;
    document.getElementById('detalle-envoltorio').hidden = ordenadas.length === 0;
    document.getElementById('detalle-filas').innerHTML = ordenadas.map(o =>
      '<tr class="fila-click" data-id="' + o.id + '" tabindex="0">' +
        '<td data-label="Concepto"><a href="/pago.html?id=' + o.id + '">' + esc(o.concepto) + '</a></td>' +
        '<td data-label="Categoría">' + esc(o.categoria) + '</td>' +
        '<td data-label="A quién se paga">' + esc(o.beneficiario) + '</td>' +
        '<td data-label="Vence">' + formatearFecha(o.fechaVencimiento) + '</td>' +
        '<td data-label="Monto" class="num">' + formatearMonto(o.monto) + '</td>' +
        '<td data-label="Estado">' + insigniaEstado(o.estado, o.estadoEtiqueta) + '</td>' +
      '</tr>').join('');
    document.querySelectorAll('#detalle-filas .fila-click').forEach(fila => {
      const abrir = () => { window.location.href = '/pago.html?id=' + fila.dataset.id; };
      fila.addEventListener('click', abrir);
      fila.addEventListener('keydown', e => { if (e.key === 'Enter') abrir(); });
    });
  }

  const enviar = document.getElementById('detalle-enviar');
  const emergente = document.getElementById('emergente');
  const cerrarEmergente = document.getElementById('emergente-cerrar');
  let enviando = false;

  cerrarEmergente.addEventListener('click', () => { emergente.hidden = true; });
  document.addEventListener('keydown', e => {
    if (e.key === 'Escape' && !emergente.hidden && !cerrarEmergente.hidden) emergente.hidden = true;
  });

  document.getElementById('detalle-periodo').addEventListener('change', actualizarEnvio);

  enviar.addEventListener('click', async () => {
    if (!elegido || enviar.disabled) return;
    const mesElegido = elegido;
    const periodo = Number(document.getElementById('detalle-periodo').value) || 1;
    const texto = periodo === 1 ? nombreMes(mesElegido) : 'los ' + periodo + ' meses hasta ' + nombreMes(mesElegido).toLowerCase();
    enviando = true;
    actualizarEnvio();
    emergentePantalla('cargando', 'Enviando correo…', 'Generando el reporte de ' + texto + ' y enviándolo.');
    try {
      const respuesta = await api('/api/reportes/enviar?mes=' + mesElegido + '&meses=' + periodo, { method: 'POST' });
      const cuerpo = await respuesta.json().catch(() => ({}));
      if (respuesta.ok) {
        emergentePantalla('ok', 'Correo enviado', 'El reporte de ' + texto + ' se envió a ' + cuerpo.destino + '.');
      } else {
        emergentePantalla('error', 'No se pudo enviar', cuerpo.mensaje || 'Intenta de nuevo en unos minutos.');
      }
    } catch (e) {
      emergentePantalla('error', 'No se pudo enviar', 'Revisa tu conexión e intenta de nuevo.');
    }
    enviando = false;
    actualizarEnvio();
  });

  document.getElementById('detalle-cerrar').addEventListener('click', () => {
    elegido = '';
    detalle.hidden = true;
    grafico.querySelectorAll('.g-col').forEach(g => g.classList.remove('activo'));
    history.replaceState(null, '', '/reporte.html');
    irA(caja, -80);
  });

  let pendiente = 0;
  window.addEventListener('resize', () => {
    clearTimeout(pendiente);
    pendiente = setTimeout(dibujar, 150);
  });

  dibujar();
  const inicial = params.get('mes');
  if (inicial && meses.includes(inicial)) elegir(inicial, false);
})();
