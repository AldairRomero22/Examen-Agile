(async () => {
  const yo = await iniciarPagina('reporte-enviar');
  if (yo.rol !== 'ASISTENTE') {
    window.location.href = '/acceso-denegado.html';
    return;
  }

  const el = id => document.getElementById(id);
  let enviando = false;

  // Por defecto, el mes anterior (el que se reporta normalmente)
  const hoy = new Date();
  const anterior = new Date(hoy.getFullYear(), hoy.getMonth() - 1, 1);
  el('mes').value = anterior.getFullYear() + '-' + String(anterior.getMonth() + 1).padStart(2, '0');

  el('formulario').addEventListener('submit', async e => {
    e.preventDefault();
    if (enviando) return;
    const mes = el('mes').value;
    if (!/^\d{4}-\d{2}$/.test(mes)) {
      mostrarAviso('Elige el mes del reporte', 'error');
      return;
    }
    enviando = true;
    el('enviar').disabled = true;
    mostrarAviso('Generando y enviando el reporte…', 'info');
    try {
      const r = await api('/api/reportes/enviar?mes=' + encodeURIComponent(mes) + '&meses=' + encodeURIComponent(el('periodo').value), { method: 'POST' });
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
