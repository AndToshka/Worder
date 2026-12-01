package com.demo.myapplication.Admin;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Экран профиля администратора.
 *
 * Перед запуском:
 * 1) замените package your.package.ui на пакет своего приложения;
 * 2) укажите адрес сервера в BASE_URL;
 * 3) настройте PREFS_NAME и TOKEN_KEY под место, где клиент сохраняет JWT.
 *
 * Ожидаемый JSON профиля: {"id":1,"login":"admin","name":"Имя","role":"ADMIN"}.
 * PUT отправляет только login и name. Поле пароля намеренно не добавлено:
 * в пояснительной записке формат его изменения через /api/users/me не определён.
 */
public class AdminProfileActivity extends Activity {

    private static final String BASE_URL = "http://10.0.2.2:8080";
    private static final String PROFILE_URL = BASE_URL + "/api/users/me";

    // Сверьте эти значения с вашим экраном авторизации.
    private static final String PREFS_NAME = "auth";
    private static final String TOKEN_KEY = "token";

    private EditText nameInput;
    private EditText loginInput;
    private ProgressBar progressBar;
    private Button saveButton;
    private Button logoutButton;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin_profile);

        nameInput = findViewById(R.id.nameInput);
        loginInput = findViewById(R.id.loginInput);
        progressBar = findViewById(R.id.progressBar);
        saveButton = findViewById(R.id.saveButton);
        logoutButton = findViewById(R.id.logoutButton);

        findViewById(R.id.goBack).setOnClickListener(v -> finish());
        findViewById(R.id.goHome).setOnClickListener(v -> finish());

        saveButton.setOnClickListener(v -> saveProfile());
        logoutButton.setOnClickListener(v -> logout());

        loadProfile();
    }

    private String getToken() {
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getString(TOKEN_KEY, null);
    }

    private void loadProfile() {
        String token = getToken();
        if (TextUtils.isEmpty(token)) {
            showMessage("Токен авторизации не найден. Выполните вход заново.");
            return;
        }

        setLoading(true);
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(PROFILE_URL).openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Authorization", "Bearer " + token);

                int status = connection.getResponseCode();
                String response = readResponse(connection, status);

                if (status == HttpURLConnection.HTTP_UNAUTHORIZED) {
                    mainHandler.post(() -> {
                        setLoading(false);
                        showMessage("Сессия истекла. Войдите заново.");
                    });
                    return;
                }
                if (status < 200 || status >= 300) {
                    throw new Exception("Ошибка загрузки профиля: HTTP " + status);
                }

                JSONObject json = new JSONObject(response);
                String name = json.optString("name", "");
                String login = json.optString("login", "");

                mainHandler.post(() -> {
                    nameInput.setText(name);
                    loginInput.setText(login);
                    setLoading(false);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    setLoading(false);
                    showMessage(e.getMessage() == null
                            ? "Не удалось загрузить профиль" : e.getMessage());
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void saveProfile() {
        String name = nameInput.getText().toString().trim();
        String login = loginInput.getText().toString().trim();
        String token = getToken();

        if (TextUtils.isEmpty(name)) {
            nameInput.setError("Введите имя");
            return;
        }
        if (login.length() < 3 || login.length() > 30) {
            loginInput.setError("Логин должен содержать от 3 до 30 символов");
            return;
        }
        if (TextUtils.isEmpty(token)) {
            showMessage("Токен авторизации не найден. Выполните вход заново.");
            return;
        }

        setLoading(true);
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                JSONObject body = new JSONObject();
                body.put("name", name);
                body.put("login", login);

                connection = (HttpURLConnection) new URL(PROFILE_URL).openConnection();
                connection.setRequestMethod("PUT");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setRequestProperty("Authorization", "Bearer " + token);

                byte[] data = body.toString().getBytes(StandardCharsets.UTF_8);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(data);
                }

                int status = connection.getResponseCode();
                String response = readResponse(connection, status);

                if (status == HttpURLConnection.HTTP_UNAUTHORIZED) {
                    mainHandler.post(() -> {
                        setLoading(false);
                        showMessage("Сессия истекла. Войдите заново.");
                    });
                    return;
                }
                if (status < 200 || status >= 300) {
                    throw new Exception("Не удалось сохранить профиль: HTTP " + status
                            + (TextUtils.isEmpty(response) ? "" : "\n" + response));
                }

                mainHandler.post(() -> {
                    setLoading(false);
                    showMessage("Изменения сохранены");
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    setLoading(false);
                    showMessage(e.getMessage() == null
                            ? "Ошибка сохранения профиля" : e.getMessage());
                });
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private String readResponse(HttpURLConnection connection, int status) throws Exception {
        InputStream stream = (status >= 200 && status < 400)
                ? connection.getInputStream() : connection.getErrorStream();
        if (stream == null) return "";

        StringBuilder result = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) result.append(line);
        }
        return result.toString();
    }

    private void setLoading(boolean loading) {
        progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        saveButton.setEnabled(!loading);
        logoutButton.setEnabled(!loading);
        nameInput.setEnabled(!loading);
        loginInput.setEnabled(!loading);
    }

    private void showMessage(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void logout() {
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .remove(TOKEN_KEY)
                .apply();

        // Если у клиента есть отдельный LoginActivity, замените finish()
        // на запуск этого Activity с очисткой back stack.
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}