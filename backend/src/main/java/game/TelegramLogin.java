package game;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.http.client.ReactorClientHttpRequestFactory;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;
import reactor.netty.http.client.HttpClient;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
final class TelegramLogin {
    record Flow(String bindingHash, String nonce, String verifier, String returnTo, long expiresAt) {}
    record Start(String location, String cookie) {}
    private final AuthSettings settings;
    private final AuthDatabase database;
    private final Map<String, Flow> pending = new HashMap<>();
    private final Scheduler verification = Schedulers.newBoundedElastic(2, 64, "telegram-verification");
    private final WebClient client = WebClient.builder().codecs(c -> c.defaultCodecs().maxInMemorySize(65536)).build();
    private final ObjectMapper json = new ObjectMapper().enable(com.fasterxml.jackson.core.JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    private final NimbusJwtDecoder decoder;

    TelegramLogin(AuthSettings settings, AuthDatabase database) {
        this.settings = settings; this.database = database;
        // Telegram may gzip its signing keys even without an Accept-Encoding header.
        var http = new ReactorClientHttpRequestFactory(HttpClient.create().compress(true));
        http.setConnectTimeout(Duration.ofSeconds(5)); http.setReadTimeout(Duration.ofSeconds(5));
        decoder = NimbusJwtDecoder.withJwkSetUri(settings.jwksUri).jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(new RestTemplate(http)).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(settings.issuer));
    }
    Start start(String room, String previousCookie) { return start(room, previousCookie, "", false); }

    synchronized Start start(String room, String previousCookie, String view, boolean autoJoin) {
        if (!settings.configured()) throw new AuthFailure(503, "Telegram login is not configured.");
        pending.values().removeIf(flow -> flow.expiresAt() <= Instant.now().getEpochSecond());
        if (previousCookie != null) {
            String[] parts = previousCookie.split("\\.", -1);
            if (parts.length == 2) {
                Flow old = pending.get(parts[0]);
                if (old != null && AuthDatabase.same(old.bindingHash(), AuthDatabase.hash(parts[1]))) pending.remove(parts[0]);
            }
        }
        if (pending.size() >= 256) throw new AuthFailure(429, "Too many login attempts. Please try again later.");
        String state = database.randomToken(), binding = database.randomToken(), verifier = database.randomToken(), nonce = database.randomToken();
        String returnTo = "/";
        if (room != null && room.matches("[A-Z2-9]{6}")) returnTo = "/?room=" + room + (autoJoin ? "&from=telegram" : "");
        else if ("statistics".equals(view) || "leaderboard".equals(view)) returnTo = "/?view=" + view;
        pending.put(state, new Flow(AuthDatabase.hash(binding), nonce, verifier, returnTo, Instant.now().getEpochSecond() + AuthSettings.LOGIN_SECONDS));
        String challenge = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.HexFormat.of().parseHex(AuthDatabase.hash(verifier)));
        String location = UriComponentsBuilder.fromUriString(settings.authorizationUri)
                .queryParam("client_id", settings.clientId).queryParam("redirect_uri", settings.callback())
                .queryParam("response_type", "code").queryParam("scope", "openid").queryParam("state", state)
                .queryParam("nonce", nonce).queryParam("code_challenge", challenge).queryParam("code_challenge_method", "S256")
                .build().encode().toUriString();
        return new Start(location, state + "." + binding);
    }
    synchronized Flow consume(String state, String cookie) {
        if (state == null || state.length() > 128 || cookie == null || cookie.length() > 256) throw new AuthFailure(400, "Telegram login failed. Please try again.");
        String[] parts = cookie.split("\\.", -1);
        Flow flow = pending.get(state);
        if (parts.length != 2 || !AuthDatabase.same(parts[0], state) || flow == null
                || !AuthDatabase.same(flow.bindingHash(), AuthDatabase.hash(parts[1]))) throw new AuthFailure(400, "Telegram login failed. Please try again.");
        pending.remove(state);
        if (flow.expiresAt() <= Instant.now().getEpochSecond()) throw new AuthFailure(400, "Telegram login failed. Please try again.");
        return flow;
    }
    Mono<String> verify(String code, Flow flow) {
        if (code == null || code.isBlank() || code.length() > 4096) return Mono.error(new AuthFailure(400, "Telegram login failed. Please try again."));
        return client.post().uri(settings.tokenUri).headers(h -> h.setBasicAuth(settings.clientId, settings.clientSecret))
                .body(BodyInserters.fromFormData("grant_type", "authorization_code").with("code", code)
                        .with("redirect_uri", settings.callback()).with("client_id", settings.clientId).with("code_verifier", flow.verifier()))
                .retrieve().bodyToMono(String.class).timeout(Duration.ofSeconds(10))
                .flatMap(body -> Mono.fromCallable(() -> {
                    String encoded = json.readTree(body).path("id_token").asText();
                    Jwt jwt = decoder.decode(encoded);
                    // Nimbus normalizes registered claims before conversion; inspect the signed payload's actual type.
                    var rawSubject = json.readTree(java.util.Base64.getUrlDecoder().decode(encoded.split("\\.")[1])).path("sub");
                    String subject = rawSubject.isTextual() ? rawSubject.textValue() : "";
                    if (subject.isBlank() || subject.length() > 255
                            || !jwt.getAudience().contains(settings.clientId) || jwt.getExpiresAt() == null
                            || !jwt.getExpiresAt().isAfter(Instant.now()) || jwt.getIssuedAt() == null
                            || jwt.getIssuedAt().isAfter(Instant.now().plusSeconds(60))
                            || !AuthDatabase.same(jwt.getClaimAsString("nonce"), flow.nonce()))
                        throw new AuthFailure(400, "Telegram login failed. Please try again.");
                    return subject;
                }).subscribeOn(verification));
    }
    @PreDestroy void close() { verification.dispose(); synchronized (this) { pending.clear(); } }
}
