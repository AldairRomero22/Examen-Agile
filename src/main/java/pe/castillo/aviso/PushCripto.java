package pe.castillo.aviso;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPrivateKeySpec;
import java.security.spec.ECPublicKeySpec;
import java.util.Arrays;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class PushCripto {

    private static final Base64.Encoder CODIFICAR = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODIFICAR = Base64.getUrlDecoder();
    private static final SecureRandom AZAR = new SecureRandom();
    private static final ECParameterSpec CURVA = curva();
    private static final int PUNTO = 65;
    private static final long VIGENCIA_SEGUNDOS = 12 * 3600;

    private PushCripto() { }

    static String[] generarClaves() throws GeneralSecurityException {
        KeyPair par = nuevoPar();
        ECPublicKey publica = (ECPublicKey) par.getPublic();
        ECPrivateKey privada = (ECPrivateKey) par.getPrivate();
        return new String[] {CODIFICAR.encodeToString(punto(publica.getW())), CODIFICAR.encodeToString(fijo(privada.getS(), 32))};
    }

    static byte[] cifrar(byte[] datos, byte[] clavePublicaNavegador, byte[] auth) throws GeneralSecurityException {
        KeyPair efimero = nuevoPar();
        byte[] publicaServidor = punto(((ECPublicKey) efimero.getPublic()).getW());
        PublicKey navegador = KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(leerPunto(clavePublicaNavegador), CURVA));
        KeyAgreement acuerdo = KeyAgreement.getInstance("ECDH");
        acuerdo.init(efimero.getPrivate());
        acuerdo.doPhase(navegador, true);
        byte[] secreto = acuerdo.generateSecret();

        byte[] infoClave = unir("WebPush: info\0".getBytes(StandardCharsets.US_ASCII), clavePublicaNavegador, publicaServidor);
        byte[] ikm = expandir(extraer(auth, secreto), infoClave, 32);
        byte[] sal = new byte[16];
        AZAR.nextBytes(sal);
        byte[] prk = extraer(sal, ikm);
        byte[] clave = expandir(prk, "Content-Encoding: aes128gcm\0".getBytes(StandardCharsets.US_ASCII), 16);
        byte[] nonce = expandir(prk, "Content-Encoding: nonce\0".getBytes(StandardCharsets.US_ASCII), 12);

        Cipher cifrador = Cipher.getInstance("AES/GCM/NoPadding");
        cifrador.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(clave, "AES"), new GCMParameterSpec(128, nonce));
        byte[] cifrado = cifrador.doFinal(unir(datos, new byte[] {2}));

        byte[] cabecera = {0, 0, 0x10, 0, (byte) PUNTO};
        return unir(sal, cabecera, publicaServidor, cifrado);
    }

    static String firmar(String audiencia, String contacto, String privadaBase64) throws GeneralSecurityException {
        String cabecera = CODIFICAR.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        long vence = System.currentTimeMillis() / 1000 + VIGENCIA_SEGUNDOS;
        String cuerpo = CODIFICAR.encodeToString(("{\"aud\":\"" + audiencia + "\",\"exp\":" + vence + ",\"sub\":\"" + contacto + "\"}")
                .getBytes(StandardCharsets.UTF_8));
        String entrada = cabecera + "." + cuerpo;
        PrivateKey privada = KeyFactory.getInstance("EC")
                .generatePrivate(new ECPrivateKeySpec(new BigInteger(1, DECODIFICAR.decode(privadaBase64)), CURVA));
        Signature firma = Signature.getInstance("SHA256withECDSAinP1363Format");
        firma.initSign(privada);
        firma.update(entrada.getBytes(StandardCharsets.US_ASCII));
        return entrada + "." + CODIFICAR.encodeToString(firma.sign());
    }

    static byte[] decodificar(String base64Url) {
        return DECODIFICAR.decode(base64Url);
    }

    private static KeyPair nuevoPar() throws GeneralSecurityException {
        KeyPairGenerator generador = KeyPairGenerator.getInstance("EC");
        generador.initialize(new ECGenParameterSpec("secp256r1"));
        return generador.generateKeyPair();
    }

    private static ECParameterSpec curva() {
        try {
            AlgorithmParameters parametros = AlgorithmParameters.getInstance("EC");
            parametros.init(new ECGenParameterSpec("secp256r1"));
            return parametros.getParameterSpec(ECParameterSpec.class);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] punto(ECPoint w) {
        return unir(new byte[] {4}, fijo(w.getAffineX(), 32), fijo(w.getAffineY(), 32));
    }

    private static ECPoint leerPunto(byte[] bytes) throws GeneralSecurityException {
        if (bytes.length != PUNTO || bytes[0] != 4) {
            throw new GeneralSecurityException("Clave pública no válida");
        }
        return new ECPoint(new BigInteger(1, Arrays.copyOfRange(bytes, 1, 33)), new BigInteger(1, Arrays.copyOfRange(bytes, 33, 65)));
    }

    private static byte[] fijo(BigInteger valor, int largo) {
        byte[] bytes = valor.toByteArray();
        byte[] resultado = new byte[largo];
        int copiar = Math.min(bytes.length, largo);
        System.arraycopy(bytes, bytes.length - copiar, resultado, largo - copiar, copiar);
        return resultado;
    }

    private static byte[] extraer(byte[] sal, byte[] material) throws GeneralSecurityException {
        return hmac(sal, material);
    }

    private static byte[] expandir(byte[] prk, byte[] info, int largo) throws GeneralSecurityException {
        return Arrays.copyOf(hmac(prk, unir(info, new byte[] {1})), largo);
    }

    private static byte[] hmac(byte[] clave, byte[] datos) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(clave, "HmacSHA256"));
        return mac.doFinal(datos);
    }

    private static byte[] unir(byte[]... partes) {
        int total = 0;
        for (byte[] parte : partes) {
            total += parte.length;
        }
        byte[] resultado = new byte[total];
        int posicion = 0;
        for (byte[] parte : partes) {
            System.arraycopy(parte, 0, resultado, posicion, parte.length);
            posicion += parte.length;
        }
        return resultado;
    }
}
