package br.com.bomgas.bina.motorista;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.KeyStore;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

public final class AndroidSecureStore {
    private static final String ALIAS = "motorista-access-v1";
    private AndroidSecureStore() { }
    public static AccessFlow.Store create(Context context) {
        AtomicFile file = new AtomicFile(new File(context.getNoBackupFilesDir(), "access-v1.bin"));
        return new EncryptedStore(new EncryptedStore.BlobStore() {
            public byte[] read() throws Exception {
                if (!file.getBaseFile().exists() && !new File(file.getBaseFile() + ".bak").exists()) return null;
                try (FileInputStream input = file.openRead()) {
                    if (input.getChannel().size() > 65536) throw new IOException("Armazenamento seguro indisponível");
                    java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
                    byte[] buffer = new byte[2048]; int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (output.size() + count > 65536) throw new IOException("Armazenamento seguro indisponível");
                        output.write(buffer, 0, count);
                    }
                    return output.toByteArray();
                }
            }
            public void write(byte[] bytes) throws Exception {
                FileOutputStream output = null;
                try {
                    output = file.startWrite();
                    output.write(bytes);
                    file.finishWrite(output);
                } catch (Exception error) {
                    if (output != null) file.failWrite(output);
                    throw new IOException("Falha no armazenamento seguro");
                }
            }
        }, AndroidSecureStore::key);
    }
    private static synchronized SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).setKeySize(256).build());
        return generator.generateKey();
    }
}
