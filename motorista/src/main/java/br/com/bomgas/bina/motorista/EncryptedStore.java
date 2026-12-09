package br.com.bomgas.bina.motorista;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Pure Java AEAD persistence. Android supplies a non-exportable Keystore key and atomic private file. */
public final class EncryptedStore implements AccessFlow.Store {
    public interface BlobStore {
        byte[] read() throws Exception;
        void write(byte[] bytes) throws Exception;
    }
    public interface KeyProvider { SecretKey key() throws Exception; }
    private static final byte[] AAD = "br.com.bomgas.bina.motorista.dev/access-v1".getBytes(StandardCharsets.UTF_8);
    private final BlobStore blob;
    private final KeyProvider keys;
    private final Gson gson = new Gson();
    private static final class Data {
        AccessFlow.Installation installation;
        AccessFlow.Session session;
    }
    public EncryptedStore(BlobStore blob, KeyProvider keys) { this.blob = blob; this.keys = keys; }
    private Data read() throws Exception {
        byte[] bytes = blob.read();
        if (bytes == null) return new Data();
        if (bytes.length < 30 || bytes.length > 65536 || bytes[0] != 1) throw new IOException("Armazenamento seguro indisponível");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, keys.key(), new GCMParameterSpec(128, Arrays.copyOfRange(bytes, 1, 13)));
        cipher.updateAAD(AAD);
        byte[] plain = cipher.doFinal(bytes, 13, bytes.length - 13);
        try {
            Data data = gson.fromJson(new String(plain, StandardCharsets.UTF_8), Data.class);
            if (data == null || data.installation == null || data.installation.id == null
                    || !data.installation.id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
                    || data.installation.secret == null || !data.installation.secret.matches("[A-Za-z0-9_-]{43}")) {
                throw new IOException("Armazenamento seguro indisponível");
            }
            return data;
        } finally { Arrays.fill(plain, (byte) 0); }
    }
    private void write(Data data) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, keys.key());
        cipher.updateAAD(AAD);
        byte[] iv = cipher.getIV();
        if (iv.length != 12) throw new GeneralSecurityException("IV inválido");
        byte[] plain = gson.toJson(data).getBytes(StandardCharsets.UTF_8);
        try {
            byte[] encrypted = cipher.doFinal(plain);
            byte[] envelope = new byte[13 + encrypted.length];
            envelope[0] = 1;
            System.arraycopy(iv, 0, envelope, 1, 12);
            System.arraycopy(encrypted, 0, envelope, 13, encrypted.length);
            blob.write(envelope);
        } finally { Arrays.fill(plain, (byte) 0); }
    }
    @Override public synchronized AccessFlow.Installation installation() throws Exception {
        Data data = read();
        if (data.installation == null) {
            data.installation = AccessFlow.Installation.create();
            write(data);
        }
        return data.installation;
    }
    @Override public synchronized AccessFlow.Session session() throws Exception { return read().session; }
    @Override public synchronized void save(AccessFlow.Session session) throws Exception {
        Data data = read();
        if (data.installation == null) data.installation = AccessFlow.Installation.create();
        data.session = session;
        write(data);
    }
}
