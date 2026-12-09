package br.com.bomgas.bina.motorista;

import org.junit.Test;
import static org.junit.Assert.*;

public class CredentialAttemptTest {
    @Test public void tokenCanBeConsumedOnlyOnceEvenWhenCallbackIsRetained() throws Exception {
        CredentialAttempt attempt = new CredentialAttempt();
        attempt.accept("synthetic.id.token");
        assertEquals("synthetic.id.token", attempt.await());
        attempt.accept("late.id.token");
        assertThrows(Exception.class, attempt::await);
    }
    @Test public void closedScreenRejectsLateGoogleResult() {
        CredentialAttempt attempt = new CredentialAttempt();
        attempt.close();
        attempt.accept("late.id.token");
        assertThrows(Exception.class, attempt::await);
    }
    @Test public void googleCancellationDoesNotBecomeAToken() {
        CredentialAttempt attempt = new CredentialAttempt();
        attempt.reject();
        assertThrows(Exception.class, attempt::await);
    }
}
