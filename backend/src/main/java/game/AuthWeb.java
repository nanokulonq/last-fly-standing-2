package game;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.reactive.function.server.*;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Configuration
class AuthWeb {
    static final String ATTRIBUTE = AuthSession.class.getName();
    private final AuthSettings settings;
    private final AuthDatabase database;
    private final TelegramLogin telegram;
    private final ObjectMapper json = new ObjectMapper();

    AuthWeb(AuthSettings settings, AuthDatabase database, TelegramLogin telegram) { this.settings = settings; this.database = database; this.telegram = telegram; }
    private ResponseCookie cookie(String name, String value, long seconds) {
        return ResponseCookie.from(name, value).httpOnly(true).secure(settings.secure).sameSite("Lax").path("/").maxAge(Duration.ofSeconds(seconds)).build();
    }
    private String cookie(ServerRequest request, String name) { HttpCookie cookie = request.cookies().getFirst(name); return cookie == null ? null : cookie.getValue(); }
    private Map<String, Object> profile(AuthSession auth) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("user", auth == null ? null : new AuthDatabase.User(auth.userId, auth.username, auth.role));
        body.put("csrfToken", auth == null ? null : auth.csrfToken);
        body.put("loginAvailable", settings.configured()); return body;
    }
    @Bean RouterFunction<ServerResponse> authRoutes() {
        return RouterFunctions.route()
                .GET("/api/auth/me", request -> ServerResponse.ok().bodyValue(profile((AuthSession) request.attributes().get(ATTRIBUTE))))
                .GET("/api/progression/me", request -> database.progress(((AuthSession) request.attributes().get(ATTRIBUTE)).userId)
                        .flatMap(progress -> ServerResponse.ok().bodyValue(progress)))
                .PUT("/api/progression/me", request -> request.bodyToMono(String.class).defaultIfEmpty("").flatMap(body -> {
                    JsonNode node;
                    try { node = json.readTree(body); } catch (Exception ex) { return Mono.error(new AuthFailure(400, "Invalid ability selection.")); }
                    if (node == null || !node.isObject() || node.size() != 1 || !node.path("selected").isTextual())
                        return Mono.error(new AuthFailure(400, "Invalid ability selection."));
                    return database.selectProgress(((AuthSession) request.attributes().get(ATTRIBUTE)).userId, node.path("selected").asText())
                            .flatMap(progress -> ServerResponse.ok().bodyValue(progress));
                }))
                .GET("/api/statistics/me", request -> database.statistics(((AuthSession) request.attributes().get(ATTRIBUTE)).userId)
                        .flatMap(stats -> ServerResponse.ok().bodyValue(stats)))
                .GET("/api/leaderboard", request -> {
                    AuthDatabase.StatisticMetric metric;
                    try { metric = AuthDatabase.StatisticMetric.valueOf(request.queryParam("metric").orElse("maxWave")); }
                    catch (IllegalArgumentException ex) { return Mono.error(new AuthFailure(400, "Unknown leaderboard metric.")); }
                    return database.leaderboard(metric).flatMap(entries -> ServerResponse.ok().bodyValue(Map.of("entries", entries)));
                })
                .GET("/api/auth/telegram", request -> Mono.defer(() -> {
                    TelegramLogin.Start start = telegram.start(request.queryParam("room").orElse(null), cookie(request, settings.flowCookieName()));
                    return ServerResponse.temporaryRedirect(URI.create(start.location())).cookie(cookie(settings.flowCookieName(), start.cookie(), AuthSettings.LOGIN_SECONDS)).build();
                }))
                .GET("/api/auth/callback", this::callback)
                .POST("/api/auth/logout", request -> database.logout((AuthSession) request.attributes().get(ATTRIBUTE))
                        .flatMap(done -> ServerResponse.noContent().cookie(cookie(settings.cookieName(), "", 0)).build()))
                .PUT("/api/profile", request -> request.bodyToMono(String.class).defaultIfEmpty("").flatMap(body -> {
                    JsonNode node;
                    try { node = json.readTree(body); } catch (Exception ex) { return Mono.error(new AuthFailure(400, "Invalid profile request.")); }
                    if (node == null || !node.isObject() || node.size() != 1 || !node.path("username").isTextual()) return Mono.error(new AuthFailure(400, "Invalid profile request."));
                    return database.chooseUsername((AuthSession) request.attributes().get(ATTRIBUTE), node.path("username").asText())
                            .flatMap(user -> ServerResponse.ok().bodyValue(Map.of("user", user)));
                }))
                .build().filter((request, next) -> next.handle(request)
                        .onErrorResume(AuthFailure.class, ex -> ServerResponse.status(ex.status).bodyValue(Map.of("error", ex.getMessage()))));
    }
    private Mono<ServerResponse> callback(ServerRequest request) {
        return Mono.defer(() -> {
            TelegramLogin.Flow flow = telegram.consume(request.queryParam("state").orElse(null), cookie(request, settings.flowCookieName()));
            return telegram.verify(request.queryParam("code").orElse(null), flow)
                    .flatMap(subject -> database.login(settings.issuer, subject, cookie(request, settings.cookieName())))
                    .flatMap(login -> ServerResponse.seeOther(URI.create(flow.returnTo()))
                            .cookie(cookie(settings.cookieName(), login.token(), AuthSettings.SESSION_SECONDS))
                            .cookie(cookie(settings.flowCookieName(), "", 0)).build())
                    .onErrorResume(ex -> loginFailure(flow.returnTo()));
        }).onErrorResume(ex -> loginFailure("/"));
    }
    private Mono<ServerResponse> loginFailure(String returnTo) {
        return ServerResponse.seeOther(URI.create(returnTo + (returnTo.contains("?") ? "&" : "?") + "authError=telegram"))
                .cookie(cookie(settings.flowCookieName(), "", 0)).build();
    }
    @Bean @Order(Ordered.HIGHEST_PRECEDENCE) WebFilter authentication() {
        return (exchange, chain) -> {
            String path = exchange.getRequest().getPath().value();
            boolean statistics = path.equals("/api/statistics/me") || path.equals("/api/leaderboard") || path.equals("/api/progression/me");
            if (path.startsWith("/api/auth/") || path.equals("/api/profile") || statistics) {
                exchange.getResponse().getHeaders().setCacheControl("no-store");
                exchange.getResponse().getHeaders().set("Referrer-Policy", "no-referrer");
            }
            boolean socket = path.equals("/ws");
            boolean me = path.equals("/api/auth/me");
            boolean mutation = path.equals("/api/profile") || path.equals("/api/auth/logout") || path.equals("/api/progression/me") && !exchange.getRequest().getMethod().name().equals("GET");
            if (!socket && !me && !mutation && !statistics) return chain.filter(exchange);
            if ((socket || mutation) && !settings.publicOrigin.equals(exchange.getRequest().getHeaders().getOrigin())) return reject(exchange, 403, "Request origin is not allowed.");
            HttpCookie cookie = exchange.getRequest().getCookies().getFirst(settings.cookieName());
            return database.authenticate(cookie == null ? null : cookie.getValue(), false)
                    .map(auth -> {
                        exchange.getAttributes().put(ATTRIBUTE, auth);
                        Mono<Void> response;
                        if (mutation && !AuthDatabase.same(auth.csrfToken, exchange.getRequest().getHeaders().getFirst("X-CSRF-Token")))
                            response = reject(exchange, 403, "Invalid request token. Reload the page.");
                        else if (socket && auth.username == null) response = reject(exchange, 403, "Choose a username before playing.");
                        else response = chain.filter(exchange.mutate().principal(Mono.just(auth)).build());
                        return response;
                    })
                    .defaultIfEmpty(me ? chain.filter(exchange) : reject(exchange, 401, "Please sign in with Telegram."))
                    .flatMap(response -> response);
        };
    }
    private Mono<Void> reject(ServerWebExchange exchange, int status, String message) {
        return Mono.defer(() -> {
            exchange.getResponse().setStatusCode(HttpStatus.valueOf(status));
            exchange.getResponse().getHeaders().set("Content-Type", "application/json");
            try { return exchange.getResponse().writeWith(Mono.just(exchange.getResponse().bufferFactory().wrap(json.writeValueAsBytes(Map.of("error", message))))); }
            catch (Exception ex) { return exchange.getResponse().setComplete(); }
        });
    }
}
