package yessethome.kz;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

/** Tiny HTTP client for the tests: real requests against the running server. */
final class Api {

    static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    record Res(int status, HttpResponse<String> raw) {
        JsonNode json() {
            return raw.body() == null || raw.body().isEmpty() ? null : JSON.readTree(raw.body());
        }

        String code() {
            return json().path("code").asString();
        }

        String header(String name) {
            return raw.headers().firstValue(name).orElse(null);
        }
    }

    private final String base;

    Api(int port) {
        this.base = "http://localhost:" + port + "/api/v1";
    }

    Res get(String path, String token) {
        return send("GET", path, token, null);
    }

    Res delete(String path, String token) {
        return send("DELETE", path, token, null);
    }

    Res post(String path, String token, Object body) {
        return send("POST", path, token, body);
    }

    Res put(String path, String token, Object body) {
        return send("PUT", path, token, body);
    }

    Res send(String method, String path, String token, Object body) {
        var b = HttpRequest.newBuilder(URI.create(base + path)).header("Accept", "application/json");
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (body != null) {
            b.header("Content-Type", "application/json");
            b.method(method, HttpRequest.BodyPublishers.ofString(body instanceof String s ? s : JSON.writeValueAsString(body)));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return send(b.build());
    }

    Res raw(String method, String path, String token, String contentType, byte[] body) {
        var b = HttpRequest.newBuilder(URI.create(base + path)).header("Content-Type", contentType)
                .method(method, HttpRequest.BodyPublishers.ofByteArray(body));
        if (token != null) b.header("Authorization", "Bearer " + token);
        return send(b.build());
    }

    private static Res send(HttpRequest r) {
        try {
            var res = HTTP.send(r, HttpResponse.BodyHandlers.ofString());
            return new Res(res.statusCode(), res);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    String login(String login, String password) {
        Res r = post("/auth/login", null, Map.of("login", login, "password", password));
        if (r.status() != 200) throw new AssertionError("login failed: " + r.status() + " " + r.raw().body());
        return r.json().get("token").asString();
    }
}
