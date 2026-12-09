package br.com.bomgas.bina;

import android.content.Intent;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Button;
import com.google.gson.JsonObject;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Small UI adapter; telephony remains owned by the existing receiver and service. */
final class SettingsController {
    private static final ExecutorService NETWORK = Executors.newSingleThreadExecutor();
    private final AppCompatActivity activity;
    private final AppSettings settings;
    private final ServerApi api = new ServerApi();
    private final Consumer<String> log;
    private final Runnable render;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override public void run() { refreshStatus(); handler.postDelayed(this, 1500); }
    };

    SettingsController(AppCompatActivity activity, Consumer<String> log, Runnable render) {
        this.activity = activity;
        this.log = log;
        this.render = render;
        settings = new AppSettings(activity);
        refreshStatus();
    }

    private boolean returningFromSettings;

    void restoreNavigation(Bundle state) {
        returningFromSettings = state != null && state.getBoolean("returningFromSettings");
    }

    void saveNavigation(Bundle state) {
        state.putBoolean("returningFromSettings", returningFromSettings);
    }

    void start() {
        handler.removeCallbacks(refresh);
        handler.post(refresh);
        // Saving already starts a registration with the revision from the form.
        // A second registration here would supersede its token before the reply arrives.
        if (!returningFromSettings) syncName();
        returningFromSettings = false;
    }
    void stop() { handler.removeCallbacks(refresh); }

    /** Presentation lives in MonitorScreen; this keeps the original refresh points. */
    private void refreshStatus() { render.run(); }

    void syncNameNow() { syncName(); }

    void testActive() { test(settings.active(), null); }

    void showQueue() {
        new MaterialAlertDialogBuilder(activity)
                .setTitle("Envios de chamadas")
                .setMessage(CallOutbox.status(activity, settings.active(), true))
                .setPositiveButton("Enviar agora", (dialog, which) -> {
                    CallOutbox.schedule(activity, 0);
                    log.accept("Envio da fila solicitado");
                })
                .setNegativeButton("Fechar", null).show();
    }

    void showServer() {
        EnvironmentConfig active = settings.active();
        new MaterialAlertDialogBuilder(activity)
                .setTitle("Servidor")
                .setMessage("Ambiente: " + active.label() + "\n" + active.baseUrl() + "\n\n"
                        + settings.connection(active))
                .setPositiveButton("Testar conexão", (dialog, which) -> testActive())
                .setNeutralButton("Configurar", (dialog, which) -> showSettings())
                .setNegativeButton("Fechar", null).show();
    }

    private void syncName() {
        EnvironmentConfig active = settings.active();
        String name = settings.name(active);
        if (!name.isEmpty()) register(active, name, null);
    }

    private void register(EnvironmentConfig destination, String name, Long revision) {
        String token = settings.beginRegistration(destination, name);
        String sourceId = settings.sourceId();
        refreshStatus();
        NETWORK.execute(() -> {
            String message;
            try {
                ServerApi.Registration result = api.register(destination, sourceId, name, revision);
                settings.acceptRegistration(destination, token, result);
                settings.connection(destination, "Último cadastro confirmado pelo servidor");
                message = "Nome sincronizado em " + destination.label() + ": " + result.name
                        + (!result.name.equals(name) ? ". Adotado o nome atual do servidor; edite novamente se desejar." : "");
            } catch (Exception e) {
                settings.connection(destination, "Falha no cadastro: " + e.getMessage());
                message = "Nome salvo no aparelho; cadastro não confirmado em " + destination.label() + ": " + e.getMessage();
            }
            showResult(message, null);
        });
    }

    private void test(EnvironmentConfig destination, TextView feedback) {
        if (feedback != null) feedback.setText("Testando " + destination.label() + "…");
        settings.connection(destination, "Teste de conexão em andamento…");
        refreshStatus();
        NETWORK.execute(() -> {
            String message;
            try {
                api.testConnection(destination);
                message = "Conexão confirmada com " + destination.label();
            } catch (Exception e) {
                message = "Falha na conexão com " + destination.label() + ": " + e.getMessage();
            }
            settings.connection(destination, "Último teste: " + message);
            showResult(message, feedback);
        });
    }

    private void showResult(String message, TextView feedback) {
        activity.runOnUiThread(() -> {
            if (activity.isDestroyed()) return;
            log.accept(message);
            if (feedback != null) feedback.setText(message);
            refreshStatus();
        });
    }

    private void checkUpdates(Button button, TextView feedback) {
        EnvironmentConfig environment = settings.active();
        button.setEnabled(false);
        button.setText("Verificando…");
        feedback.setText("Verificando atualizações em " + environment.label() + "…");
        // A dedicated task avoids queuing this explicit check behind registration requests.
        new Thread(() -> {
            JsonObject[] metadata = {null};
            UpdatePolicy.Decision decision = UpdatePolicy.check(BuildConfig.VERSION_CODE, 0, true, () -> {
                metadata[0] = UpdateClient.fetch(environment);
                return metadata[0] == null ? null : UpdateClient.code(metadata[0]);
            });
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed()) return;
                button.setEnabled(true);
                button.setText("Verificar atualizações");
                if (!updatesVisible()) {
                    feedback.setText("Verificação interrompida. Verifique novamente.");
                    return;
                }
                switch (decision) {
                    case CURRENT:
                        feedback.setText("Você está na versão mais recente (" + BuildConfig.VERSION_NAME + ")");
                        break;
                    case UNAVAILABLE:
                        feedback.setText("Nenhuma atualização publicada para este ambiente/canal.");
                        break;
                    case UPDATE:
                        String message = "Nova versão disponível: " + metadata[0].get("versionName").getAsString() + " — instalar agora?";
                        feedback.setText(message);
                        new MaterialAlertDialogBuilder(activity).setMessage(message)
                                .setPositiveButton("Instalar agora", (d, which) -> {
                                    if (updatesVisible()) downloadUpdate(button, feedback, environment, metadata[0]);
                                }).setNegativeButton("Agora não", null).show();
                        break;
                    default:
                        feedback.setText("Não foi possível verificar atualizações. Verifique a conexão e tente novamente.");
                }
            });
        }, "updater-manual-check").start();
    }

    private boolean updatesVisible() {
        return activity.getLifecycle().getCurrentState().isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
                && !activity.isFinishing() && !activity.isDestroyed();
    }

    private void downloadUpdate(Button button, TextView feedback,
            EnvironmentConfig environment, JsonObject metadata) {
        button.setEnabled(false);
        button.setText("Baixando…");
        feedback.setText("Baixando e validando atualização…");
        Context context = activity.getApplicationContext();
        new Thread(() -> {
            String error = null;
            String key = UpdatePolicy.endpoint(environment);
            try {
                synchronized (UpdateWorker.LOCK) {
                    UpdateClient.download(context, environment, metadata, () -> false);
                    SharedPreferences state = context.getSharedPreferences(UpdateWorker.PREFS, Context.MODE_PRIVATE);
                    long code = UpdateClient.code(metadata);
                    if (!state.edit().putString("key", key).putLong("code", code)
                            .putString("hash", metadata.get("sha256").getAsString()).remove("error")
                            .putString("file", "update.apk")
                            .putLong(key + "/offered", Math.max(code, state.getLong(key + "/offered", 0)))
                            .commit()) throw new java.io.IOException("Não foi possível salvar a atualização");
                }
            } catch (Exception e) { error = "Não foi possível baixar/instalar a atualização: " + e.getMessage(); }
            final String result = error;
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed()) return;
                button.setEnabled(true);
                button.setText("Verificar atualizações");
                if (!updatesVisible()) {
                    feedback.setText("Download concluído ou interrompido. Verifique novamente.");
                    return;
                }
                if (result != null) { feedback.setText(result); return; }
                feedback.setText("Atualização validada. Abrindo instalador…");
                try {
                    activity.startActivity(new Intent(activity, UpdateInstallActivity.class).putExtra("key", key));
                } catch (RuntimeException e) {
                    feedback.setText("Não foi possível abrir o instalador. Tente novamente.");
                }
            });
        }, "updater-manual-download").start();
    }

    void showSettings() {
        returningFromSettings = true;
        activity.startActivity(new Intent(activity, SettingsActivity.class));
    }

    private Runnable persistDraft;

    void saveDraft() { if (persistDraft != null) persistDraft.run(); }

    void bindSettings(View form, Bundle draft, Consumer<Bundle> storeDraft, Runnable saved) {
        EditText name = form.findViewById(R.id.deviceName);
        TextView feedback = form.findViewById(R.id.settingsFeedback);
        EnvironmentConfig active = settings.active();
        ((TextView) form.findViewById(R.id.environmentName)).setText(
                activity.getString(R.string.settings_environment, active.label()));
        ((TextView) form.findViewById(R.id.serverUrl)).setText(active.baseUrl());
        ((TextView) form.findViewById(R.id.appVersion)).setText(activity.getString(
                R.string.settings_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));
        String[] editingBase = {active.baseUrl()};
        Long[] editingRevision = {settings.revision(active)};
        name.setText(settings.name(active));
        if (draft != null) {
            name.setText(draft.getString("name"));
            // A draft restored from another server must not carry that server's revision here.
            editingBase[0] = draft.getString("base");
            editingRevision[0] = draft.containsKey("revision") ? draft.getLong("revision") : null;
        }
        persistDraft = () -> {
            Bundle state = new Bundle();
            state.putString("name", name.getText().toString());
            state.putString("base", editingBase[0]);
            if (editingRevision[0] != null) state.putLong("revision", editingRevision[0]);
            storeDraft.accept(state);
        };
        LocationSettings.bind(activity, form);
        Button updates = form.findViewById(R.id.checkUpdates);
        TextView updateFeedback = form.findViewById(R.id.updateFeedback);
        updates.setOnClickListener(v -> checkUpdates(updates, updateFeedback));
        form.findViewById(R.id.testSettings).setOnClickListener(v -> test(active, feedback));
        form.findViewById(R.id.saveSettings).setOnClickListener(v -> {
            try {
                String validName = ServerApi.validateName(name.getText().toString());
                // Use the revision shown when editing began, never a newer background refresh.
                register(active, validName, active.baseUrl().equals(editingBase[0]) ? editingRevision[0] : null);
                log.accept("Nome salvo; aguardando cadastro no servidor " + active.label() + ".");
                persistDraft = null;
                saved.run();
            } catch (IllegalArgumentException e) { feedback.setText(e.getMessage()); }
        });
    }
}
