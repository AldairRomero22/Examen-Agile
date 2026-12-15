(async () => {
  const yo = await iniciarPagina('metodos-pago');
  if (yo.rol !== 'GERENTE') {
    window.location.href = '/acceso-denegado.html';
    return;
  }

  const el = id => document.getElementById(id);
  const CAMPOS = ['alias', 'nombres', 'apellidos', 'correo', 'telefono', 'direccion', 'numero', 'vencimiento', 'cvv'];
  let config = { proveedor: 'simulado', clavePublica: '' };
  let guardando = false;

  const rc = await api('/api/metodos-pago/config');
  if (rc.ok) config = await rc.json();
  const modo = el('modo-pasarela');
  const real = config.proveedor === 'culqi' || config.proveedor === 'mercadopago';
  modo.className = 'aviso ' + (real ? 'aviso-ok' : 'aviso-info');
  modo.textContent = config.proveedor === 'mercadopago'
    ? 'Cobros reales con Mercado Pago: el dinero llega a la cuenta de Mercado Pago del proveedor.'
    : config.proveedor === 'culqi'
      ? 'Cobros reales con Culqi: los pagos se cargan de verdad a la tarjeta registrada.'
      : 'Modo simulado: no se cobra a ninguna tarjeta. Configura las llaves de Mercado Pago o de Culqi para cobrar de verdad.';
  modo.hidden = false;
  if (config.proveedor === 'culqi') {
    el('campos-tarjeta').hidden = true;
    el('ayuda-culqi').hidden = false;
    el('guardar').textContent = 'Ingresar tarjeta de forma segura';
  }

  function luhn(numero) {
    let suma = 0;
    let doble = false;
    for (let i = numero.length - 1; i >= 0; i--) {
      let d = Number(numero[i]);
      if (doble) {
        d *= 2;
        if (d > 9) d -= 9;
      }
      suma += d;
      doble = !doble;
    }
    return suma % 10 === 0;
  }

  function marcaPor(numero) {
    if (/^4/.test(numero)) return 'Visa';
    if (/^(5[1-5]|2[2-7])/.test(numero)) return 'Mastercard';
    if (/^3[47]/.test(numero)) return 'Amex';
    if (/^3(0[0-5]|[68])/.test(numero)) return 'Diners';
    return 'Tarjeta';
  }

  function leer() {
    const v = id => el(id).value.trim();
    const numero = v('numero').replace(/\D/g, '');
    const venc = v('vencimiento').match(/^(\d{1,2})\s*\/\s*(\d{2}|\d{4})$/);
    return {
      alias: v('alias'), nombres: v('nombres'), apellidos: v('apellidos'), correo: v('correo'),
      telefono: v('telefono'), direccion: v('direccion'), numero, cvv: v('cvv'),
      mes: venc ? venc[1].padStart(2, '0') : '',
      anio: venc ? (venc[2].length === 2 ? '20' + venc[2] : venc[2]) : ''
    };
  }

  function validar(d) {
    const e = {};
    if (d.alias.length < 2) e.alias = 'Escribe un alias de 2 a 60 caracteres';
    if (d.nombres.length < 2) e.nombres = 'Escribe los nombres del titular';
    if (d.apellidos.length < 2) e.apellidos = 'Escribe los apellidos del titular';
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(d.correo)) e.correo = 'Escribe un correo válido';
    if (!/^\d{7,15}$/.test(d.telefono)) e.telefono = 'Solo números, de 7 a 15 dígitos';
    if (d.direccion.length < 5) e.direccion = 'Escribe la dirección del titular';
    const conFormularioPropio = config.proveedor !== 'culqi';
    if (conFormularioPropio && (d.numero.length < 13 || d.numero.length > 19 || !luhn(d.numero))) e.numero = 'El número de tarjeta no es válido';
    const mes = Number(d.mes);
    const ahora = new Date();
    const vence = new Date(Number(d.anio), mes, 1);
    if (conFormularioPropio && (!d.mes || mes < 1 || mes > 12 || vence <= new Date(ahora.getFullYear(), ahora.getMonth(), 1))) {
      e.vencimiento = 'Escribe un vencimiento vigente, por ejemplo 08/29';
    }
    if (conFormularioPropio && !/^\d{3,4}$/.test(d.cvv)) e.cvv = 'Debe tener 3 o 4 dígitos';
    return e;
  }

  function mostrarErrores(errores) {
    CAMPOS.forEach(c => marcarError(c, errores[c] || ''));
  }

  async function tokenizar(d) {
    if (config.proveedor !== 'culqi') {
      return { tokenId: 'sim_' + Date.now(), ultimos4: d.numero.slice(-4), marca: marcaPor(d.numero), tipo: 'Tarjeta' };
    }
    throw new Error('Pasarela no disponible');
  }

  function cargarCheckoutCulqi() {
    return new Promise((resolver, rechazar) => {
      if (window.Culqi) {
        resolver();
        return;
      }
      const sc = document.createElement('script');
      sc.src = 'https://checkout.culqi.com/js/v4';
      sc.onload = () => resolver();
      sc.onerror = () => rechazar(new Error('No se pudo cargar la ventana segura de Culqi. Revisa tu conexión'));
      document.head.appendChild(sc);
    });
  }

  // Ventana segura de Culqi: la tarjeta y el CVV se escriben ahí y este sistema solo recibe el token
  async function tokenizarCulqi() {
    await cargarCheckoutCulqi();
    return new Promise((resolver, rechazar) => {
      const C = window.Culqi;
      C.publicKey = config.clavePublica;
      C.settings({ title: 'Registrar tarjeta', currency: 'PEN', amount: 100 });
      C.options({
        lang: 'es',
        installments: false,
        customButton: 'Registrar tarjeta',
        paymentMethods: { tarjeta: true, yape: false, bancaMovil: false, agente: false, billetera: false, cuotealo: false }
      });
      window.culqi = () => {
        if (C.token) {
          const t = C.token;
          C.close();
          resolver({
            tokenId: t.id,
            ultimos4: t.last_four || String(t.card_number || '').slice(-4),
            marca: (t.iin && t.iin.card_brand) || 'Tarjeta',
            tipo: (t.iin && t.iin.card_type) || 'Tarjeta'
          });
        } else {
          const err = C.error || {};
          C.close();
          rechazar(new Error(err.user_message || err.merchant_message || 'Culqi no aceptó la tarjeta'));
        }
      };
      C.open();
    });
  }

  async function guardar() {
    if (guardando) return;
    const d = leer();
    const errores = validar(d);
    mostrarErrores(errores);
    if (Object.keys(errores).length) {
      mostrarAviso('Revisa los campos marcados', 'error');
      return;
    }
    let t = null;
    if (config.proveedor === 'culqi') {
      mostrarAviso('Se abrió la ventana segura de Culqi para ingresar la tarjeta', 'info');
      try {
        t = await tokenizarCulqi();
      } catch (e) {
        mostrarAviso(e.message || 'No se pudo abrir la ventana de Culqi', 'error');
        return;
      }
    }
    guardando = true;
    el('guardar').disabled = true;
    mostrarAviso('Registrando la tarjeta…', 'info');
    try {
      if (!t) t = await tokenizar(d);
      const r = await api('/api/metodos-pago', {
        method: 'POST',
        body: JSON.stringify({
          alias: d.alias, tokenId: t.tokenId, nombres: d.nombres, apellidos: d.apellidos, correo: d.correo,
          telefono: d.telefono, direccion: d.direccion, ultimos4: t.ultimos4, marca: t.marca, tipo: t.tipo
        })
      });
      const cuerpo = await r.json().catch(() => ({}));
      if (!r.ok) {
        if (cuerpo.errores) mostrarErrores(cuerpo.errores);
        mostrarAviso(cuerpo.mensaje || 'No se pudo registrar la tarjeta', 'error');
        return;
      }
      el('formulario').reset();
      mostrarErrores({});
      mostrarAviso('Tarjeta registrada', 'ok');
      await cargar();
    } catch (e) {
      mostrarAviso(e.message || 'No se pudo registrar la tarjeta', 'error');
    } finally {
      guardando = false;
      el('guardar').disabled = false;
    }
  }

  async function cargar() {
    const r = await api('/api/metodos-pago');
    if (!r.ok) {
      mostrarAviso('No se pudieron cargar las tarjetas', 'error');
      return;
    }
    const lista = await r.json();
    el('contador').textContent = lista.length === 1 ? '1 tarjeta' : lista.length + ' tarjetas';
    el('vacio').hidden = lista.length > 0;
    el('envoltorio').hidden = lista.length === 0;
    el('filas').innerHTML = lista.map(m =>
      '<article class="tarjeta-visual' + (m.predeterminado ? ' predeterminada' : '') + '">' +
        '<div class="tv-cabecera"><span class="tv-marca">' + esc(m.marca) + '</span>' +
          (m.predeterminado ? '<span class="insignia">Predeterminada</span>' : '') + '</div>' +
        '<div class="tv-numero">•••• •••• •••• ' + esc(m.ultimos4) + '</div>' +
        '<div class="tv-datos"><span>' + esc(m.alias) + '</span><span>' + esc(m.tipo) + '</span></div>' +
        '<div class="tv-pie">' +
          (m.predeterminado ? '' : '<button type="button" class="boton boton-secundario boton-chico" data-accion="predeterminado" data-id="' + m.id + '">Usar por defecto</button>') +
          '<button type="button" class="boton boton-secundario boton-chico" data-accion="desactivar" data-id="' + m.id + '">Desactivar</button>' +
        '</div>' +
      '</article>').join('');
  }

  el('filas').addEventListener('click', async e => {
    const boton = e.target.closest('button[data-accion]');
    if (!boton) return;
    const id = boton.dataset.id;
    if (boton.dataset.accion === 'desactivar' && !window.confirm('¿Desactivar esta tarjeta? Ya no se podrá usar para pagar.')) return;
    boton.disabled = true;
    const r = await api('/api/metodos-pago/' + id + '/' + boton.dataset.accion, { method: 'POST' });
    if (!r.ok) {
      const cuerpo = await r.json().catch(() => ({}));
      mostrarAviso(cuerpo.mensaje || 'No se pudo completar la acción', 'error');
      boton.disabled = false;
      return;
    }
    mostrarAviso(boton.dataset.accion === 'desactivar' ? 'Tarjeta desactivada' : 'Tarjeta predeterminada actualizada', 'ok');
    await cargar();
  });

  el('formulario').addEventListener('submit', e => {
    e.preventDefault();
    guardar();
  });

  function cargarSdkMp() {
    return new Promise((resolver, rechazar) => {
      if (window.MercadoPago) {
        resolver();
        return;
      }
      const s = document.createElement('script');
      s.src = 'https://sdk.mercadopago.com/js/v2';
      s.onload = () => resolver();
      s.onerror = () => rechazar(new Error('No se pudo cargar Mercado Pago. Revisa tu conexión'));
      document.head.appendChild(s);
    });
  }

  async function iniciarMp() {
    el('formulario').hidden = true;
    el('form-checkout').hidden = false;
    try {
      await cargarSdkMp();
    } catch (e) {
      mostrarAviso(e.message, 'error');
      return;
    }
    const mp = new window.MercadoPago(config.clavePublica, { locale: 'es-PE' });
    const cardForm = mp.cardForm({
      amount: '10',
      iframe: true,
      form: {
        id: 'form-checkout',
        cardNumber: { id: 'form-checkout__cardNumber', placeholder: '0000 0000 0000 0000' },
        expirationDate: { id: 'form-checkout__expirationDate', placeholder: 'MM/AA' },
        securityCode: { id: 'form-checkout__securityCode', placeholder: 'CVV' },
        cardholderName: { id: 'form-checkout__cardholderName', placeholder: 'Titular' },
        issuer: { id: 'form-checkout__issuer', placeholder: 'Banco emisor' },
        installments: { id: 'form-checkout__installments', placeholder: 'Cuotas' },
        identificationType: { id: 'form-checkout__identificationType', placeholder: 'Tipo de documento' },
        identificationNumber: { id: 'form-checkout__identificationNumber', placeholder: 'Número de documento' },
        cardholderEmail: { id: 'form-checkout__cardholderEmail', placeholder: 'correo@ejemplo.com' }
      },
      callbacks: {
        onFormMounted: error => {
          if (error) mostrarAviso('No se pudo preparar el formulario de la tarjeta', 'error');
        },
        onSubmit: async event => {
          event.preventDefault();
          if (guardando) return;
          const alias = el('mp-alias').value.trim();
          if (alias.length < 2) {
            mostrarAviso('Escribe un alias de 2 a 60 caracteres', 'error');
            return;
          }
          const datos = cardForm.getCardFormData();
          if (!datos.token) {
            mostrarAviso('Mercado Pago no pudo leer la tarjeta. Revisa los datos', 'error');
            return;
          }
          guardando = true;
          el('guardar-mp').disabled = true;
          mostrarAviso('Registrando la tarjeta…', 'info');
          try {
            const r = await api('/api/metodos-pago/mp', {
              method: 'POST',
              body: JSON.stringify({ alias, token: datos.token, correo: datos.cardholderEmail })
            });
            const cuerpo = await r.json().catch(() => ({}));
            if (!r.ok) {
              mostrarAviso(cuerpo.mensaje || 'No se pudo registrar la tarjeta', 'error');
              return;
            }
            mostrarAviso('Tarjeta registrada', 'ok');
            await cargar();
            window.setTimeout(() => window.location.reload(), 1500);
          } catch (e) {
            mostrarAviso('No se pudo registrar la tarjeta. Revisa tu conexión', 'error');
          } finally {
            guardando = false;
            el('guardar-mp').disabled = false;
          }
        }
      }
    });
  }

  if (config.proveedor === 'mercadopago') {
    iniciarMp();
  }
  el('numero').addEventListener('input', () => {
    const digitos = el('numero').value.replace(/\D/g, '').slice(0, 19);
    el('numero').value = digitos.replace(/(.{4})/g, '$1 ').trim();
  });

  await cargar();
})();
