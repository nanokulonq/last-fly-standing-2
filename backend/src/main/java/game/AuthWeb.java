package game;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.reactive.function.server.*;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Configuration
class AuthWeb {
    static final String ATTRIBUTE = AuthSession.class.getName();
    private static final Set<String> LOOPBACK_PEERS = Set.of("127.0.0.1", "::1", "::ffff:127.0.0.1");
    private final AuthSettings settings;
    private final AuthDatabase database;
    private final TelegramLogin telegram;
    private final ObjectMapper json = new ObjectMapper();

    AuthWeb(AuthSettings settings, AuthDatabase database, TelegramLogin telegram) { this.settings = settings; this.database = database; this.telegram = telegram; }
    private ResponseCookie cookie(String name, String value, long seconds) {
        return ResponseCookie.from(name, value).httpOnly(true).secure(settings.secure).sameSite("Lax").path("/").maxAge(Duration.ofSeconds(seconds)).build();
    }
    private String cookie(ServerRequest request, String name) { HttpCookie cookie = request.cookies().getFirst(name); return cookie == null ? null : cookie.getValue(); }
    private boolean localRequest(ServerHttpRequest request) {
        var peer = request.getRemoteAddress();
        var headers = request.getHeaders();
        List<String> forwardedFor = headers.get("X-Forwarded-For");
        // Vite appends the client address to this header. Require a single loopback hop.
        return settings.localAuthority != null && peer != null && peer.getAddress() != null && peer.getAddress().isLoopbackAddress()
                && List.of(settings.localAuthority).equals(headers.get(HttpHeaders.HOST)) && !headers.containsHeader("Forwarded")
                && (forwardedFor == null || forwardedFor.size() == 1 && LOOPBACK_PEERS.contains(forwardedFor.getFirst()));
    }
    private static boolean defense(ServerRequest request) {
        return switch (request.queryParam("game").orElse("CLASSIC")) {
            case "CLASSIC" -> false;
            case "TOWER_DEFENSE" -> true;
            default -> throw new AuthFailure(400, "Unknown match mode.");
        };
    }
    private Map<String, Object> profile(AuthSession auth, boolean localLoginAvailable) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("user", auth == null ? null : new AuthDatabase.User(auth.userId, auth.username, auth.role));
        body.put("csrfToken", auth == null ? null : auth.csrfToken);
        body.put("loginAvailable", settings.configured());
        body.put("localLoginAvailable", localLoginAvailable);
        return body;
    }
    @Bean RouterFunction<ServerResponse> authRoutes() {
        return RouterFunctions.route()
                .GET("/api/auth/me", request -> ServerResponse.ok().bodyValue(profile((AuthSession) request.attributes().get(ATTRIBUTE),
                        localRequest(request.exchange().getRequest()))))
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
                .GET("/api/statistics/me", request -> Mono.defer(() -> {
                    long userId = ((AuthSession) request.attributes().get(ATTRIBUTE)).userId;
                    Mono<?> statistics = defense(request) ? database.defenseStatistics(userId) : database.statistics(userId);
                    return statistics.flatMap(stats -> ServerResponse.ok().bodyValue(stats));
                }))
                .GET("/api/leaderboard", request -> Mono.defer(() -> {
                    boolean defense = defense(request);
                    String metric = request.queryParam("metric").orElse("maxWave");
                    Mono<? extends List<?>> leaders;
                    try {
                        leaders = defense ? database.defenseLeaderboard(AuthDatabase.DefenseMetric.valueOf(metric))
                                : database.leaderboard(AuthDatabase.StatisticMetric.valueOf(metric));
                    } catch (IllegalArgumentException ex) { return Mono.error(new AuthFailure(400, "Unknown leaderboard metric.")); }
                    return leaders.flatMap(entries -> ServerResponse.ok().bodyValue(Map.of("entries", entries)));
                }))
                .GET("/api/auth/telegram", request -> Mono.defer(() -> {
                    TelegramLogin.Start start = telegram.start(request.queryParam("room").orElse(null), cookie(request, settings.flowCookieName()),
                            request.queryParam("view").orElse(""), request.queryParam("from").orElse("").equals("telegram"));
                    return ServerResponse.temporaryRedirect(URI.create(start.location())).cookie(cookie(settings.flowCookieName(), start.cookie(), AuthSettings.LOGIN_SECONDS)).build();
                }))
                .GET("/api/auth/callback", this::callback)
                .POST("/api/auth/local", this::localLogin)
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
    private Mono<ServerResponse> localLogin(ServerRequest request) {
        if (!localRequest(request.exchange().getRequest())) return ServerResponse.notFound().build();
        if (!List.of(settings.publicOrigin).equals(request.headers().header(HttpHeaders.ORIGIN)))
            return Mono.error(new AuthFailure(403, "Request origin is not allowed."));
        return database.loginLocal(cookie(request, settings.cookieName()))
                .flatMap(login -> ServerResponse.ok().cookie(cookie(settings.cookieName(), login.token(), AuthSettings.SESSION_SECONDS))
                        .bodyValue(profile(login.session(), true)));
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
            return database.authenticate(cookie == null ? null : cookie.getValue(), false, localRequest(exchange.getRequest()))
                    .map(auth -> {
                        exchange.getAttributes().put(ATTRIBUTE, auth);
                        Mono<Void> response;
                        if (mutation && !AuthDatabase.same(auth.csrfToken, exchange.getRequest().getHeaders().getFirst("X-CSRF-Token")))
                            response = reject(exchange, 403, "Invalid request token. Reload the page.");
                        else if (socket && auth.username == null) response = reject(exchange, 403, "Choose a username before playing.");
                        else response = chain.filter(exchange.mutate().principal(Mono.just(auth)).build());
                        return response;
                    })
                    .defaultIfEmpty(me ? chain.filter(exchange) : reject(exchange, 401, "Please sign in."))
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
