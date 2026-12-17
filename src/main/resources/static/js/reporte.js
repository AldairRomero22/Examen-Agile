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
  let filtro = new Set();   // estados que se muestran en la tabla del mes (vacío = todos)
  const ORDEN_ESTADOS = ['VENCIDO', 'POR_VENCER', 'POR_PAGAR', 'OBSERVADO', 'EN_VERIFICACION', 'EN_ESPERA', 'PAGADO'];
  // Qué estados forman cada color de la barra
  const GRUPOS = {
    pagado: ['PAGADO'],
    pendiente: ['POR_PAGAR', 'POR_VENCER', 'OBSERVADO', 'EN_VERIFICACION', 'EN_ESPERA'],
    vencido: ['VENCIDO']
  };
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
    const mora = sumarMontos(items.map(o => ({ monto: o.mora || 0 })));
    const total = redondear(pagado + pendiente + vencido);
    return { mes: m, items, pagado, pendiente, vencido, total, mora, conMora: redondear(total + mora) };
  });

  document.getElementById('subtitulo-reporte').textContent =
    'Total de deudas de ' + nombreMes(meses[0]).toLowerCase() + ' a ' + nombreMes(meses[11]).toLowerCase() + '. Toca un mes para ver su detalle.';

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
        (hPagado > 0 ? '<rect class="g-seg g-pagado" data-grupo="pagado" x="' + n(cx - barra / 2) + '" y="' + n(base - hPagado) + '" width="' + n(barra) + '" height="' + n(hPagado) + '"/>' : '') +
        (hPendiente > 0 ? '<rect class="g-seg g-pendiente" data-grupo="pendiente" x="' + n(cx - barra / 2) + '" y="' + n(base - hPagado - hPendiente) + '" width="' + n(barra) + '" height="' + n(hPendiente) + '"/>' : '') +
        (hVencido > 0 ? '<rect class="g-seg g-vencido" data-grupo="vencido" x="' + n(cx - barra / 2) + '" y="' + n(base - hPagado - hPendiente - hVencido) + '" width="' + n(barra) + '" height="' + n(hVencido) + '"/>' : '') +
        '</g>' +
        (x.total > 0 && columna >= 34 ? '<text class="g-valor" x="' + n(cx) + '" y="' + n(base - hPagado - hPendiente - hVencido - 7) + '" text-anchor="middle">' + (columna >= 56 ? 'S/ ' : '') + compacto(x.total) + '</text>' : '') +
        '<text class="g-mes" x="' + n(cx) + '" y="' + (base + 20) + '" text-anchor="middle">' + MESES_CORTOS[Number(m) - 1].replace('.', '') + '</text>' +
        (mostrarAnio ? '<text class="g-anio" x="' + n(cx) + '" y="' + (base + 36) + '" text-anchor="middle">' + a + '</text>' : '') +
        '</g>';
    });
    svg += '</svg>';
    grafico.innerHTML = svg;

    grafico.querySelectorAll('.g-seg').forEach(seg => {
      seg.addEventListener('click', e => {
        e.stopPropagation();
        elegir(seg.closest('.g-col').dataset.mes, true, GRUPOS[seg.dataset.grupo]);
      });
    });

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
      (x.mora > 0
        ? '<span>Mora: ' + formatearMonto(x.mora) + '</span><span><strong>Total con mora: ' + formatearMonto(x.conMora) + '</strong></span>'
        : '') +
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

  function elegir(m, desdeUsuario, estados) {
    elegido = m;
    filtro = new Set(estados || []);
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


  // ---------- Gráfico del mes: una barra por obligación (monto y, encima, su mora) ----------
  const claseEstado = e => (e === 'PAGADO' ? 'g-pagado' : e === 'VENCIDO' ? 'g-vencido' : e === 'OBSERVADO' ? 'g-observado' : 'g-pendiente');
  const cortar = (t, max) => (String(t).length > max ? String(t).slice(0, max - 1) + '…' : String(t));

  function dibujarMes(items) {
    const cajaMes = document.getElementById('detalle-grafico-caja');
    const cont = document.getElementById('detalle-grafico');
    const notaMes = document.getElementById('detalle-nota');
    cajaMes.hidden = items.length === 0;
    notaMes.hidden = true;
    cont.classList.remove('listo');
    if (items.length === 0) { cont.innerHTML = ''; return; }

    const izq = 62, der = 14, arriba = 30, abajo = 58, alto = 320;
    const visible = Math.max(300, cajaMes.clientWidth - 24);
    const ancho = Math.max(visible, izq + der + items.length * 72);
    const areaAncho = ancho - izq - der;
    const areaAlto = alto - arriba - abajo;
    const col = areaAncho / items.length;
    const barra = Math.min(46, col * 0.6);
    const base = arriba + areaAlto;
    const { tope, paso } = escala(Math.max(...items.map(o => Number(o.total))));
    const y = v => arriba + areaAlto - (v / tope) * areaAlto;
    const n = v => v.toFixed(1);

    let svg = '<svg viewBox="0 0 ' + ancho + ' ' + alto + '" style="width:' + ancho + 'px;max-width:none" role="img" aria-label="Obligaciones del mes">' +
      '<defs><pattern id="patron-mora" width="6" height="6" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">' +
      '<rect width="6" height="6" fill="#ffffff"/><line x1="0" y1="0" x2="0" y2="6" stroke="#171918" stroke-width="2"/></pattern></defs>';
    for (let i = 0; i <= 4; i++) {
      const v = paso * i;
      svg += '<line class="g-linea" x1="' + izq + '" x2="' + (ancho - der) + '" y1="' + n(y(v)) + '" y2="' + n(y(v)) + '"/>' +
        '<text class="g-eje" x="' + (izq - 8) + '" y="' + n(y(v) + 4) + '" text-anchor="end">S/ ' + compacto(v) + '</text>';
    }
    items.forEach((o, i) => {
      const cx = izq + col * i + col / 2;
      const hMonto = (Number(o.monto) / tope) * areaAlto;
      const hMora = (Number(o.mora || 0) / tope) * areaAlto;
      const cima = base - hMonto - hMora;
      const dia = String(o.fechaVencimiento).slice(8, 10) + '/' + String(o.fechaVencimiento).slice(5, 7);
      svg += '<g class="g-col" tabindex="0" role="link" data-id="' + o.id + '" data-i="' + i + '" style="--i:' + Math.min(i, 12) + '"' +
        ' aria-label="' + esc(o.concepto + ': ' + formatearMonto(o.total)) + '">' +
        '<rect class="g-zona" x="' + n(cx - col / 2) + '" y="' + arriba + '" width="' + n(col) + '" height="' + n(areaAlto) + '"/>' +
        '<g class="g-barra">' +
        '<rect class="g-seg ' + claseEstado(o.estado) + '" x="' + n(cx - barra / 2) + '" y="' + n(base - hMonto) + '" width="' + n(barra) + '" height="' + n(hMonto) + '"/>' +
        (hMora > 0 ? '<rect class="g-seg g-mora" x="' + n(cx - barra / 2) + '" y="' + n(cima) + '" width="' + n(barra) + '" height="' + n(Math.max(hMora, 2)) + '"/>' : '') +
        '</g>' +
        '<text class="g-valor" x="' + n(cx) + '" y="' + n(cima - 7) + '" text-anchor="middle">S/ ' + compacto(Number(o.total)) + '</text>' +
        '<text class="g-mes" x="' + n(cx) + '" y="' + (base + 18) + '" text-anchor="middle">' + esc(cortar(o.concepto, 11)) + '</text>' +
        '<text class="g-anio" x="' + n(cx) + '" y="' + (base + 34) + '" text-anchor="middle">' + dia + '</text>' +
        '</g>';
    });
    svg += '</svg>';
    cont.innerHTML = svg;

    cont.querySelectorAll('.g-col').forEach(g => {
      const o = items[Number(g.dataset.i)];
      const abrir = () => { window.location.href = '/pago.html?id=' + o.id; };
      const mostrar = () => {
        notaMes.innerHTML =
          '<strong>' + esc(o.concepto) + '</strong>' +
          '<span>' + esc(o.beneficiario) + '</span>' +
          '<span>Vence: ' + formatearFecha(o.fechaVencimiento) + '</span>' +
          '<span>Estado: ' + esc(o.estadoEtiqueta) + '</span>' +
          '<span>Monto: ' + formatearMonto(o.monto) + '</span>' +
          (Number(o.mora) > 0 ? '<span>Mora (' + o.diasAtraso + ' días): ' + formatearMonto(o.mora) + '</span>' : '') +
          '<span><strong>Total a pagar: ' + formatearMonto(o.total) + '</strong></span>' +
          '<small>Toca para ver el pago</small>';
        notaMes.hidden = false;
        const zona = g.querySelector('.g-zona').getBoundingClientRect();
        const marco = cajaMes.getBoundingClientRect();
        const mitad = notaMes.offsetWidth / 2;
        const centro = zona.left - marco.left + zona.width / 2;
        notaMes.style.left = Math.max(mitad + 4, Math.min(marco.width - mitad - 4, centro)) + 'px';
      };
      g.addEventListener('click', abrir);
      g.addEventListener('keydown', e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); abrir(); } });
      g.addEventListener('pointerenter', mostrar);
      g.addEventListener('focus', mostrar);
      g.addEventListener('pointerleave', () => { notaMes.hidden = true; });
      g.addEventListener('blur', () => { notaMes.hidden = true; });
    });
    cont.parentElement.scrollLeft = 0;
    if (sinMovimiento) cont.classList.add('listo', 'sin-animar');
    else requestAnimationFrame(() => requestAnimationFrame(() => cont.classList.add('listo')));
  }

  function pintarDetalle(x) {
    document.getElementById('detalle-titulo').textContent = nombreMes(x.mes);
    document.getElementById('detalle-anterior').disabled = meses.indexOf(x.mes) <= 0;
    document.getElementById('detalle-siguiente').disabled = meses.indexOf(x.mes) >= meses.length - 1;
    document.getElementById('detalle-contador').textContent = plural(x.items.length, 'deuda', 'deudas') + ' · ' + formatearMonto(x.total);
    document.getElementById('detalle-cifras').innerHTML = [
      ['Total', x.total, comparar(x)], ['Pagado', x.pagado, ''], ['Pendiente', x.pendiente, ''], ['Vencido', x.vencido, '']
    ].concat(x.mora > 0 ? [['Mora', x.mora, 'Por deudas vencidas'], ['Total con mora', x.conMora, 'Monto + mora']] : []).map(([etiqueta, valor, sub]) =>
      '<div class="cifra"><span class="cifra-etiqueta">' + etiqueta + '</span><span class="cifra-valor">' + formatearMonto(valor) + '</span>' +
      (sub ? '<span class="cifra-sub">' + esc(sub) + '</span>' : '') + '</div>').join('');

    // Botones por estado: cada uno muestra cuántas deudas hay y su monto (más la mora si la tiene)
    const porEstado = new Map();
    x.items.forEach(o => {
      const e = porEstado.get(o.estado) || { etiqueta: o.estadoEtiqueta, items: [] };
      e.items.push(o);
      porEstado.set(o.estado, e);
    });
    const chip = (codigo, etiqueta, items) => {
      const activo = codigo === '' ? filtro.size === 0 : filtro.has(codigo);
      const mora = sumarMontos(items.map(o => ({ monto: o.mora || 0 })));
      return '<button type="button" class="chip' + (activo ? ' chip-activo' : '') + '" data-estado="' + codigo + '" aria-pressed="' + activo + '">' +
        esc(etiqueta) + ' <span class="chip-cantidad">' + items.length + '</span>' +
        '<span class="chip-monto">' + formatearMonto(sumarMontos(items)) + (mora > 0 ? ' + mora ' + formatearMonto(mora) : '') + '</span></button>';
    };
    const cajaEstados = document.getElementById('detalle-estados');
    cajaEstados.innerHTML = x.items.length === 0 ? '' :
      chip('', 'Todos', x.items) +
      ORDEN_ESTADOS.filter(c => porEstado.has(c)).map(c => chip(c, porEstado.get(c).etiqueta, porEstado.get(c).items)).join('');
    cajaEstados.querySelectorAll('.chip').forEach(b => b.addEventListener('click', () => {
      filtro = b.dataset.estado ? new Set([b.dataset.estado]) : new Set();
      pintarDetalle(x);
    }));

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

    const ordenadas = x.items.filter(o => filtro.size === 0 || filtro.has(o.estado)).sort((p, q) =>
      String(p.fechaVencimiento).localeCompare(String(q.fechaVencimiento)) || String(p.concepto).localeCompare(String(q.concepto)));
    dibujarMes(ordenadas);
    document.getElementById('detalle-vacio').textContent = x.items.length === 0
      ? 'No hay deudas con vencimiento en este mes' : 'Ninguna deuda con ese estado en este mes';
    document.getElementById('detalle-vacio').hidden = ordenadas.length > 0;
    document.getElementById('detalle-envoltorio').hidden = ordenadas.length === 0;
    document.getElementById('detalle-filas').innerHTML = ordenadas.map(o =>
      '<tr class="fila-click" data-id="' + o.id + '" tabindex="0">' +
        '<td data-label="Concepto"><a href="/pago.html?id=' + o.id + '">' + esc(o.concepto) + '</a></td>' +
        '<td data-label="Categoría">' + esc(o.categoria) + '</td>' +
        '<td data-label="A quién se paga">' + esc(o.beneficiario) + '</td>' +
        '<td data-label="Vence">' + formatearFecha(o.fechaVencimiento) + '</td>' +
        '<td data-label="Atraso">' + textoAtraso(o) + '</td>' +
        '<td data-label="Monto" class="num">' + formatearMonto(o.monto) + '</td>' +
        '<td data-label="Mora" class="num">' + textoMora(o) + '</td>' +
        '<td data-label="Total a pagar" class="num"><strong>' + formatearMonto(o.total) + '</strong></td>' +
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

  function irAlMes(paso) {
    const i = meses.indexOf(elegido) + paso;
    if (i >= 0 && i < meses.length) elegir(meses[i], false);
  }
  document.getElementById('detalle-anterior').addEventListener('click', () => irAlMes(-1));
  document.getElementById('detalle-siguiente').addEventListener('click', () => irAlMes(1));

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
    pendiente = setTimeout(() => {
      dibujar();
      if (elegido) pintarDetalle(resumen.find(z => z.mes === elegido));
    }, 150);
  });

  dibujar();
  const inicial = params.get('mes');
  if (inicial && meses.includes(inicial)) elegir(inicial, false);
})();
