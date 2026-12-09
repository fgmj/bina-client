package br.com.bomgas.bina.motorista;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/** Domain boundary: no Android, Google SDK, transport or persistence implementation. */
public final class AccessFlow implements AutoCloseable {
    public enum State { CONFIGURATION, LOGIN, PENDING, INSTALLATION_PENDING, AUTHORIZED, DISABLED, EXPIRED, CONFLICT, RATE_LIMITED, NETWORK, ERROR, BUSY }
    public static final class View {
        public final State state;
        public final String message;
        public final String name;
        public final long retryAt;
        public final long expiresAt;
        View(State state, String message, String name, long retryAt, long expiresAt) {
            this.state = state; this.message = message; this.name = name;
            this.retryAt = retryAt; this.expiresAt = expiresAt;
        }
    }
    public static final class Installation {
        public String id;
        public String secret;
        public static Installation create() {
            Installation value = new Installation();
            value.id = UUID.randomUUID().toString();
            byte[] bytes = new byte[32];
            new SecureRandom().nextBytes(bytes);
            value.secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            return value;
        }
    }
    public static final class Session {
        public final String token;
        public final String name;
        public final long expiresAt;
        public final long absoluteExpiresAt;
        public Session(String token, String name, long expiresAt, long absoluteExpiresAt) {
            this.token = token; this.name = name; this.expiresAt = expiresAt;
            this.absoluteExpiresAt = absoluteExpiresAt;
        }
    }
    public static final class Challenge {
        public final String id, nonce;
        public final long expiresAt;
        public Challenge(String id, String nonce, long expiresAt) {
            this.id = id; this.nonce = nonce; this.expiresAt = expiresAt;
        }
    }
    public static final class Login {
        public final Session session;
        public final boolean installationPending;
        public Login(Session session, boolean installationPending) {
            this.session = session; this.installationPending = installationPending;
        }
    }
    public static final class ApiFailure extends Exception {
        public final int status;
        public final String code;
        public final long retryAt;
        public ApiFailure(int status, String code, long retryAt) {
            super("Falha de acesso"); this.status = status; this.code = code; this.retryAt = retryAt;
        }
    }
    public interface Store {
        Installation installation() throws Exception;
        Session session() throws Exception;
        void save(Session value) throws Exception;
    }
    public interface Api {
        Challenge challenge(Installation installation) throws Exception;
        Login login(Installation installation, Challenge challenge, String idToken) throws Exception;
        Session me(String token) throws Exception;
        Session rotate(String token) throws Exception;
        void logout(String token) throws Exception;
    }
    public interface GoogleProvider { String token(String nonce) throws Exception; }
    private final Api api;
    private final Store store;
    private final LongSupplier clock;
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile boolean closed;
    private long retryAt;
    public AccessFlow(Api api, Store store, LongSupplier clock) {
        this.api = api; this.store = store; this.clock = clock;
    }
    private View view(State state, String message) { return new View(state, message, null, retryAt, 0); }
    private boolean valid(Session s) {
        return s != null && s.token != null && !s.token.isEmpty() && s.name != null
                && s.expiresAt > clock.getAsLong() && s.absoluteExpiresAt >= s.expiresAt;
    }
    private synchronized void save(Session session) throws Exception {
        if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedException();
        store.save(session);
    }
    private View authorized(Session s) { return new View(State.AUTHORIZED, "Acesso autorizado", s.name, 0, s.expiresAt); }
    private View failure(Exception error) {
        if (error instanceof ApiFailure) {
            ApiFailure f = (ApiFailure) error;
            if (f.status == 404 && "ACCESS_DISABLED".equals(f.code)) return view(State.DISABLED, "Acesso Motorista desativado no DEV");
            if (f.status == 401) {
                try { save(null); } catch (Exception ignored) { return view(State.ERROR, "Falha no armazenamento seguro"); }
                return view(State.EXPIRED, "Sessão expirada ou revogada. Entre novamente");
            }
            if (f.status == 429) {
                retryAt = Math.max(clock.getAsLong() + 1000, f.retryAt);
                return view(State.RATE_LIMITED, "Limite de tentativas. Aguarde antes de tentar novamente");
            }
            if (f.status == 409) return view(State.CONFLICT, "Conflito de acesso. Solicite revisão ao administrador");
            return view(State.ERROR, "Não foi possível concluir o acesso");
        }
        if (error instanceof java.io.IOException) return view(State.NETWORK, "Falha de rede. Tente novamente quando houver conexão");
        if (error instanceof InterruptedException) Thread.currentThread().interrupt();
        return view(State.ERROR, "Operação cancelada ou indisponível. Tente entrar novamente");
    }
    private View gate() {
        if (closed) return view(State.ERROR, "Tela encerrada");
        if (clock.getAsLong() < retryAt) return view(State.RATE_LIMITED, "Aguarde o prazo antes de tentar novamente");
        return null;
    }
    public View login(boolean configured, GoogleProvider google) {
        if (!configured) return view(State.CONFIGURATION, "Configuração Google pendente neste APK DEV");
        if (!busy.compareAndSet(false, true)) return view(State.BUSY, "Aguarde a operação atual");
        try {
            View blocked = gate();
            if (blocked != null) return blocked;
            save(null);
            Installation installation = store.installation();
            Challenge challenge = api.challenge(installation);
            if (challenge.expiresAt <= clock.getAsLong()) return view(State.LOGIN, "Desafio expirado. Entre novamente");
            String token = google.token(challenge.nonce);
            if (closed || Thread.currentThread().isInterrupted()) throw new InterruptedException();
            if (challenge.expiresAt <= clock.getAsLong()) return view(State.LOGIN, "Desafio expirado. Entre novamente");
            Login result = api.login(installation, challenge, token);
            if (result.session == null) {
                return result.installationPending
                        ? view(State.INSTALLATION_PENDING, "Troca de instalação aguardando administrador. Após aprovação, entre novamente com o Google")
                        : view(State.PENDING, "Aguardando aprovação. Após aprovação, entre novamente com o Google");
            }
            if (!valid(result.session)) return view(State.LOGIN, "Sessão inválida. Entre novamente");
            save(result.session);
            return authorized(result.session);
        } catch (Exception error) { return failure(error); }
        finally { busy.set(false); }
    }
    public View rotate() {
        if (!busy.compareAndSet(false, true)) return view(State.BUSY, "Aguarde a operação atual");
        try {
            View blocked = gate();
            if (blocked != null) return blocked;
            Session old = store.session();
            save(null); // Persist the discard BEFORE a request that may consume the old bearer.
            if (!valid(old) || closed) return view(State.LOGIN, "Entre novamente com o Google");
            Session next = api.rotate(old.token);
            if (!valid(next) || next.absoluteExpiresAt > old.absoluteExpiresAt || next.token.equals(old.token)) {
                return view(State.LOGIN, "Entre novamente com o Google");
            }
            save(next);
            return authorized(next);
        } catch (Exception error) {
            View problem = failure(error);
            return new View(State.LOGIN, "Não foi possível confirmar a renovação. Entre novamente com o Google", null, problem.retryAt, 0);
        } finally { busy.set(false); }
    }
    public View refresh() {
        if (!busy.compareAndSet(false, true)) return view(State.BUSY, "Aguarde a operação atual");
        try {
            View blocked = gate();
            if (blocked != null) return blocked;
            Session old = store.session();
            if (old == null) return view(State.LOGIN, "Entre com o Google para solicitar acesso");
            if (!valid(old)) {
                save(null);
                return view(State.EXPIRED, "Sessão expirada. Entre novamente com o Google");
            }
            Session checked = api.me(old.token);
            if (!valid(checked) || !old.token.equals(checked.token)
                    || checked.absoluteExpiresAt > old.absoluteExpiresAt) {
                save(null);
                return view(State.EXPIRED, "Sessão inválida. Entre novamente");
            }
            save(checked);
            return authorized(checked);
        } catch (Exception error) { return failure(error); }
        finally { busy.set(false); }
    }
    public View logout() {
        if (!busy.compareAndSet(false, true)) return view(State.BUSY, "Aguarde a operação atual");
        try {
            Session old = store.session();
            save(null);
            if (old != null) {
                try { api.logout(old.token); }
                catch (Exception ignored) { return view(State.LOGIN, "Saída local concluída; revogação remota não confirmada"); }
            }
            return view(State.LOGIN, "Saída concluída");
        } catch (Exception ignored) { return view(State.ERROR, "Falha ao limpar armazenamento seguro. Feche o aplicativo"); }
        finally { busy.set(false); }
    }
    @Override public synchronized void close() { closed = true; }
}
