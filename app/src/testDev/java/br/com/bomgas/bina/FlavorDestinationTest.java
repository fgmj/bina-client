package br.com.bomgas.bina;

import org.junit.Test;
import static org.junit.Assert.*;

public class FlavorDestinationTest {
    @Test public void everyApiOfThisBuildGoesToDevelopment() {
        EnvironmentConfig active = EnvironmentConfig.active();
        assertEquals("https://bina-dsv.bomgas.com.br/api/eventos", active.eventsUrl());
        assertEquals("https://bina-dsv.bomgas.com.br/api/origens", active.sourcesUrl());
        assertEquals("https://bina-dsv.bomgas.com.br/api/localizacoes", LocationUpload.url(active));
        assertEquals("DEV", active.label());
    }

    @Test public void updaterAsksOnlyTheDevChannel() {
        assertEquals("https://bina-dsv.bomgas.com.br/api/app/version?canal=dev",
                UpdatePolicy.endpoint(EnvironmentConfig.active()));
    }
}
