self.addEventListener('install', () => self.skipWaiting());

self.addEventListener('activate', evento => evento.waitUntil(self.clients.claim()));

self.addEventListener('push', evento => {
  let datos = {};
  try {
    datos = evento.data ? evento.data.json() : {};
  } catch (e) {
    datos = {};
  }
  evento.waitUntil(self.registration.showNotification(datos.titulo || 'Castillo', {
    body: datos.cuerpo || 'Hay deudas que vencen hoy',
    tag: datos.tag,
    icon: '/img/favicon-192.png',
    data: { url: datos.url || '/pagos.html' }
  }));
});

self.addEventListener('notificationclick', evento => {
  evento.notification.close();
  const destino = (evento.notification.data && evento.notification.data.url) || '/pagos.html';
  evento.waitUntil(self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then(ventanas => {
    if (ventanas.length > 0) {
      return ventanas[0].focus().then(v => v.navigate(destino));
    }
    return self.clients.openWindow(destino);
  }));
});
