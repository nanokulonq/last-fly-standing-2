package lfs.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;

interface BotApi {
    JsonNode call(String method, Map<String, Object> params) throws IOException, InterruptedException;

    final class Failure extends IOException {
        final int status;
        final int retry;
        final boolean unchanged;
        Failure(int status, int retry, String description) {
            super("Telegram API status " + status);
            this.status = status;
            this.retry = Math.clamp(retry, 1, 3600);
            unchanged = description.contains("message is not modified");
        }
    }

    final class Http implements BotApi, AutoCloseable {
        private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
        private final ObjectMapper mapper = new ObjectMapper();
        private final String base;

        Http(String token, String api) { base = api + "/bot" + token + "/"; }

        @Override public JsonNode call(String method, Map<String, Object> params) throws IOException, InterruptedException {
            var request = HttpRequest.newBuilder(URI.create(base + method))
                    .timeout(Duration.ofSeconds(method.equals("getUpdates") ? 32 : 10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(params))).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            JsonNode body = mapper.readTree(response.body());
            if (!body.path("ok").asBoolean()) throw new Failure(body.path("error_code").asInt(response.statusCode()),
                    body.path("parameters").path("retry_after").asInt(5), body.path("description").asText());
            return body.path("result");
        }

        @Override public void close() { client.shutdownNow(); }
    }
}
