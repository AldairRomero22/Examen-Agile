(async () => {
  const yo = await iniciarPagina('reporte-enviar');
  if (yo.rol !== 'ASISTENTE') {
    window.location.href = '/acceso-denegado.html';
    return;
  }

  const el = id => document.getElementById(id);
  const MESES = ['enero', 'febrero', 'marzo', 'abril', 'mayo', 'junio', 'julio', 'agosto', 'setiembre', 'octubre', 'noviembre', 'diciembre'];
  let enviando = false;

  // Todos los periodos terminan en el mes actual (hora de Lima)
  const hoy = hoyIso();
  const anioActual = Number(hoy.slice(0, 4));
  const mesActual = Number(hoy.slice(5, 7));
  const claveMes = (anio, mes) => anio + '-' + String(mes).padStart(2, '0');

  function desdeDe(meses) {
    let anio = anioActual;
    let mes = mesActual - (meses - 1);
    while (mes < 1) { mes += 12; anio--; }
    return { anio, mes };
  }

  // Opciones: periodos que terminan en el mes actual, y cada uno de los últimos 12 meses por separado
  const opciones = ['<optgroup label="Periodos">',
    '<option value="p:1">Último mes</option>',
    '<option value="p:3">Últimos 3 meses</option>',
    '<option value="p:12">Último año</option>',
    '</optgroup>', '<optgroup label="Un mes en específico">'];
  for (let i = 0; i < 12; i++) {
    let anio = anioActual;
    let mes = mesActual - i;
    while (mes < 1) { mes += 12; anio--; }
    const nombre = MESES[mes - 1].charAt(0).toUpperCase() + MESES[mes - 1].slice(1) + ' ' + anio;
    opciones.push('<option value="m:' + claveMes(anio, mes) + '">' + nombre + '</option>');
  }
  opciones.push('</optgroup>');
  el('periodo').innerHTML = opciones.join('');

  /** Lo elegido, como lo pide el servidor: el mes final y cuántos meses. */
  function eleccion() {
    const [tipo, valor] = el('periodo').value.split(':');
    return tipo === 'm' ? { mes: valor, meses: 1 } : { mes: claveMes(anioActual, mesActual), meses: Number(valor) };
  }

  function pintarRango() {
    const e = eleccion();
    const fin = { anio: Number(e.mes.slice(0, 4)), mes: Number(e.mes.slice(5, 7)) };
    let inicio = fin;
    if (e.meses > 1) {
      let anio = fin.anio;
      let mes = fin.mes - (e.meses - 1);
      while (mes < 1) { mes += 12; anio--; }
      inicio = { anio, mes };
    }
    const texto = e.meses === 1
      ? MESES[fin.mes - 1] + ' de ' + fin.anio
      : MESES[inicio.mes - 1] + ' de ' + inicio.anio + ' a ' + MESES[fin.mes - 1] + ' de ' + fin.anio;
    el('rango').innerHTML = 'Se enviará el reporte de <strong>' + texto + '</strong>';
  }
  el('periodo').addEventListener('change', pintarRango);
  pintarRango();

  el('formulario').addEventListener('submit', async e => {
    e.preventDefault();
    if (enviando) return;
    enviando = true;
    el('enviar').disabled = true;
    mostrarAviso('Generando y enviando el reporte…', 'info');
    try {
      const e2 = eleccion();
      const r = await api('/api/reportes/enviar?mes=' + encodeURIComponent(e2.mes) +
        '&meses=' + encodeURIComponent(e2.meses), { method: 'POST' });
      const cuerpo = await r.json().catch(() => ({}));
      if (r.ok) {
        mostrarAviso('Reporte enviado a ' + cuerpo.destino, 'ok');
      } else {
        mostrarAviso(cuerpo.mensaje || 'No se pudo enviar el reporte', 'error');
      }
    } catch (err) {
      mostrarAviso('No se pudo enviar el reporte. Revisa tu conexión', 'error');
    } finally {
      enviando = false;
      el('enviar').disabled = false;
    }
  });
})();
