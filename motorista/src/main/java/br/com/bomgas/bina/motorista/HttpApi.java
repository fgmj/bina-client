package br.com.bomgas.bina.motorista;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/** Fixed DEV destination; test constructor accepts only literal loopback HTTP. No redirects or retries. */
public final class HttpApi implements AccessFlow.Api, AutoCloseable {
    public static final String DEV_ENDPOINT = "https://bina-dsv.bomgas.com.br/api/motorista/v1";
    private final URI base;
    private volatile HttpURLConnection active;
    private volatile boolean closed;
    public HttpApi() { base = URI.create(DEV_ENDPOINT); }
    HttpApi(URI syntheticEndpoint) {
        if (!"http".equals(syntheticEndpoint.getScheme()) || !"127.0.0.1".equals(syntheticEndpoint.getHost())
                || !"/api/motorista/v1".equals(syntheticEndpoint.getPath()) || syntheticEndpoint.getRawQuery() != null
                || syntheticEndpoint.getRawFragment() != null || syntheticEndpoint.getRawUserInfo() != null) {
            throw new IllegalArgumentException("Somente fixture loopback");
        }
        base = syntheticEndpoint;
    }
    private static final class Response {
        final int status;
        final JsonObject body;
        final long retryAt;
        Response(int status, JsonObject body, long retryAt) { this.status = status; this.body = body; this.retryAt = retryAt; }
    }
    private synchronized void register(HttpURLConnection connection) throws IOException {
        if (closed || Thread.currentThread().isInterrupted()) { connection.disconnect(); throw new IOException("Operação cancelada"); }
        if (active != null) throw new IOException("Operação em andamento");
        active = connection;
    }
    private Response request(String method, String path, JsonObject body, String bearer) throws Exception {
        if (closed || Thread.currentThread().isInterrupted()) throw new IOException("Operação cancelada");
        HttpURLConnection connection = (HttpURLConnection) URI.create(base.toString() + path).toURL().openConnection();
        register(connection);
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setRequestMethod(method);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Cache-Control", "no-store");
            connection.setRequestProperty("Connection", "close");
            connection.setRequestProperty("Cookie", "");
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer " + bearer);
            if (body != null) {
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(payload.length);
                try (java.io.OutputStream output = connection.getOutputStream()) { output.write(payload); }
            }
            int status = connection.getResponseCode();
            // Do not parse Location, and never send a second request to it.
            if (status >= 300 && status < 400) throw new IOException("Redirecionamento recusado");
            long retryAt = retryDeadline(connection.getHeaderField("Retry-After"));
            // Revocation does not depend on a proxy/server returning a valid JSON error body.
            if (status == 401) throw new AccessFlow.ApiFailure(401, "AUTH_INVALID", retryAt);
            // Rate limiting and its deadline remain authoritative even without a JSON body.
            if (status == 429) throw new AccessFlow.ApiFailure(429, "RATE_LIMITED", retryAt);
            if (status == 204) return new Response(status, new JsonObject(), retryAt);
            InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (stream == null) throw new IOException("Resposta inválida");
            try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[2048]; int n;
                while ((n = input.read(buffer)) != -1) {
                    if (closed || Thread.currentThread().isInterrupted()) throw new IOException("Operação cancelada");
                    if (output.size() + n > 32768) throw new IOException("Resposta inválida");
                    output.write(buffer, 0, n);
                }
                try {
                    JsonObject json = JsonParser.parseString(output.toString(StandardCharsets.UTF_8.name())).getAsJsonObject();
                    return new Response(status, json, retryAt);
                } catch (RuntimeException ignored) { throw new IOException("Resposta inválida"); }
            }
        } finally {
            connection.disconnect();
            synchronized (this) { if (active == connection) active = null; }
        }
    }
    private static long retryDeadline(String header) {
        long now = System.currentTimeMillis();
        if (header != null) {
            try {
                long seconds = Long.parseLong(header.trim());
                if (seconds >= 0 && seconds <= 604800) return now + seconds * 1000;
            } catch (RuntimeException ignored) {
                try { return Math.max(now + 1000, ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()); }
                catch (RuntimeException ignoredDate) { /* Safe default below. */ }
            }
        }
        return now + 60000;
    }
    private static String text(JsonObject json, String key) throws IOException {
        if (!json.has(key) || !json.get(key).isJsonPrimitive() || !json.get(key).getAsJsonPrimitive().isString()) throw new IOException("Resposta inválida");
        String value = json.get(key).getAsString();
        if (value.isEmpty()) throw new IOException("Resposta inválida");
        return value;
    }
    private static String opaque(JsonObject json, String key) throws IOException {
        String value = text(json, key);
        if (!value.matches("[A-Za-z0-9_-]{43}")) throw new IOException("Resposta inválida");
        return value;
    }
    private static long date(JsonObject json, String key) throws IOException {
        try { return Instant.parse(text(json, key)).toEpochMilli(); }
        catch (RuntimeException ignored) { throw new IOException("Resposta inválida"); }
    }
    private static AccessFlow.ApiFailure failure(Response response) {
        String code;
        try { code = text(response.body, "code"); }
        catch (IOException ignored) { code = "UNKNOWN"; }
        return new AccessFlow.ApiFailure(response.status, code, response.retryAt);
    }
    private static void expect(Response response, int status) throws AccessFlow.ApiFailure {
        if (response.status != status) throw failure(response);
    }
    private static JsonObject installation(AccessFlow.Installation installation) {
        JsonObject json = new JsonObject();
        json.addProperty("installationId", installation.id);
        json.addProperty("installationSecret", installation.secret);
        return json;
    }
    @Override public AccessFlow.Challenge challenge(AccessFlow.Installation installation) throws Exception {
        Response response = request("POST", "/auth/challenges", installation(installation), null);
        expect(response, 201);
        return new AccessFlow.Challenge(opaque(response.body, "challengeId"), opaque(response.body, "nonce"), date(response.body, "expiresAt"));
    }
    private static JsonObject object(JsonObject json, String key) throws IOException {
        if (!json.has(key) || !json.get(key).isJsonObject()) throw new IOException("Resposta inválida");
        return json.getAsJsonObject(key);
    }
    private static AccessFlow.Session session(JsonObject body, String token) throws IOException {
        JsonObject driver = object(body, "motorista");
        JsonObject session = object(body, "session");
        return new AccessFlow.Session(token, text(driver, "nome"), date(session, "expiresAt"), date(session, "absoluteExpiresAt"));
    }
    private static AccessFlow.Session issuedSession(JsonObject body) throws IOException {
        if (!"Bearer".equals(text(body, "tokenType"))) throw new IOException("Resposta inválida");
        return session(body, opaque(body, "token"));
    }
    @Override public AccessFlow.Login login(AccessFlow.Installation i, AccessFlow.Challenge c, String token) throws Exception {
        JsonObject body = installation(i);
        body.addProperty("challengeId", c.id);
        body.addProperty("idToken", token);
        Response response = request("POST", "/auth/google", body, null);
        boolean installationPending = response.status == 409 && "INSTALLATION_APPROVAL_REQUIRED".equals(failure(response).code);
        if (response.status == 202 || installationPending) {
            if (!"pendente".equals(text(response.body, "status"))) throw new IOException("Resposta inválida");
            text(response.body, "solicitacaoId");
            date(response.body, "expiresAt");
            return new AccessFlow.Login(null, installationPending);
        }
        expect(response, 200);
        if (!"autorizado".equals(text(response.body, "status"))) throw new IOException("Resposta inválida");
        return new AccessFlow.Login(issuedSession(response.body), false);
    }
    @Override public AccessFlow.Session me(String token) throws Exception {
        Response response = request("GET", "/me", null, token);
        expect(response, 200);
        return session(response.body, token);
    }
    @Override public AccessFlow.Session rotate(String token) throws Exception {
        Response response = request("POST", "/auth/rotate", new JsonObject(), token);
        expect(response, 200);
        return issuedSession(response.body);
    }
    @Override public void logout(String token) throws Exception {
        expect(request("POST", "/auth/logout", new JsonObject(), token), 204);
    }
    @Override public synchronized void close() {
        closed = true;
        if (active != null) active.disconnect();
    }
}
