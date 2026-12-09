package br.com.bomgas.bina.motorista;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** A retained SDK callback must never retain a consumed ID token. */
final class CredentialAttempt implements AutoCloseable {
    private final CompletableFuture<Void> ready = new CompletableFuture<>();
    private String token;
    private boolean closed;

    synchronized void accept(String value) {
        if (closed || ready.isDone()) return;
        token = value;
        ready.complete(null);
    }
    synchronized void reject() {
        if (!closed) ready.completeExceptionally(new Exception("Login Google cancelado ou indisponível"));
    }
    String await() throws Exception {
        try {
            ready.get(5, TimeUnit.MINUTES);
            synchronized (this) {
                if (closed || token == null || token.isEmpty()) throw new Exception("Credencial indisponível");
                return token;
            }
        } finally { close(); }
    }
    @Override public synchronized void close() {
        closed = true;
        token = null;
        ready.cancel(false);
    }
}
