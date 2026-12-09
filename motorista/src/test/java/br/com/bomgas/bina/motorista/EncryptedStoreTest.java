package br.com.bomgas.bina.motorista;
import org.junit.Test;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import static org.junit.Assert.*;
public class EncryptedStoreTest {
    @Test public void tamperingAndDifferentKeyFailClosed() throws Exception {
        Blob blob = new Blob(); SecretKey key = key();
        EncryptedStore store = new EncryptedStore(blob, () -> key);
        store.installation();
        SecretKey other = key();
        assertThrows(Exception.class, () -> new EncryptedStore(blob, () -> other).session());
        blob.value[blob.value.length - 1] ^= 1;
        assertThrows(Exception.class, store::session);
    }
    static class Blob implements EncryptedStore.BlobStore {
        byte[] value;
        public byte[] read() { return value; }
        public void write(byte[] bytes) { value = bytes; }
    }
    static SecretKey key() throws Exception { KeyGenerator generator = KeyGenerator.getInstance("AES"); generator.init(256); return generator.generateKey(); }
    @Test public void encryptedPersistenceSurvivesReopenAndLogoutPreservesInstallation() throws Exception {
        Blob blob = new Blob(); SecretKey key = key();
        EncryptedStore store = new EncryptedStore(blob, () -> key);
        AccessFlow.Installation installation = store.installation();
        store.save(new AccessFlow.Session(HttpApiTest.OPAQUE, "Ana Sintética", 2000, 3000));
        String raw = new String(blob.value, StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains(installation.secret));
        assertFalse(raw.contains(HttpApiTest.OPAQUE));
        assertFalse(raw.contains("Ana"));
        EncryptedStore reopened = new EncryptedStore(blob, () -> key);
        assertEquals(installation.id, reopened.installation().id);
        assertEquals(installation.secret, reopened.installation().secret);
        assertEquals(HttpApiTest.OPAQUE, reopened.session().token);
        reopened.save(null);
        assertNull(new EncryptedStore(blob, () -> key).session());
        assertEquals(installation.id, reopened.installation().id);
    }
}
