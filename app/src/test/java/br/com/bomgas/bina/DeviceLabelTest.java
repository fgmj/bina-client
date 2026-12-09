package br.com.bomgas.bina;

import org.junit.Test;
import static org.junit.Assert.*;

public class DeviceLabelTest {
    @Test public void namesTheDeviceAndEnvironmentInPlainWords() {
        assertEquals("Recepção · Produção", DeviceLabel.describe("Recepção", true, "Produção"));
        assertEquals("Recepção (sincronizando) · DEV", DeviceLabel.describe("Recepção", false, "DEV"));
        assertEquals("Aparelho sem nome · Produção", DeviceLabel.describe("", false, "Produção"));
    }
}
