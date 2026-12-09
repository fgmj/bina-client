package br.com.bomgas.bina;

import org.junit.Test;
import static org.junit.Assert.*;

public class FlavorDestinationTest {
    @Test public void everyApiOfThisBuildGoesToProduction() {
        EnvironmentConfig active = EnvironmentConfig.active();
        assertEquals("https://bina.bomgas.com.br/api/eventos", active.eventsUrl());
        assertEquals("https://bina.bomgas.com.br/api/origens", active.sourcesUrl());
        assertEquals("https://bina.bomgas.com.br/api/localizacoes", LocationUpload.url(active));
        assertEquals("Produção", active.label());
    }

    @Test public void updaterAsksOnlyTheProdChannel() {
        assertEquals("https://bina.bomgas.com.br/api/app/version?canal=prod",
                UpdatePolicy.endpoint(EnvironmentConfig.active()));
    }
}
