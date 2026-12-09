package br.com.bomgas.bina;

import org.junit.Test;
import static org.junit.Assert.*;

public class FlavorIdentityTest {
    @Test public void devPackageNameAndVersion() throws Exception {
        assertEquals("br.com.bomgas.bina.dev", BuildConfig.APPLICATION_ID);
        assertEquals("1.5.0-dev", BuildConfig.VERSION_NAME);
        assertEquals("Bina Coletor DEV",
                BuildContractTest.string("src/dev/res/values/strings.xml", "app_name"));
    }
}
