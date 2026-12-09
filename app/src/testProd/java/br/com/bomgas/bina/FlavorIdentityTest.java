package br.com.bomgas.bina;

import org.junit.Test;
import java.io.File;
import static org.junit.Assert.*;

public class FlavorIdentityTest {
    @Test public void prodPackageNameAndVersion() throws Exception {
        assertEquals("br.com.bomgas.bina", BuildConfig.APPLICATION_ID);
        assertEquals("1.5.0", BuildConfig.VERSION_NAME);
        assertEquals("Bina Coletor",
                BuildContractTest.string("src/main/res/values/strings.xml", "app_name"));
        assertFalse(new File("src/prod/res/values/strings.xml").exists());
    }
}
