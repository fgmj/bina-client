package br.com.bomgas.bina.motorista;
import org.junit.Test;
import static org.junit.Assert.*;
public class AccessFlowTest {
    @Test public void missingConfigurationNeverStartsGoogleOrNetwork() {
        AccessFlow flow = new AccessFlow(new FailingApi(), new MemoryStore(), () -> 1000L);
        assertEquals(AccessFlow.State.CONFIGURATION, flow.login(false, n -> { fail(); return null; }).state);
    }
    @Test public void expiredSessionIsDiscardedWithoutSendingBearer() {
        MemoryStore store = new MemoryStore();
        store.session = new AccessFlow.Session("old", "Ana", 1000, 3000);
        AccessFlow flow = new AccessFlow(new FailingApi() {
            public AccessFlow.Session me(String token) { fail("Expired bearer sent"); return null; }
        }, store, () -> 1000L);
        assertEquals(AccessFlow.State.EXPIRED, flow.refresh().state);
        assertNull(store.session);
    }
    @Test public void cancelledGoogleNeverSendsLoginOrStoresSession() {
        MemoryStore store = new MemoryStore();
        AccessFlow flow = new AccessFlow(new FailingApi() {
            public AccessFlow.Challenge challenge(AccessFlow.Installation i) { return new AccessFlow.Challenge("c", "nonce", 2000); }
            public AccessFlow.Login login(AccessFlow.Installation i, AccessFlow.Challenge c, String t) { fail("Cancelled login sent"); return null; }
        }, store, () -> 1000L);
        assertEquals(AccessFlow.State.ERROR, flow.login(true, n -> { throw new java.util.concurrent.CancellationException(); }).state);
        assertNull(store.session);
    }
    @Test public void closingScreenWhileGoogleReturnsPreventsLoginAndPersistence() {
        MemoryStore store = new MemoryStore();
        AccessFlow flow = new AccessFlow(new FailingApi() {
            public AccessFlow.Challenge challenge(AccessFlow.Installation i) { return new AccessFlow.Challenge("c", "nonce", 2000); }
            public AccessFlow.Login login(AccessFlow.Installation i, AccessFlow.Challenge c, String t) { fail("Closed screen sent login"); return null; }
        }, store, () -> 1000L);
        try {
            assertEquals(AccessFlow.State.ERROR, flow.login(true, n -> { flow.close(); return "synthetic.token"; }).state);
            assertNull(store.session);
        } finally { Thread.interrupted(); }
    }
    @Test public void rotationCannotExtendAbsoluteDeadlineOrReuseOldToken() {
        for (AccessFlow.Session next : new AccessFlow.Session[] {
                new AccessFlow.Session("new", "Ana", 2500, 4000), new AccessFlow.Session("old", "Ana", 2500, 3000) }) {
            MemoryStore store = new MemoryStore();
            store.session = new AccessFlow.Session("old", "Ana", 2000, 3000);
            AccessFlow flow = new AccessFlow(new FailingApi() {
                public AccessFlow.Session rotate(String t) { assertNull(store.session); return next; }
            }, store, () -> 1000L);
            assertEquals(AccessFlow.State.LOGIN, flow.rotate().state);
            assertNull(store.session);
        }
    }
    @Test public void duplicateLoginIsBlockedWhileGoogleIsOpen() {
        MemoryStore store = new MemoryStore();
        AccessFlow flow = new AccessFlow(new FailingApi() {
            public AccessFlow.Challenge challenge(AccessFlow.Installation i) { return new AccessFlow.Challenge("c", "nonce", 2000); }
            public AccessFlow.Login login(AccessFlow.Installation i, AccessFlow.Challenge c, String t) { return new AccessFlow.Login(null, true); }
        }, store, () -> 1000L);
        assertEquals(AccessFlow.State.INSTALLATION_PENDING, flow.login(true, n -> {
            assertEquals(AccessFlow.State.BUSY, flow.login(true, ignored -> { fail(); return null; }).state);
            return "synthetic.token";
        }).state);
    }
    @Test public void installationHasIndependentUuidAnd256BitSecret() {
        AccessFlow.Installation a = AccessFlow.Installation.create();
        AccessFlow.Installation b = AccessFlow.Installation.create();
        assertTrue(a.id.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}"));
        assertTrue(a.secret.matches("[A-Za-z0-9_-]{43}"));
        assertNotEquals(a.id, b.id);
        assertNotEquals(a.secret, b.secret);
    }
    @Test public void lostRotationResponseRequiresNewLogin() throws Exception {
        MemoryStore store = new MemoryStore();
        store.session = new AccessFlow.Session("old", "Ana", 2000, 3000);
        AccessFlow flow = new AccessFlow(new FailingApi(), store, () -> 1000L);
        assertEquals(AccessFlow.State.LOGIN, flow.rotate().state);
        assertNull(store.session);
    }
    @Test public void pendingLoginUsesServerNonceAndNeverStoresBearer() throws Exception {
        MemoryStore store = new MemoryStore();
        AccessFlow.Api api = new FailingApi() {
            public AccessFlow.Challenge challenge(AccessFlow.Installation i) { return new AccessFlow.Challenge("challenge", "server-nonce", 1500); }
            public AccessFlow.Login login(AccessFlow.Installation i, AccessFlow.Challenge c, String token) {
                assertEquals("challenge", c.id);
                assertEquals("whole.synthetic.token", token);
                return new AccessFlow.Login(null, false);
            }
        };
        AccessFlow flow = new AccessFlow(api, store, () -> 1000L);
        AccessFlow.View result = flow.login(true, nonce -> {
            assertEquals("server-nonce", nonce);
            return "whole.synthetic.token";
        });
        assertEquals(AccessFlow.State.PENDING, result.state);
        assertNull(store.session);
    }
    @Test public void offlineLogoutClearsLocalSessionWithoutClaimingRemoteRevocation() throws Exception {
        MemoryStore store = new MemoryStore();
        store.session = new AccessFlow.Session("old", "Ana", 2000, 3000);
        AccessFlow flow = new AccessFlow(new FailingApi(), store, () -> 1000L);
        AccessFlow.View result = flow.logout();
        assertNull(store.session);
        assertEquals(AccessFlow.State.LOGIN, result.state);
        assertTrue(result.message.contains("não confirmada"));
    }
    @Test public void revokedSessionRemovesAccessOnMe() throws Exception {
        MemoryStore store = new MemoryStore();
        store.session = new AccessFlow.Session("old", "Ana", 2000, 3000);
        AccessFlow.Api api = new FailingApi() {
            public AccessFlow.Session me(String token) throws Exception { throw new AccessFlow.ApiFailure(401, "AUTH_INVALID", 0); }
        };
        AccessFlow flow = new AccessFlow(api, store, () -> 1000L);
        assertEquals(AccessFlow.State.EXPIRED, flow.refresh().state);
        assertNull(store.session);
    }
    @Test public void rateLimitAlsoBlocksManualRotationWithoutDiscardingSession() throws Exception {
        MemoryStore store = new MemoryStore();
        AccessFlow.Api api = new FailingApi() {
            public AccessFlow.Challenge challenge(AccessFlow.Installation i) throws Exception { throw new AccessFlow.ApiFailure(429, "RATE_LIMITED", 61000); }
        };
        AccessFlow flow = new AccessFlow(api, store, () -> 1000L);
        assertEquals(AccessFlow.State.RATE_LIMITED, flow.login(true, n -> "unused").state);
        store.session = new AccessFlow.Session("old", "Ana", 120000, 180000);
        assertEquals(AccessFlow.State.RATE_LIMITED, flow.rotate().state);
        assertNotNull(store.session);
    }
    static class MemoryStore implements AccessFlow.Store {
        AccessFlow.Session session;
        public AccessFlow.Installation installation() { return AccessFlow.Installation.create(); }
        public AccessFlow.Session session() { return session; }
        public void save(AccessFlow.Session value) { session = value; }
    }
    static class FailingApi implements AccessFlow.Api {
        public AccessFlow.Challenge challenge(AccessFlow.Installation i) throws Exception { throw new java.io.IOException(); }
        public AccessFlow.Login login(AccessFlow.Installation i, AccessFlow.Challenge c, String token) throws Exception { throw new java.io.IOException(); }
        public AccessFlow.Session me(String token) throws Exception { throw new java.io.IOException(); }
        public AccessFlow.Session rotate(String token) throws Exception { throw new java.io.IOException(); }
        public void logout(String token) throws Exception { throw new java.io.IOException(); }
    }
}
