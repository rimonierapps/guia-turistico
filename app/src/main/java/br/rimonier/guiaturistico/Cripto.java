package br.rimonier.guiaturistico;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Guarda a chave de IA dentro do armazenamento seguro do Android (Keystore),
 * criptografada com uma chave que não sai do aparelho.
 */
final class Cripto {

    private static final String ALIAS = "guia_chave_ia";
    private static final String TRANSF = "AES/GCM/NoPadding";

    private Cripto() {}

    private static SecretKey chave() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            return (SecretKey) ks.getKey(ALIAS, null);
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return kg.generateKey();
    }

    static String selar(String texto) {
        try {
            Cipher c = Cipher.getInstance(TRANSF);
            c.init(Cipher.ENCRYPT_MODE, chave());
            byte[] iv = c.getIV();
            byte[] enc = c.doFinal(texto.getBytes(StandardCharsets.UTF_8));
            byte[] junto = new byte[iv.length + enc.length];
            System.arraycopy(iv, 0, junto, 0, iv.length);
            System.arraycopy(enc, 0, junto, iv.length, enc.length);
            return Base64.encodeToString(junto, Base64.NO_WRAP);
        } catch (Exception e) {
            Log.e("cripto selar", e);
            return null;
        }
    }

    static String abrir(String codificado) throws Exception {
        byte[] junto = Base64.decode(codificado, Base64.NO_WRAP);
        int tamIv = 12;
        byte[] iv = new byte[tamIv];
        byte[] enc = new byte[junto.length - tamIv];
        System.arraycopy(junto, 0, iv, 0, tamIv);
        System.arraycopy(junto, tamIv, enc, 0, enc.length);
        Cipher c = Cipher.getInstance(TRANSF);
        c.init(Cipher.DECRYPT_MODE, chave(), new GCMParameterSpec(128, iv));
        return new String(c.doFinal(enc), StandardCharsets.UTF_8);
    }
}
