package br.com.bomgas.bina;

import org.junit.Test;
import java.io.File;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import static org.junit.Assert.*;

/** Build and resource contract shared by both flavors; Gradle runs it from the module directory. */
public class BuildContractTest {
    @Test public void bothFlavorsShipCollectorRelease150() {
        assertEquals(21, BuildConfig.VERSION_CODE);
        assertTrue(BuildConfig.VERSION_NAME, BuildConfig.VERSION_NAME.startsWith("1.5.0"));
    }

    @Test public void fileProviderStaysUniquePerInstalledPackage() throws Exception {
        NodeList providers = xml("src/main/AndroidManifest.xml").getElementsByTagName("provider");
        assertEquals(1, providers.getLength());
        Element provider = (Element) providers.item(0);
        assertEquals("${applicationId}.updates", provider.getAttribute("android:authorities"));
        assertEquals("false", provider.getAttribute("android:exported"));
    }

    static org.w3c.dom.Document xml(String path) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new File(path));
    }

    static String string(String path, String name) throws Exception {
        NodeList strings = xml(path).getElementsByTagName("string");
        for (int i = 0; i < strings.getLength(); i++) {
            Element item = (Element) strings.item(i);
            if (name.equals(item.getAttribute("name"))) return item.getTextContent();
        }
        return null;
    }
}
