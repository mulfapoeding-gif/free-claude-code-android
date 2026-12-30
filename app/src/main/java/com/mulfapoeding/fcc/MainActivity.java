package com.mulfapoeding.fcc;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private static final String PREFS = "fcc_prefs";
    private static final String KEY_SERVER = "server_url";
    private static final String KEY_TOKEN = "api_token";
    private static final String KEY_MODEL = "model";
    private static final String DEFAULT_SERVER = "http://10.0.2.2:8082";

    private SharedPreferences prefs;
    private EditText etServer;
    private EditText etToken;
    private EditText etModel;
    private EditText etInput;
    private LinearLayout messages;
    private LinearLayout settingsPanel;
    private ScrollView scroll;
    private Button btnSend;

    private final List<ChatMessage> history = new ArrayList<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean busy = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        etServer = findViewById(R.id.etServer);
        etToken = findViewById(R.id.etToken);
        etModel = findViewById(R.id.etModel);
        etInput = findViewById(R.id.etInput);
        messages = findViewById(R.id.messages);
        settingsPanel = findViewById(R.id.settingsPanel);
        scroll = findViewById(R.id.scroll);
        btnSend = findViewById(R.id.btnSend);

        Button btnSettings = findViewById(R.id.btnSettings);
        Button btnSave = findViewById(R.id.btnSave);
        Button btnModels = findViewById(R.id.btnModels);

        btnSettings.setOnClickListener(v -> {
            boolean show = settingsPanel.getVisibility() != View.VISIBLE;
            settingsPanel.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) {
                loadSettingsIntoFields();
            }
        });
        btnSave.setOnClickListener(v -> {
            saveSettings();
            settingsPanel.setVisibility(View.GONE);
            toast("Settings saved");
        });
        btnModels.setOnClickListener(v -> fetchModels());
        btnSend.setOnClickListener(v -> sendMessage());

        loadSettingsIntoFields();
    }

    @Override
    protected void onDestroy() {
        io.shutdownNow();
        super.onDestroy();
    }

    private void loadSettingsIntoFields() {
        etServer.setText(prefs.getString(KEY_SERVER, DEFAULT_SERVER));
        etToken.setText(prefs.getString(KEY_TOKEN, ""));
        etModel.setText(prefs.getString(KEY_MODEL, ""));
    }

    private void saveSettings() {
        String server = FccClient.normalizeBaseUrl(etServer.getText().toString());
        if (server.isEmpty()) {
            server = DEFAULT_SERVER;
        }
        etServer.setText(server);
        prefs.edit()
                .putString(KEY_SERVER, server)
                .putString(KEY_TOKEN, etToken.getText().toString().trim())
                .putString(KEY_MODEL, etModel.getText().toString().trim())
                .apply();
    }

    private void sendMessage() {
        if (busy) {
            return;
        }
        String text = etInput.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        final String model = prefs.getString(KEY_MODEL, "").trim();
        if (model.isEmpty()) {
            toast("Set a model first");
            settingsPanel.setVisibility(View.VISIBLE);
            loadSettingsIntoFields();
            return;
        }
        final String server = FccClient.normalizeBaseUrl(prefs.getString(KEY_SERVER, DEFAULT_SERVER));
        final String token = prefs.getString(KEY_TOKEN, "");

        history.add(new ChatMessage("user", text));
        addBubble(text, true);
        etInput.setText("");
        final TextView reply = addBubble("...", false);

        busy = true;
        btnSend.setEnabled(false);
        final List<ChatMessage> snapshot = new ArrayList<>(history);
        final boolean[] started = {false};

        io.execute(() -> FccClient.streamMessage(server, token, model, snapshot, new FccClient.StreamListener() {
            @Override
            public void onDelta(String delta) {
                main.post(() -> {
                    if (!started[0]) {
                        reply.setText("");
                        started[0] = true;
                    }
                    reply.append(delta);
                    scrollToBottom();
                });
            }

            @Override
            public void onDone() {
                main.post(() -> {
                    busy = false;
                    btnSend.setEnabled(true);
                    String answer = reply.getText().toString().trim();
                    if (answer.isEmpty()) {
                        showError(reply, "Empty reply from server");
                    } else {
                        history.add(new ChatMessage("assistant", answer));
                    }
                    scrollToBottom();
                });
            }

            @Override
            public void onError(String message) {
                main.post(() -> {
                    busy = false;
                    btnSend.setEnabled(true);
                    showError(reply, message);
                    scrollToBottom();
                });
            }
        }));
    }

    private void showError(TextView view, String message) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(getColor(R.color.error_bubble));
        view.setBackground(bg);
        view.setTextColor(getColor(R.color.text_error));
        view.setText("Error: " + message);
        view.setTextIsSelectable(true);
    }

    private void fetchModels() {
        final String server = FccClient.normalizeBaseUrl(prefs.getString(KEY_SERVER, DEFAULT_SERVER));
        final String token = prefs.getString(KEY_TOKEN, "");
        toast("Loading models...");
        io.execute(() -> {
            try {
                final List<String> ids = FccClient.fetchModels(server, token);
                main.post(() -> showModelDialog(ids));
            } catch (Exception e) {
                final String msg = e.getMessage() == null ? e.toString() : e.getMessage();
                main.post(() -> toast("Models error: " + msg));
            }
        });
    }

    private void showModelDialog(List<String> ids) {
        if (ids.isEmpty()) {
            toast("Server returned no models");
            return;
        }
        final String[] items = ids.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Pick a model")
                .setItems(items, (dialog, which) -> {
                    etModel.setText(items[which]);
                    saveSettings();
                    toast("Model saved");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private TextView addBubble(String text, boolean user) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tv.setTextColor(getColor(R.color.text_primary));
        tv.setPadding(dp(12), dp(10), dp(12), dp(10));
        tv.setTextIsSelectable(true);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(getColor(user ? R.color.user_bubble : R.color.assistant_bubble));
        tv.setBackground(bg);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        messages.addView(tv, lp);
        scrollToBottom();
        return tv;
    }

    private int dp(int value) {
        return (int) (getResources().getDisplayMetrics().density * value + 0.5f);
    }

    private void scrollToBottom() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
