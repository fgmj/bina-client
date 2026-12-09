package br.com.bomgas.bina;

import org.junit.Test;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import static org.junit.Assert.*;

/** The installed app offers no way, in code or on screen, to point at another server or channel. */
public class FixedEnvironmentContractTest {
    @Test public void theOnlyPublicDestinationFactoryIsTheBuildOne() {
        List<String> factories = new ArrayList<>();
        for (Method method : EnvironmentConfig.class.getDeclaredMethods()) {
            if (Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()))
                factories.add(method.getName());
        }
        assertEquals(Collections.singletonList("active"), factories);
    }

    @Test public void settingsStorageHasNoEnvironmentOverride() {
        for (Method method : AppSettings.class.getDeclaredMethods()) {
            assertFalse(method.getName(), method.getName().matches("select|localAddress|localPort"));
        }
    }

    @Test public void settingsScreenShowsEnvironmentUrlAndVersionReadOnly() throws Exception {
        NodeList views = BuildContractTest.xml("src/main/res/layout/activity_settings.xml").getElementsByTagName("*");
        List<String> editable = new ArrayList<>();
        java.util.Map<String, String> ids = new java.util.HashMap<>();
        for (int i = 0; i < views.getLength(); i++) {
            Element view = (Element) views.item(i);
            String id = view.getAttribute("android:id").replace("@+id/", "");
            if (!id.isEmpty()) ids.put(id, view.getTagName());
            if (view.getTagName().endsWith("EditText")) editable.add(id);
            assertFalse(view.getTagName(), view.getTagName().matches(".*(RadioGroup|RadioButton|Spinner)"));
        }
        assertEquals(Collections.singletonList("deviceName"), editable);
        for (String id : new String[]{"environmentName", "serverUrl", "appVersion"})
            assertEquals(id, "TextView", ids.get(id));
        for (String id : new String[]{"testSettings", "locationSwitch", "checkUpdates", "saveSettings"})
            assertTrue(id, ids.containsKey(id));
    }

    @Test public void applicationForbidsCleartextTraffic() throws Exception {
        Element application = (Element) BuildContractTest.xml("src/main/AndroidManifest.xml")
                .getElementsByTagName("application").item(0);
        assertEquals("false", application.getAttribute("android:usesCleartextTraffic"));
        // The referenced policy overrides the attribute above on Android 7+, so it must forbid it too.
        NodeList policy = BuildContractTest.xml("src/main/res/xml/network_security_config.xml")
                .getElementsByTagName("*");
        for (int i = 0; i < policy.getLength(); i++)
            assertNotEquals("true", ((Element) policy.item(i)).getAttribute("cleartextTrafficPermitted"));
    }
}
