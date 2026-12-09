package br.com.bomgas.bina.motorista;

import android.app.Activity;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.libraries.identity.googleid.GetGoogleIdOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import java.lang.ref.WeakReference;
import java.util.concurrent.Executor;

/** Native Google boundary. Token and nonce exist only during one attempt, never in saved state. */
public final class GoogleCredentialProvider implements AccessFlow.GoogleProvider, AutoCloseable {
    private final WeakReference<Activity> activity;
    private final String webClientId;
    private final CredentialManager manager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Executor main = command -> handler.post(command);
    private CancellationSignal signal;
    private CredentialAttempt pending;
    private boolean closed;
    public GoogleCredentialProvider(Activity activity, String webClientId) {
        this.activity = new WeakReference<>(activity); this.webClientId = webClientId;
        manager = CredentialManager.create(activity.getApplicationContext());
    }
    @Override public String token(String nonce) throws Exception {
        if (webClientId.isEmpty()) throw new Exception("Configuração Google pendente");
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Usar executor de trabalho");
        CredentialAttempt result = new CredentialAttempt();
        CancellationSignal cancellation = new CancellationSignal();
        synchronized (this) {
            if (closed || pending != null) throw new Exception("Operação indisponível");
            pending = result; signal = cancellation;
        }
        main.execute(() -> {
            Activity screen = activity.get();
            synchronized (GoogleCredentialProvider.this) {
                if (closed || cancellation.isCanceled() || screen == null || screen.isFinishing() || screen.isDestroyed()) {
                    result.close(); return;
                }
            }
            try {
                GetGoogleIdOption option = new GetGoogleIdOption.Builder()
                        .setServerClientId(webClientId)
                        .setNonce(nonce)
                        .setFilterByAuthorizedAccounts(false)
                        .setAutoSelectEnabled(false).build();
                GetCredentialRequest request = new GetCredentialRequest.Builder().addCredentialOption(option).build();
                manager.getCredentialAsync(screen, request, cancellation, main, callback(result));
            } catch (Exception ignored) { result.reject(); }
        });
        try { return result.await(); }
        finally {
            result.close();
            cancellation.cancel();
            synchronized (this) { if (pending == result) { pending = null; signal = null; } }
        }
    }
    private static CredentialManagerCallback<GetCredentialResponse, GetCredentialException> callback(CredentialAttempt result) {
        return new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
            @Override public void onResult(GetCredentialResponse response) {
                try {
                    Credential credential = response.getCredential();
                    if (!(credential instanceof CustomCredential)
                            || !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
                        result.reject(); return;
                    }
                    result.accept(GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken());
                } catch (Exception ignored) { result.reject(); }
            }
            @Override public void onError(GetCredentialException ignored) { result.reject(); }
        };
    }
    public void clearState() {
        main.execute(() -> {
            synchronized (GoogleCredentialProvider.this) {
                if (closed) return;
                signal = new CancellationSignal();
            }
            manager.clearCredentialStateAsync(new ClearCredentialStateRequest(), signal, main,
                    new CredentialManagerCallback<Void, ClearCredentialException>() {
                        @Override public void onResult(Void ignored) { }
                        @Override public void onError(ClearCredentialException ignored) { }
                    });
        });
    }
    @Override public synchronized void close() {
        closed = true;
        activity.clear();
        handler.removeCallbacksAndMessages(null);
        if (signal != null) signal.cancel();
        if (pending != null) pending.close();
    }
}
