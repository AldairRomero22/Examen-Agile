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
  function cargarSdkMp() {
    return new Promise((resolver, rechazar) => {
      if (window.MercadoPago) {
        resolver();
        return;
      }
      const sc = document.createElement('script');
      sc.src = 'https://sdk.mercadopago.com/js/v2';
      sc.onload = () => resolver();
      sc.onerror = () => rechazar(new Error('No se pudo cargar Mercado Pago. Revisa tu conexión'));
      document.head.appendChild(sc);
    });
  }

  // Devuelve { metodoId } o, la primera vez con un proveedor, { metodoId, token, correo } del formulario seguro
  function dialogoPago(tarjetas) {
    return new Promise(resolver => {
      const d = document.createElement('dialog');
      d.className = 'dialogo-pago';
      d.innerHTML =
        '<form class="formulario formulario-plano" id="dp-form" novalidate>' +
          '<h2>Pagar con tarjeta</h2>' +
          '<label for="dp-tarjeta">Pagar con la tarjeta</label>' +
          '<select id="dp-tarjeta">' + tarjetas.map(t =>
            '<option value="' + t.id + '"' + (t.predeterminada ? ' selected' : '') + '>' +
              esc(t.etiqueta) + ' · ' + esc(t.alias) + (t.predeterminada ? ' (predeterminada)' : '') + '</option>').join('') +
          '</select>' +
          '<div class="caja-datos" id="dp-resumen">Cargando…</div>' +
          '<div id="dp-nueva" hidden>' +
            '<div class="nota-segura" role="note"><div><strong>Primera vez con este proveedor.</strong> ' +
              'Ingresa la tarjeta una sola vez, con su CVV: Mercado Pago la guarda en la cuenta del proveedor y los siguientes pagos serán de un clic. ' +
              'Este sistema nunca ve ni guarda estos datos.</div></div>' +
            '<label>Número de tarjeta *</label><div id="dpmp__cardNumber" class="campo-mp"></div>' +
            '<div class="fila-campos"><div><label>Vencimiento (MM/AA) *</label><div id="dpmp__expirationDate" class="campo-mp"></div></div>' +
            '<div><label>CVV *</label><div id="dpmp__securityCode" class="campo-mp"></div></div></div>' +
            '<label for="dpmp__cardholderName">Nombre como figura en la tarjeta *</label>' +
            '<input id="dpmp__cardholderName" type="text" maxlength="60" autocomplete="off">' +
            '<div class="fila-campos"><div><label for="dpmp__identificationType">Tipo de documento *</label><select id="dpmp__identificationType"></select></div>' +
            '<div><label for="dpmp__identificationNumber">Número de documento *</label><input id="dpmp__identificationNumber" type="text" inputmode="numeric" maxlength="20" autocomplete="off"></div></div>' +
            '<label for="dpmp__cardholderEmail">Correo del titular *</label>' +
            '<input id="dpmp__cardholderEmail" type="email" maxlength="120" autocomplete="off">' +
            '<div hidden><select id="dpmp__issuer"></select><select id="dpmp__installments"></select></div>' +
          '</div>' +
          '<div class="acciones">' +
            '<button type="submit" class="boton boton-primario" id="dp-pagar" disabled>Pagar ahora</button>' +
            '<button type="button" class="boton boton-secundario" id="dp-cancelar">Cancelar</button>' +
          '</div>' +
        '</form>';
      document.body.appendChild(d);
      const form = d.querySelector('#dp-form');
      const lista = d.querySelector('#dp-tarjeta');
      const resumen = d.querySelector('#dp-resumen');
      const pagar = d.querySelector('#dp-pagar');
      const nueva = d.querySelector('#dp-nueva');
      let cerrado = false;
      let pedirTarjeta = false;
      let cardForm = null;
      const cerrar = valor => {
        if (cerrado) return;
        cerrado = true;
        d.close();
        d.remove();
        resolver(valor);
      };

      async function prepararFormulario(clave, monto) {
        try {
          await cargarSdkMp();
        } catch (e) {
          resumen.textContent = e.message;
          return false;
        }
        if (cardForm) return true;
        const mp = new window.MercadoPago(clave, { locale: 'es-PE' });
        cardForm = mp.cardForm({
          amount: String(monto),
          iframe: true,
          form: {
            id: 'dp-form',
            cardNumber: { id: 'dpmp__cardNumber', placeholder: '0000 0000 0000 0000' },
            expirationDate: { id: 'dpmp__expirationDate', placeholder: 'MM/AA' },
            securityCode: { id: 'dpmp__securityCode', placeholder: 'CVV' },
            cardholderName: { id: 'dpmp__cardholderName' },
            issuer: { id: 'dpmp__issuer' },
            installments: { id: 'dpmp__installments' },
            identificationType: { id: 'dpmp__identificationType' },
            identificationNumber: { id: 'dpmp__identificationNumber' },
            cardholderEmail: { id: 'dpmp__cardholderEmail' }
          },
          callbacks: {
            onFormMounted: error => {
              if (error) resumen.textContent = 'No se pudo preparar el formulario de la tarjeta';
            },
            onSubmit: event => {
              event.preventDefault();
              const datos = cardForm.getCardFormData();
              if (!datos.token) {
                resumen.textContent = 'Mercado Pago no pudo leer la tarjeta. Revisa los datos';
                return;
              }
              cerrar({ metodoId: Number(lista.value), token: datos.token, correo: datos.cardholderEmail,
                dispositivo: window.MP_DEVICE_SESSION_ID || '', documentoTipo: datos.identificationType,
                documento: datos.identificationNumber, titular: document.getElementById('dpmp__cardholderName').value });
            }
          }
        });
        return true;
      }

      let pedido = 0;
      async function cargarPrevia() {
        const mio = ++pedido;
        pagar.disabled = true;
        nueva.hidden = true;
        pedirTarjeta = false;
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
          (previa.mora > 0 ? 'Incluye la deuda ' + esc(formatearMonto(previa.capital)) + ' + mora ' + esc(formatearMonto(previa.mora)) + '<br>' : '') +
          'Se paga a <strong>' + esc(previa.proveedor) + '</strong> (' + esc(previa.banco) + ' ' + esc(previa.cci) + ')<br>' + esc(aviso);
        if (previa.pedirTarjeta) {
          nueva.hidden = false;
          const listo = await prepararFormulario(previa.clavePublica, previa.monto);
          if (mio !== pedido || !listo) return;
          pedirTarjeta = true;
        }
        pagar.disabled = false;
      }
      lista.addEventListener('change', cargarPrevia);
      // Sin formulario seguro (tarjeta ya guardada o cobro simulado) se envía directo
      form.addEventListener('submit', e => {
        if (pedirTarjeta) return;
        e.preventDefault();
        e.stopImmediatePropagation();
        if (!pagar.disabled) cerrar({ metodoId: Number(lista.value) });
      }, true);
      d.addEventListener('cancel', () => cerrar(null));
      d.querySelector('#dp-cancelar').addEventListener('click', () => cerrar(null));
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
      const eleccion = await dialogoPago(tarjetas);
      if (eleccion == null) return;
      mostrarAviso('Procesando el pago…', 'info');
      const opciones = { method: 'POST' };
      if (eleccion.token) {
        opciones.body = JSON.stringify({ token: eleccion.token, correo: eleccion.correo, dispositivo: eleccion.dispositivo,
          documentoTipo: eleccion.documentoTipo, documento: eleccion.documento, titular: eleccion.titular });
      }
      const r = await api('/api/pagos-proveedor/' + p.id + '?metodoId=' + encodeURIComponent(eleccion.metodoId), opciones);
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
    // Mora estimada (referencial): solo en pagos vencidos
    const mora = el('mora');
    if (p.diasAtraso > 0) {
      mora.textContent = p.diasAtraso + (p.diasAtraso === 1 ? ' día' : ' días') + ' de atraso · mora estimada ' +
        formatearMonto(p.moraEstimada) + ' (' + p.tasaMoraAnual + '% anual simple, referencial)';
      mora.hidden = false;
    } else {
      mora.hidden = true;
    }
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
    el('tarjeta-monto').textContent = formatearMonto(t.monto) + (t.mora > 0 ? ' (incluye mora de ' + formatearMonto(t.mora) + ')' : '');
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
