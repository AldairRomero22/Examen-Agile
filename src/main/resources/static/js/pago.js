// HU-06: ver el detalle del pago
(async () => {
  const yo = await iniciarPagina('pagos');
  const el = id => document.getElementById(id);
  const esGerente = yo.rol === 'GERENTE';

  const params = new URLSearchParams(window.location.search);
  const id = params.get('id');
  const r = await api('/api/obligaciones/' + encodeURIComponent(id || ''));
  if (!r.ok) {
    // HU-06 criterio 4
    el('no-existe').hidden = false;
    return;
  }
  let p = await r.json();

  pintar();
  pintarVerificacion();

  // Viene de "Subir voucher" en el cronograma de un préstamo
  if (params.has('cuota')) {
    mostrarAviso('Esta cuota ya está registrada como pago. Sube su voucher para verificarla.', 'ok');
  }

  // HU-06 criterio 2: a quién se paga
  el('beneficiario').textContent = p.beneficiario;
  el('ruc-pago').textContent = p.ruc ? (p.ruc.length === 11 ? 'RUC ' : 'DNI ') + p.ruc : 'Sin RUC registrado';

  // El asistente sube el comprobante del pago
  if (!esGerente) {
    el('subir').addEventListener('click', () => {
      window.location.href = '/comprobante-subir.html?id=' + p.id;
    });
  }

  // Constancia en PDF (ambos roles): incluye el comprobante y su verificación si el pago ya tiene uno
  // El asistente elige con qué tarjeta se paga; el resumen del cobro se actualiza al cambiar de tarjeta
  function dialogoPago(tarjetas) {
    return new Promise(resolver => {
      const d = document.createElement('dialog');
      d.className = 'dialogo-pago';
      d.innerHTML =
        '<div class="formulario formulario-plano">' +
          '<h2>Pagar con tarjeta</h2>' +
          '<label for="dp-tarjeta">Pagar con la tarjeta</label>' +
          '<select id="dp-tarjeta">' + tarjetas.map(t =>
            '<option value="' + t.id + '"' + (t.predeterminada ? ' selected' : '') + '>' +
              esc(t.etiqueta) + ' · ' + esc(t.alias) + (t.predeterminada ? ' (predeterminada)' : '') + '</option>').join('') +
          '</select>' +
          '<div class="caja-datos" id="dp-resumen">Cargando…</div>' +
          '<div class="acciones">' +
            '<button type="button" class="boton boton-primario" id="dp-pagar" disabled>Pagar ahora</button>' +
            '<button type="button" class="boton boton-secundario" id="dp-cancelar">Cancelar</button>' +
          '</div>' +
        '</div>';
      document.body.appendChild(d);
      const lista = d.querySelector('#dp-tarjeta');
      const resumen = d.querySelector('#dp-resumen');
      const pagar = d.querySelector('#dp-pagar');
      let cerrado = false;
      const cerrar = valor => {
        if (cerrado) return;
        cerrado = true;
        d.close();
        d.remove();
        resolver(valor);
      };
      let pedido = 0;
      async function cargarPrevia() {
        const mio = ++pedido;
        pagar.disabled = true;
        resumen.textContent = 'Cargando…';
        const rp = await api('/api/pagos-proveedor/' + p.id + '/previa?metodoId=' + encodeURIComponent(lista.value));
        const previa = await rp.json().catch(() => ({}));
        if (mio !== pedido) return;
        if (!rp.ok) {
          resumen.textContent = previa.mensaje || 'No se puede pagar con tarjeta este pago';
          return;
        }
        const aviso = previa.pasarela === 'mercadopago'
          ? 'Cobro real: el dinero llega a la cuenta de Mercado Pago del proveedor.'
          : previa.pasarela === 'culqi' ? 'Cobro real.' : 'Cobro simulado: no se carga a ninguna tarjeta.';
        resumen.innerHTML =
          'Se cobrará <strong>' + esc(formatearMonto(previa.monto)) + '</strong> a la tarjeta <strong>' + esc(previa.tarjeta) + '</strong><br>' +
          'Se paga a <strong>' + esc(previa.proveedor) + '</strong> (' + esc(previa.banco) + ' ' + esc(previa.cci) + ')<br>' + esc(aviso);
        pagar.disabled = false;
      }
      lista.addEventListener('change', cargarPrevia);
      d.addEventListener('cancel', () => cerrar(null));
      d.querySelector('#dp-cancelar').addEventListener('click', () => cerrar(null));
      pagar.addEventListener('click', () => cerrar(Number(lista.value)));
      d.showModal();
      cargarPrevia();
    });
  }

  el('pagar-ahora').addEventListener('click', async () => {
    const boton = el('pagar-ahora');
    boton.disabled = true;
    try {
      const rt = await api('/api/pagos-proveedor/tarjetas');
      const tarjetas = rt.ok ? await rt.json() : [];
      if (!tarjetas.length) {
        mostrarAviso('Aún no hay una tarjeta real registrada. El gerente debe registrarla en Tarjeta de pago', 'error');
        return;
      }
      const metodoId = await dialogoPago(tarjetas);
      if (metodoId == null) return;
      mostrarAviso('Procesando el pago…', 'info');
      const r = await api('/api/pagos-proveedor/' + p.id + '?metodoId=' + encodeURIComponent(metodoId), { method: 'POST' });
      const cuerpo = await r.json().catch(() => ({}));
      if (!r.ok) {
        mostrarAviso(cuerpo.mensaje || 'No se pudo completar el pago', 'error');
        return;
      }
      mostrarAviso('Pago realizado con tarjeta', 'ok');
      const rd = await api('/api/obligaciones/' + p.id);
      if (rd.ok) p = await rd.json();
      pintar();
      await pintarVerificacion();
    } catch (err) {
      mostrarAviso('No se pudo completar el pago. Revisa tu conexión', 'error');
    } finally {
      boton.disabled = false;
    }
  });

  el('constancia').addEventListener('click', async () => {
    const boton = el('constancia');
    boton.disabled = true;
    try {
      let comprobante = null;
      if (p.estado === 'PAGADO' || p.estado === 'OBSERVADO') {
        const rc = await api('/api/obligaciones/' + p.id + '/comprobante');
        if (rc.ok) comprobante = await rc.json();
      }
      await descargarConstancia(p, comprobante, yo.correo);
    } catch (err) {
      mostrarAviso('No se pudo generar el PDF', 'error');
    } finally {
      boton.disabled = false;
    }
  });

  el('contenido').hidden = false;

  // Pinta todo lo que depende del estado 
  function pintar() {
    // HU-06 criterio 1
    el('concepto').textContent = p.concepto;
    el('estado').innerHTML = insigniaEstado(p.estado, p.estadoEtiqueta);
    el('monto').textContent = formatearMonto(p.monto);
    const pendiente = ['POR_PAGAR', 'POR_VENCER', 'VENCIDO'].includes(p.estado);
    el('vencimiento').textContent = formatearFecha(p.fechaVencimiento) + (pendiente ? ' · ' + textoDias(p.diasParaVencer) : '');
    el('categoria').textContent = p.categoria;
    el('registrado-por').textContent = p.registradoPor;
    el('registrado-en').textContent = formatearFechaHora(p.registradoEn);
    if (p.observacion) {
      el('observacion').textContent = p.observacion;
      el('caja-observacion').hidden = false;
    }

    el('pagar-ahora').hidden = !(p.categoria === 'Proveedores' && ['POR_PAGAR', 'POR_VENCER', 'VENCIDO', 'OBSERVADO'].includes(p.estado));

    if (!esGerente) {
      el('subir').hidden = p.estado === 'PAGADO' || p.estado === 'EN_VERIFICACION';
      el('subir').textContent = p.estado === 'OBSERVADO' ? 'Subir otro comprobante' : 'Subir comprobante';
    }
    // Si el rol no tiene nada que hacer con este pago, se dice en lugar de dejar la tarjeta vacía
    const hayBoton = [...document.querySelectorAll('.acciones-pago .boton')].some(x => !x.hidden);
    el('sin-acciones').hidden = hayBoton;
  }

  // HU-09: en pagos Pagado u Observado se muestra la verificación y el enlace "Ver comprobante"
  function pintarTarjeta(t) {
    el('tarjeta-datos').textContent = t.tarjeta;
    el('tarjeta-cargo').textContent = t.cargo || '—';
    el('tarjeta-proveedor').textContent = t.proveedor;
    el('tarjeta-destino').textContent = t.banco + ' · CCI ' + t.cci;
    el('caja-tarjeta').hidden = false;
  }

  async function pintarVerificacion() {
    const tiene = p.estado === 'PAGADO' || p.estado === 'OBSERVADO';
    el('caja-verificacion').hidden = !tiene;
    el('caja-tarjeta').hidden = true;
    if (!tiene) return;
    try {
      const rt = await api('/api/pagos-proveedor/' + p.id);
      if (rt.status === 200) {
        pintarTarjeta(await rt.json());
        el('caja-verificacion').hidden = true;
        return;
      }
    } catch (err) {
    }
    el('ver-comprobante').href = '/comprobante-ver.html?id=' + p.id;
    try {
      const resp = await api('/api/obligaciones/' + p.id + '/comprobante');
      if (!resp.ok) return;
      const c = await resp.json();
      el('verif-insignia').innerHTML = c.insignia ? insigniaVerificacion(c.insignia, c.insigniaEtiqueta) : '';
      const fallas = (c.reglas || []).filter(x => !x.cumple).map(x => x.mensaje);
      el('verif-fallas').innerHTML = fallas.map(f => '<li>' + esc(f) + '</li>').join('');
      el('verif-fallas').hidden = fallas.length === 0;
    } catch (err) {
      // el enlace "Ver comprobante" sigue disponible aunque no se pueda traer el resumen
    }
  }

})();
