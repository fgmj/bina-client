package br.com.bomgas.bina.motorista;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import static org.junit.Assert.*;

public class HttpApiTest {
    @Test public void rateLimitedHtmlKeepsCooldownOverTransportAndFlow() throws Exception {
        assertRateLimitedCooldown("<html>Too many requests</html>");
    }
    @Test public void rateLimitedEmptyBodyKeepsCooldownOverTransportAndFlow() throws Exception {
        assertRateLimitedCooldown("");
    }
    @Test public void rateLimitedInvalidJsonKeepsCooldownOverTransportAndFlow() throws Exception {
        for (String body : new String[] {"null", "{invalid"}) assertRateLimitedCooldown(body);
    }
    @Test public void rateLimitedRotationDiscardsBearerAndKeepsReloginCooldown() throws Exception {
        try (Fixture server = new Fixture(429, "Retry-After: 120\r\n", "<html>Too many requests</html>");
             HttpApi api = server.api()) {
            AccessFlowTest.MemoryStore store = new AccessFlowTest.MemoryStore();
            store.session = new AccessFlow.Session(OPAQUE, "Ana", Long.MAX_VALUE - 1, Long.MAX_VALUE);
            AccessFlow flow = new AccessFlow(api, store, System::currentTimeMillis);
            long before = System.currentTimeMillis();
            AccessFlow.View result = flow.rotate();
            assertEquals(AccessFlow.State.LOGIN, result.state);
            assertNull(store.session);
            assertTrue(result.retryAt >= before + 120000);
            assertTrue(result.retryAt <= System.currentTimeMillis() + 120000);
            assertEquals(AccessFlow.State.RATE_LIMITED, flow.login(true, nonce -> {
                fail("Google must not run during cooldown"); return "unused.synthetic.token";
            }).state);
            assertEquals(AccessFlow.State.RATE_LIMITED, flow.rotate().state);
            assertEquals(result.retryAt, flow.refresh().retryAt);
            assertTrue(server.received().startsWith("POST /api/motorista/v1/auth/rotate "));
            server.socket.setSoTimeout(150);
            assertThrows(SocketTimeoutException.class, server.socket::accept);
        }
    }
    @Test public void untrustedErrorBodiesNeverDisableOrAuthorizeAccess() throws Exception {
        for (int status : new int[] {404, 500, 503}) {
            for (String body : new String[] {"", "<html>ACCESS_DISABLED remote detail</html>", "null", "{invalid"}) {
                try (Fixture server = new Fixture(status, "", body); HttpApi api = server.api()) {
                    AccessFlowTest.MemoryStore store = new AccessFlowTest.MemoryStore();
                    store.session = new AccessFlow.Session(OPAQUE, "Ana", Long.MAX_VALUE - 1, Long.MAX_VALUE);
                    AccessFlow flow = new AccessFlow(api, store, System::currentTimeMillis);
                    AccessFlow.View result = flow.refresh();
                    assertEquals(AccessFlow.State.NETWORK, result.state);
                    assertEquals("Falha de rede. Tente novamente quando houver conexão", result.message);
                }
            }
        }
    }
    @Test public void invalidSuccessBodiesStillFailValidation() throws Exception {
        for (String body : new String[] {"", "<html>Success</html>", "null", "{invalid", "{}"}) {
            try (Fixture server = new Fixture(200, "Retry-After: 120\r\n", body); HttpApi api = server.api()) {
                assertThrows(IOException.class, () -> api.me(OPAQUE));
            }
        }
    }
    private void assertRateLimitedCooldown(String body) throws Exception {
        try (Fixture server = new Fixture(429, "Retry-After: 120\r\n", body); HttpApi api = server.api()) {
            AccessFlowTest.MemoryStore store = new AccessFlowTest.MemoryStore();
            store.session = new AccessFlow.Session(OPAQUE, "Ana", Long.MAX_VALUE - 1, Long.MAX_VALUE);
            AccessFlow flow = new AccessFlow(api, store, System::currentTimeMillis);
            long before = System.currentTimeMillis();
            AccessFlow.View result = flow.refresh();
            assertEquals(AccessFlow.State.RATE_LIMITED, result.state);
            assertTrue(result.retryAt >= before + 120000);
            assertTrue(result.retryAt <= System.currentTimeMillis() + 120000);
            assertEquals(AccessFlow.State.RATE_LIMITED, flow.login(true, nonce -> {
                fail("Google must not run during cooldown"); return "unused.synthetic.token";
            }).state);
            assertEquals(result.retryAt, flow.refresh().retryAt);
            server.received();
            server.socket.setSoTimeout(150);
            assertThrows(SocketTimeoutException.class, server.socket::accept);
        }
    }
    @Test public void lostRotationResponseDoesNotRetryConsumedBearerOverTransport() throws Exception {
        try (Fixture server = new Fixture(0, "", ""); HttpApi api = server.api()) {
            AccessFlowTest.MemoryStore store = new AccessFlowTest.MemoryStore();
            store.session = new AccessFlow.Session(OPAQUE, "Ana", 2000, 3000);
            AccessFlow flow = new AccessFlow(api, store, () -> 1000L);
            assertEquals(AccessFlow.State.LOGIN, flow.rotate().state);
            assertNull(store.session);
            assertTrue(server.received().startsWith("POST /api/motorista/v1/auth/rotate "));
            server.socket.setSoTimeout(150);
            assertThrows(SocketTimeoutException.class, server.socket::accept);
            assertEquals(AccessFlow.State.LOGIN, flow.refresh().state);
        }
    }
    // Shapes checked against backend 1d6ffd0: MotoristaAcessoService and Me/LoginResult DTOs.
    @Test public void authorizedAndPendingLoginReadBackendShapes() throws Exception {
        for (int status : new int[] {200, 202}) {
            String body = status == 200 ? sessionBody(true).replace("{\"token\"", "{\"status\":\"autorizado\",\"token\"")
                    : "{\"status\":\"pendente\",\"solicitacaoId\":\"00000000-0000-4000-8000-000000000001\",\"expiresAt\":\"2030-01-01T00:00:00.000Z\"}";
            try (Fixture server = new Fixture(status, "", body); HttpApi api = server.api()) {
                AccessFlow.Login login = api.login(AccessFlow.Installation.create(), new AccessFlow.Challenge(OPAQUE, OPAQUE, Long.MAX_VALUE), "synthetic.token");
                if (status == 200) { assertEquals("Ana", login.session.name); assertEquals(OPAQUE, login.session.token); }
                else { assertNull(login.session); assertFalse(login.installationPending); }
            }
        }
    }
    @Test public void redirectsNeverForwardBearerToAnotherHost() throws Exception {
        for (int status : new int[] {301, 302, 303, 307, 308}) {
            try (ServerSocket sink = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
                 Fixture server = new Fixture(status, "Location: http://localhost:" + sink.getLocalPort() + "/stolen\r\n", "{}");
                 HttpApi api = server.api()) {
                sink.setSoTimeout(150);
                assertThrows(IOException.class, () -> api.me(OPAQUE));
                assertTrue(server.received().contains("Bearer " + OPAQUE));
                assertThrows(SocketTimeoutException.class, sink::accept);
            }
        }
    }
    @Test public void publicEndpointIsFixedAndTestSeamRejectsOtherDestinations() {
        assertEquals("https://bina-dsv.bomgas.com.br/api/motorista/v1", HttpApi.DEV_ENDPOINT);
        for (String url : new String[] {"https://example.com/api/motorista/v1", "http://localhost/api/motorista/v1",
                "http://127.0.0.1/api/motorista/v1?token=x", "http://user@127.0.0.1/api/motorista/v1"}) {
            assertThrows(IllegalArgumentException.class, () -> new HttpApi(URI.create(url)));
        }
    }
    @Test public void disabledAndRateLimitedResponsesKeepStatusAndRetryAfter() throws Exception {
        for (int status : new int[] {404, 429}) {
            try (Fixture server = new Fixture(status, "Retry-After: 60\r\n", "{\"code\":\"" + (status == 404 ? "ACCESS_DISABLED" : "RATE_LIMITED") + "\"}"); HttpApi api = server.api()) {
                long before = System.currentTimeMillis();
                AccessFlow.ApiFailure error = assertThrows(AccessFlow.ApiFailure.class, () -> api.me(OPAQUE));
                assertEquals(status, error.status);
                assertTrue(error.retryAt >= before + 60000);
            }
        }
    }
    @Test public void unauthorizedWithoutJsonStillRevokesLocalAccess() throws Exception {
        try (Fixture server = new Fixture(401, "", "<html>Unauthorized</html>"); HttpApi api = server.api()) {
            AccessFlowTest.MemoryStore store = new AccessFlowTest.MemoryStore();
            store.session = new AccessFlow.Session(OPAQUE, "Ana", 2000, 3000);
            AccessFlow flow = new AccessFlow(api, store, () -> 1000L);
            assertEquals(AccessFlow.State.EXPIRED, flow.refresh().state);
            assertNull(store.session);
        }
    }
    static final String OPAQUE = "abcdefghijklmnopqrstuvwxyz0123456789ABCDEFG";
    static class Fixture implements AutoCloseable {
        final ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        final ExecutorService worker = Executors.newSingleThreadExecutor();
        final Future<String> request;
        Fixture(int status, String headers, String body) throws Exception {
            socket.setSoTimeout(4000);
            request = worker.submit(() -> {
                try (Socket client = socket.accept()) {
                    client.setSoTimeout(4000);
                    BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                    StringBuilder received = new StringBuilder();
                    String line; int length = 0;
                    while ((line = input.readLine()) != null && !line.isEmpty()) {
                        received.append(line).append('\n');
                        if (line.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:")) length = Integer.parseInt(line.substring(15).trim());
                    }
                    char[] content = new char[length]; int read = 0;
                    while (read < length) { int n = input.read(content, read, length - read); if (n < 0) break; read += n; }
                    received.append('\n').append(content);
                    if (status == 0) return received.toString(); // Server consumed request; response lost.
                    byte[] payload = body.getBytes(StandardCharsets.UTF_8);
                    String head = "HTTP/1.1 " + status + " Synthetic\r\nContent-Type: application/json\r\nContent-Length: " + payload.length
                            + "\r\nConnection: close\r\n" + headers + "\r\n";
                    client.getOutputStream().write(head.getBytes(StandardCharsets.US_ASCII));
                    client.getOutputStream().write(payload); client.getOutputStream().flush();
                    return received.toString();
                }
            });
        }
        HttpApi api() throws Exception { return new HttpApi(new URI("http://127.0.0.1:" + socket.getLocalPort() + "/api/motorista/v1")); }
        String received() throws Exception { return request.get(5, TimeUnit.SECONDS); }
        public void close() throws Exception { socket.close(); worker.shutdownNow(); }
    }
    @Test public void installationConflictIsPendingAndLoginSendsWholeGoogleToken() throws Exception {
        String body = "{\"code\":\"INSTALLATION_APPROVAL_REQUIRED\",\"status\":\"pendente\",\"solicitacaoId\":\"request-id\",\"expiresAt\":\"2030-01-01T00:00:00Z\"}";
        try (Fixture server = new Fixture(409, "", body); HttpApi api = server.api()) {
            AccessFlow.Installation installation = AccessFlow.Installation.create();
            AccessFlow.Login result = api.login(installation, new AccessFlow.Challenge(OPAQUE, OPAQUE, Long.MAX_VALUE), "whole.synthetic.google.token");
            assertTrue(result.installationPending);
            assertNull(result.session);
            String request = server.received();
            assertTrue(request.startsWith("POST /api/motorista/v1/auth/google HTTP/1.1"));
            JsonObject json = JsonParser.parseString(request.substring(request.indexOf("\n\n") + 2)).getAsJsonObject();
            assertEquals(4, json.size());
            assertEquals("whole.synthetic.google.token", json.get("idToken").getAsString());
            assertEquals(OPAQUE, json.get("challengeId").getAsString());
            assertEquals(installation.id, json.get("installationId").getAsString());
            assertEquals(installation.secret, json.get("installationSecret").getAsString());
        }
    }
    static String sessionBody(boolean issue) {
        return (issue ? "{\"token\":\"" + OPAQUE + "\",\"tokenType\":\"Bearer\"," : "{")
                + "\"motorista\":{\"id\":\"00000000-0000-4000-8000-000000000007\",\"nome\":\"Ana\"},\"session\":{\"expiresAt\":\"2030-01-01T00:00:00Z\",\"absoluteExpiresAt\":\"2030-01-01T01:00:00Z\"}}";
    }
    @Test public void protectedOperationsUseBearerAndExactEmptyBodies() throws Exception {
        String[] endpoints = {"/me", "/auth/rotate", "/auth/logout"};
        for (int i = 0; i < endpoints.length; i++) {
            try (Fixture server = new Fixture(i == 2 ? 204 : 200, "", i == 2 ? "" : sessionBody(i == 1)); HttpApi api = server.api()) {
                if (i == 0) { assertEquals("Ana", api.me(OPAQUE).name); }
                if (i == 1) { assertEquals(OPAQUE, api.rotate(OPAQUE).token); }
                if (i == 2) { api.logout(OPAQUE); }
                String request = server.received();
                assertTrue(request.startsWith((i == 0 ? "GET " : "POST ") + "/api/motorista/v1" + endpoints[i] + " HTTP/1.1"));
                assertTrue(request.toLowerCase(java.util.Locale.ROOT).contains("authorization: bearer " + OPAQUE.toLowerCase(java.util.Locale.ROOT)));
                String body = request.substring(request.indexOf("\n\n") + 2);
                assertEquals(i == 0 ? "" : "{}", body);
            }
        }
    }
    @Test public void challengeSendsOnlyInstallationProofAndReadsNonce() throws Exception {
        String body = "{\"challengeId\":\"" + OPAQUE + "\",\"nonce\":\"" + OPAQUE + "\",\"expiresAt\":\"2030-01-01T00:00:00.000Z\"}";
        try (Fixture server = new Fixture(201, "", body); HttpApi api = server.api()) {
            AccessFlow.Installation installation = AccessFlow.Installation.create();
            assertEquals(OPAQUE, api.challenge(installation).nonce);
            String request = server.received();
            assertTrue(request.startsWith("POST /api/motorista/v1/auth/challenges HTTP/1.1"));
            JsonObject json = JsonParser.parseString(request.substring(request.indexOf("\n\n") + 2)).getAsJsonObject();
            assertEquals(2, json.size());
            assertEquals(installation.id, json.get("installationId").getAsString());
            assertEquals(installation.secret, json.get("installationSecret").getAsString());
            assertFalse(request.contains("Authorization:"));
        }
    }
}
