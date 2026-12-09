package br.com.bomgas.bina.motorista;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/** Minimal DEV slice. No customer data, collection, GPS or commercial operations. */
public final class MainActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private HttpApi api;
    private AccessFlow flow;
    private GoogleCredentialProvider google;
    private Future<?> task;
    private TextView status, name;
    private Button login, refresh, rotate, logout;
    private boolean busy, destroyed;
    private AccessFlow.View current;
    private final boolean configured = !BuildConfig.GOOGLE_WEB_CLIENT_ID.isEmpty();
    private final Runnable expire = () -> execute(flow::refresh);
    private final Runnable cooldown = () -> { if (!destroyed && current != null) render(current); };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        api = new HttpApi();
        flow = new AccessFlow(api, AndroidSecureStore.create(this), System::currentTimeMillis);
        google = new GoogleCredentialProvider(this, BuildConfig.GOOGLE_WEB_CLIENT_ID);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, padding, padding, padding);
        content.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(padding + insets.getSystemWindowInsetLeft(), padding + insets.getSystemWindowInsetTop(),
                    padding + insets.getSystemWindowInsetRight(), padding + insets.getSystemWindowInsetBottom());
            return insets;
        });
        TextView title = new TextView(this);
        title.setText("Bina Motorista DEV"); title.setTextSize(26);
        content.addView(title);
        TextView subtitle = new TextView(this);
        subtitle.setText("Acesso em desenvolvimento • aprovação administrativa obrigatória");
        content.addView(subtitle);
        status = new TextView(this); status.setTextSize(18); status.setPadding(0, padding, 0, padding);
        content.addView(status);
        name = new TextView(this); name.setTextSize(22); content.addView(name);
        login = button(content, "Entrar com o Google", () -> execute(() -> flow.login(configured, google)));
        refresh = button(content, "Verificar sessão", () -> execute(flow::refresh));
        rotate = button(content, "Renovar sessão", () -> execute(flow::rotate));
        logout = button(content, "Sair", () -> execute(() -> {
            AccessFlow.View result = flow.logout();
            google.clearState();
            return result;
        }));
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.addView(content);
        setContentView(scroll);
        render(new AccessFlow.View(configured ? AccessFlow.State.LOGIN : AccessFlow.State.CONFIGURATION,
                configured ? "Entre com o Google para solicitar acesso" : "Configuração Google pendente neste APK DEV. Solicite uma build configurada ao responsável.", null, 0, 0));
    }
    private Button button(LinearLayout parent, String label, Runnable action) {
        Button button = new Button(this); button.setText(label);
        button.setOnClickListener(ignored -> action.run()); parent.addView(button); return button;
    }
    @Override protected void onResume() {
        super.onResume();
        if (configured && !busy) execute(flow::refresh);
    }
    private void execute(Supplier<AccessFlow.View> action) {
        if (busy || destroyed) return;
        busy = true;
        main.removeCallbacks(expire); main.removeCallbacks(cooldown);
        login.setEnabled(false); refresh.setEnabled(false); rotate.setEnabled(false); logout.setEnabled(false);
        status.setText("Aguarde a operação atual…"); name.setText("");
        task = worker.submit(() -> {
            AccessFlow.View result = action.get();
            main.post(() -> {
                if (destroyed) return;
                busy = false;
                render(result);
            });
        });
    }
    private void render(AccessFlow.View result) {
        current = result;
        main.removeCallbacks(expire); main.removeCallbacks(cooldown);
        boolean authorized = result.state == AccessFlow.State.AUTHORIZED;
        long wait = Math.max(0, result.retryAt - System.currentTimeMillis());
        String message = result.message;
        if (wait > 0) message += " (aguarde " + ((wait + 999) / 1000) + " s)";
        status.setText(message);
        name.setText(authorized ? result.name : "");
        login.setVisibility(authorized ? View.GONE : View.VISIBLE);
        login.setEnabled(configured && !busy && wait == 0);
        refresh.setEnabled(configured && !busy && wait == 0);
        rotate.setVisibility(authorized ? View.VISIBLE : View.GONE);
        rotate.setEnabled(authorized && !busy && wait == 0);
        logout.setEnabled(!busy);
        if (authorized) main.postDelayed(expire, Math.max(1, result.expiresAt - System.currentTimeMillis()));
        if (wait > 0) main.postDelayed(cooldown, wait);
    }
    @Override protected void onStop() {
        super.onStop();
        // Personal information is never retained on a background screen or a task snapshot.
        name.setText("");
    }
    @Override protected void onDestroy() {
        destroyed = true;
        main.removeCallbacksAndMessages(null);
        flow.close();
        google.close();
        api.close();
        if (task != null) task.cancel(true);
        worker.shutdownNow();
        super.onDestroy();
    }
}
