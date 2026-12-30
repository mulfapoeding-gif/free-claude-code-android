package com.mulfapoeding.fcc;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Talks to a Free Claude Code (FCC) server through its Anthropic-compatible
 * Messages API: POST /v1/messages and GET /v1/models.
 */
public final class FccClient {

    public interface StreamListener {
        void onDelta(String text);

        void onDone();

        void onError(String message);
    }

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 120000;

    private FccClient() {
    }

    public static String normalizeBaseUrl(String raw) {
        String url = raw == null ? "" : raw.trim();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    private static void applyAuth(HttpURLConnection conn, String token) {
        if (token != null && !token.isEmpty()) {
            conn.setRequestProperty("x-api-key", token);
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
    }

    public static List<String> fetchModels(String baseUrl, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(baseUrl + "/v1/models?view=messages").openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("anthropic-version", "2023-06-01");
            applyAuth(conn, token);

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                InputStream err = conn.getErrorStream();
                throw new IllegalStateException(errorMessage(err != null ? readAll(err) : "", code));
            }

            JSONObject obj = new JSONObject(readAll(conn.getInputStream()));
            JSONArray data = obj.optJSONArray("data");
            List<String> ids = new ArrayList<>();
            if (data != null) {
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    String id = item.optString("id", "");
                    if (!id.isEmpty() && !ids.contains(id)) {
                        ids.add(id);
                    }
                }
            }
            return ids;
        } finally {
            conn.disconnect();
        }
    }

    public static void streamMessage(String baseUrl, String token, String model,
                                     List<ChatMessage> history, StreamListener listener) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(baseUrl + "/v1/messages");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Accept", "text/event-stream, application/json");
            conn.setRequestProperty("anthropic-version", "2023-06-01");
            applyAuth(conn, token);

            JSONObject body = new JSONObject();
            body.put("model", model);
            body.put("max_tokens", 2048);
            body.put("stream", true);
            JSONArray msgs = new JSONArray();
            for (ChatMessage m : history) {
                JSONObject o = new JSONObject();
                o.put("role", m.role);
                o.put("content", m.content);
                msgs.put(o);
            }
            body.put("messages", msgs);

            byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(payload);
            }

            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                InputStream err = conn.getErrorStream();
                String errBody = err != null ? readAll(err) : "";
                listener.onError(errorMessage(errBody, code));
                return;
            }

            StringBuilder all = new StringBuilder();
            boolean streamOk = true;
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line = br.readLine();
                if (line == null) {
                    listener.onError("Empty response from server");
                    return;
                }
                if (line.trim().startsWith("{")) {
                    StringBuilder jsonBody = new StringBuilder(line);
                    while ((line = br.readLine()) != null) {
                        jsonBody.append('\n').append(line);
                    }
                    parsePlainResponse(jsonBody.toString(), listener, all);
                    return;
                }

                String sseData = null;
                while (true) {
                    if (line != null && line.startsWith("data:")) {
                        String chunk = line.substring(5).trim();
                        sseData = sseData == null ? chunk : sseData + "\n" + chunk;
                    } else if (line == null || line.isEmpty()) {
                        if (sseData != null) {
                            if (!handleEvent(sseData, listener, all)) {
                                streamOk = false;
                                break;
                            }
                            sseData = null;
                        }
                        if (line == null) {
                            break;
                        }
                    }
                    line = br.readLine();
                }
            }
            if (streamOk) {
                listener.onDone();
            }
        } catch (Exception e) {
            String msg = e.getMessage();
            listener.onError(msg == null || msg.isEmpty() ? e.toString() : msg);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static boolean handleEvent(String data, StreamListener listener, StringBuilder all) {
        if (data.equals("[DONE]")) {
            return true;
        }
        try {
            JSONObject obj = new JSONObject(data);
            String type = obj.optString("type", "");
            if ("content_block_delta".equals(type)) {
                JSONObject delta = obj.optJSONObject("delta");
                String text = delta != null ? delta.optString("text", "") : "";
                if (!text.isEmpty()) {
                    all.append(text);
                    listener.onDelta(text);
                }
            } else if ("error".equals(type)) {
                JSONObject error = obj.optJSONObject("error");
                String msg = error != null ? error.optString("message", "") : "";
                listener.onError(msg.isEmpty() ? "Server stream error" : msg);
                return false;
            }
        } catch (Exception ignored) {
            // Ignore keep-alive or malformed events that are not JSON.
        }
        return true;
    }

    private static void parsePlainResponse(String body, StreamListener listener, StringBuilder all) {
        try {
            JSONObject obj = new JSONObject(body);
            if (obj.has("error")) {
                listener.onError(errorMessage(body, 200));
                return;
            }
            JSONArray content = obj.optJSONArray("content");
            if (content != null) {
                StringBuilder text = new StringBuilder();
                for (int i = 0; i < content.length(); i++) {
                    JSONObject block = content.optJSONObject(i);
                    if (block != null && "text".equals(block.optString("type"))) {
                        text.append(block.optString("text", ""));
                    }
                }
                if (text.length() > 0) {
                    all.append(text);
                    listener.onDelta(text.toString());
                }
            }
            listener.onDone();
        } catch (Exception e) {
            listener.onError("Could not parse server response");
        }
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static String errorMessage(String body, int code) {
        try {
            JSONObject obj = new JSONObject(body);
            if (obj.has("error")) {
                Object err = obj.get("error");
                if (err instanceof JSONObject) {
                    String msg = ((JSONObject) err).optString("message", "");
                    if (!msg.isEmpty()) {
                        return msg;
                    }
                }
            }
            if (obj.has("detail")) {
                Object d = obj.opt("detail");
                if (d != null && d != JSONObject.NULL) {
                    return String.valueOf(d);
                }
            }
        } catch (Exception ignored) {
            // Body is not JSON. Fall through to plain text.
        }
        String trimmed = body == null ? "" : body.trim();
        if (!trimmed.isEmpty()) {
            return trimmed.length() > 300 ? trimmed.substring(0, 300) : trimmed;
        }
        return "HTTP " + code;
    }
}
