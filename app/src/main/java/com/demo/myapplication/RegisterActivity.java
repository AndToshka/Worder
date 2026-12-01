package com.demo.myapplication;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.demo.myapplication.R;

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

/*
 * Регистрация клиента.
 * В пояснительной записке описана логика регистрации, но URL регистрации
 * в таблице REST API не указан. REGISTER_URL ниже — предполагаемый маршрут.
 * Сверьте его с серверным контроллером.
 */
public class RegisterActivity extends Activity {
    private static final String BASE_URL = "http://10.0.2.2:8080";
    private static final String REGISTER_URL = BASE_URL + "/api/auth/register";

    private EditText loginInput, passwordInput;
    private ProgressBar progressBar;
    private Button registerButton;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        loginInput = findViewById(R.id.loginInput);
        passwordInput = findViewById(R.id.passwordInput);
        progressBar = findViewById(R.id.progressBar);
        registerButton = findViewById(R.id.registerButton);

        findViewById(R.id.goBack).setOnClickListener(v -> finish());
        registerButton.setOnClickListener(v -> register());
        ((TextView) findViewById(R.id.loginLink)).setOnClickListener(v -> finish());
    }

    private void register() {
        String login = loginInput.getText().toString().trim();
        String password = passwordInput.getText().toString();

        if (login.length() < 3 || login.length() > 30) {
            loginInput.setError("Логин должен содержать от 3 до 30 символов");
            loginInput.requestFocus();
            return;
        }
        if (TextUtils.isEmpty(password) || password.length() < 6) {
            passwordInput.setError("Пароль должен содержать не менее 6 символов");
            passwordInput.requestFocus();
            return;
        }

        setLoading(true);
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                JSONObject body = new JSONObject();
                body.put("login", login);
                body.put("password", password);

                connection = (HttpURLConnection) new URL(REGISTER_URL).openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(15000);
                connection.setDoOutput(true);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");

                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }

                int status = connection.getResponseCode();
                String response = readResponse(connection, status);

                if (status >= 200 && status < 300) {
                    mainHandler.post(() -> {
                        setLoading(false);
                        Toast.makeText(this, "Регистрация прошла успешно. Теперь войдите.",
                                Toast.LENGTH_LONG).show();
                        setResult(RESULT_OK);
                        finish();
                    });
                } else if (status == HttpURLConnection.HTTP_CONFLICT) {
                    mainHandler.post(() -> {
                        setLoading(false);
                        loginInput.setError("Этот логин уже занят");
                        loginInput.requestFocus();
                    });
                } else {
                    String message = "Ошибка регистрации: HTTP " + status;
                    if (!TextUtils.isEmpty(response)) message += "\n" + response;
                    final String error = message;
                    mainHandler.post(() -> {
                        setLoading(false);
                        Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                    });
                }
            } catch (Exception e) {
                String error = e.getMessage() == null
                        ? "Не удалось подключиться к серверу" : e.getMessage();
                mainHandler.post(() -> {
                    setLoading(false);
                    Toast.makeText(this, error, Toast.LENGTH_LONG).show();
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
        registerButton.setEnabled(!loading);
        loginInput.setEnabled(!loading);
        passwordInput.setEnabled(!loading);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
