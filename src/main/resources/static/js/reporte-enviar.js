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

  function pintarRango() {
    const meses = Number(el('periodo').value);
    const d = desdeDe(meses);
    const texto = meses === 1
      ? MESES[mesActual - 1] + ' de ' + anioActual
      : MESES[d.mes - 1] + ' de ' + d.anio + ' a ' + MESES[mesActual - 1] + ' de ' + anioActual;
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
      const r = await api('/api/reportes/enviar?mes=' + encodeURIComponent(claveMes(anioActual, mesActual)) +
        '&meses=' + encodeURIComponent(el('periodo').value), { method: 'POST' });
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
