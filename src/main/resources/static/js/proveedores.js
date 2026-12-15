(async () => {
  const yo = await iniciarPagina('proveedores');
  if (yo.rol !== 'ASISTENTE') {
    window.location.href = '/acceso-denegado.html';
    return;
  }

  const el = id => document.getElementById(id);
  const CAMPOS = ['nombre', 'documento', 'banco', 'cci'];
  let guardando = false;

  function mostrarErrores(errores) {
    CAMPOS.forEach(c => marcarError(c, errores[c] || ''));
  }

  async function cargar() {
    const r = await api('/api/proveedores');
    if (!r.ok) {
      mostrarAviso('No se pudieron cargar los proveedores', 'error');
      return;
    }
    const lista = await r.json();
    el('contador').textContent = lista.length === 1 ? '1 proveedor' : lista.length + ' proveedores';
    el('vacio').hidden = lista.length > 0;
    el('envoltorio').hidden = lista.length === 0;
    el('filas').innerHTML = lista.map(p =>
      '<tr>' +
        '<td data-label="Proveedor">' + esc(p.nombre) + '</td>' +
        '<td data-label="RUC o DNI">' + (p.documento.length === 11 ? 'RUC ' : 'DNI ') + esc(p.documento) + '</td>' +
        '<td data-label="Banco">' + esc(p.banco) + '</td>' +
        '<td data-label="CCI">' + esc(p.cci) + '</td>' +
        '<td data-label="Mercado Pago">' + (p.mpConectado
          ? '<span class="insignia">Conectado</span> '
          : '<span>Sin conectar</span> ') +
          '<button type="button" class="boton boton-secundario boton-chico" data-mp="' + p.id + '">' +
          (p.mpConectado ? 'Nuevo enlace' : 'Copiar enlace') + '</button></td>' +
        '<td data-label="Acciones"><button type="button" class="boton boton-secundario boton-chico" data-id="' + p.id + '">Quitar</button></td>' +
      '</tr>').join('');
  }

  async function guardar() {
    if (guardando) return;
    guardando = true;
    el('guardar').disabled = true;
    mostrarErrores({});
    try {
      const r = await api('/api/proveedores', {
        method: 'POST',
        body: JSON.stringify({
          nombre: el('nombre').value.trim(), documento: el('documento').value.trim(),
          banco: el('banco').value.trim(), cci: el('cci').value.trim()
        })
      });
      const cuerpo = await r.json().catch(() => ({}));
      if (!r.ok) {
        const errores = cuerpo.errores || (cuerpo.campo ? { [cuerpo.campo]: cuerpo.mensaje } : {});
        mostrarErrores(errores);
        mostrarAviso(cuerpo.mensaje || 'No se pudo guardar el proveedor', 'error');
        return;
      }
      el('formulario').reset();
      mostrarAviso('Proveedor guardado', 'ok');
      await cargar();
    } catch (e) {
      mostrarAviso('No se pudo guardar el proveedor. Revisa tu conexión', 'error');
    } finally {
      guardando = false;
      el('guardar').disabled = false;
    }
  }

  el('filas').addEventListener('click', async e => {
    const mp = e.target.closest('button[data-mp]');
    if (mp) {
      mp.disabled = true;
      try {
        const r = await api('/api/proveedores/' + mp.dataset.mp + '/mp/enlace');
        const cuerpo = await r.json().catch(() => ({}));
        if (!r.ok) {
          mostrarAviso(cuerpo.mensaje || 'No se pudo generar el enlace', 'error');
          return;
        }
        try {
          await navigator.clipboard.writeText(cuerpo.url);
          mostrarAviso('Enlace copiado. Envíalo al proveedor: al abrirlo autoriza su cuenta de Mercado Pago', 'ok');
        } catch (err) {
          window.prompt('Copia este enlace y envíalo al proveedor:', cuerpo.url);
        }
      } finally {
        mp.disabled = false;
      }
      return;
    }
    const boton = e.target.closest('button[data-id]');
    if (!boton) return;
    if (!window.confirm('¿Quitar este proveedor? Sus deudas ya no se podrán pagar con tarjeta hasta registrarlo de nuevo.')) return;
    boton.disabled = true;
    const r = await api('/api/proveedores/' + boton.dataset.id + '/desactivar', { method: 'POST' });
    if (!r.ok) {
      const cuerpo = await r.json().catch(() => ({}));
      mostrarAviso(cuerpo.mensaje || 'No se pudo quitar el proveedor', 'error');
      boton.disabled = false;
      return;
    }
    mostrarAviso('Proveedor quitado', 'ok');
    await cargar();
  });

  el('formulario').addEventListener('submit', e => {
    e.preventDefault();
    guardar();
  });

  await cargar();
})();
