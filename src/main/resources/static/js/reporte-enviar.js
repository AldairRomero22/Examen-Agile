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

  // Un mes en específico: calendario de meses, desde enero del año pasado hasta el mes actual
  const entrada = el('mes-elegido');
  entrada.max = claveMes(anioActual, mesActual);
  entrada.min = claveMes(anioActual - 1, 1);
  entrada.value = entrada.max;

  /** Lo elegido, como lo pide el servidor: el mes final y cuántos meses. */
  function eleccion() {
    if (el('periodo').value === 'm') {
      return { mes: /^\d{4}-\d{2}$/.test(entrada.value) ? entrada.value : entrada.max, meses: 1 };
    }
    return { mes: claveMes(anioActual, mesActual), meses: Number(el('periodo').value.split(':')[1]) };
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
  el('periodo').addEventListener('change', () => {
    el('bloque-mes').hidden = el('periodo').value !== 'm';
    pintarRango();
  });
  entrada.addEventListener('change', pintarRango);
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
