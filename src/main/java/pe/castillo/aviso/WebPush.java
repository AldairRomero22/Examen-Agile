package pe.castillo.aviso;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class WebPush {

    private final AvisoClaveRepository claves;
    private final String contacto;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private AvisoClave actual;

    public WebPush(AvisoClaveRepository claves,
                   @Value("${castillo.avisos.contacto:https://examen-agile.onrender.com}") String contacto) {
        this.claves = claves;
        this.contacto = contacto;
    }

    public synchronized AvisoClave clave() {
        if (actual == null) {
            actual = claves.findById((short) 1).orElseGet(this::crearClave);
        }
        return actual;
    }

    public int enviar(Suscripcion destino, String mensaje)
            throws IOException, InterruptedException, GeneralSecurityException {
        AvisoClave clave = clave();
        byte[] cuerpo = PushCripto.cifrar(mensaje.getBytes(StandardCharsets.UTF_8),
                PushCripto.decodificar(destino.getP256dh()), PushCripto.decodificar(destino.getAuth()));
        URI direccion = URI.create(destino.getEndpoint());
        String audiencia = direccion.getScheme() + "://" + direccion.getAuthority();
        String firma = PushCripto.firmar(audiencia, contacto, clave.getPrivada());
        HttpRequest pedido = HttpRequest.newBuilder(direccion)
                .timeout(Duration.ofSeconds(20))
                .header("Content-Encoding", "aes128gcm")
                .header("Content-Type", "application/octet-stream")
                .header("TTL", "43200")
                .header("Urgency", "high")
                .header("Authorization", "vapid t=" + firma + ", k=" + clave.getPublica())
                .POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo))
                .build();
        return http.send(pedido, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private AvisoClave crearClave() {
        try {
            String[] par = PushCripto.generarClaves();
            return claves.save(new AvisoClave(par[0], par[1]));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
