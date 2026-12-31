package lfs.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import lfs.telegram.MessageStore.Address;

import java.io.IOException;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;

/** One bounded inbox, one writer for posts. Polling never delays pending room edits. */
public final class TelegramBot implements AutoCloseable {
    private static final int MAX_POSTS = 256;
    private static final long MENU_MS = TimeUnit.MINUTES.toMillis(10);
    private static final System.Logger LOG = System.getLogger(TelegramBot.class.getName());
    private record Key(long chat, long message) {}
    private static final class Post {
        final Address address;
        final long author, deadline;
        RoomCard.Feed feed;
        RoomCard rendered;
        Messages.Message sent;
        long retryAt;
        boolean retiring, plain;

        Post(Address address, long author, long deadline) {
            this.address = address;
            this.author = author;
            this.deadline = deadline;
        }
    }

    private final BotApi api;
    private final String origin;
    private final RoomCard.Rooms rooms;
    private final MessageStore store;
    private final BlockingQueue<JsonNode> inbox = new ArrayBlockingQueue<>(32);
    private final LinkedHashMap<Key, Post> posts = new LinkedHashMap<>();
    private final Map<Long, Long> chatCooldown = new HashMap<>();
    private final Thread worker = Thread.ofVirtual().name("telegram-messages").unstarted(this::run);
    private final Thread poller = Thread.ofVirtual().name("telegram-poll").unstarted(this::poll);
    private final String overrides;
    private Emoji emoji = new Emoji(Map.of());
    private long botId, nextEdit;
    private String username;
    private volatile boolean stopping;

    public static TelegramBot start(String token, String origin, String overrides, RoomCard.Rooms rooms, MessageStore store) {
        if (token.isBlank()) return null;
        // A fixed fake credential is the only way to select a loopback test transport.
        String api = "https://api.telegram.org";
        if (token.equals("test") && origin.startsWith("http://localhost:")) {
            int port = Integer.getInteger("lfs.test.telegram.port", 0);
            if (port < 1 || port > 65535) return null;
            api = "http://127.0.0.1:" + port;
        } else if (!token.matches("[0-9]+:[A-Za-z0-9_-]+") || !"https".equals(URI.create(origin).getScheme())) {
            LOG.log(System.Logger.Level.WARNING, "Room bot disabled: check bot token and public HTTPS origin.");
            return null;
        }
        var bot = new TelegramBot(new BotApi.Http(token, api), origin, overrides, rooms, store);
        bot.worker.start();
        return bot;
    }

    TelegramBot(BotApi api, String origin, String overrides, RoomCard.Rooms rooms, MessageStore store) {
        this.api = api;
        this.origin = origin;
        this.rooms = rooms;
        this.store = store;
        this.overrides = overrides;
    }

    void initialize() throws IOException, InterruptedException {
        JsonNode me = api.call("getMe", Map.of());
        botId = me.path("id").asLong();
        username = me.path("username").asText();
        if (botId <= 0 || username.isBlank()) throw new IOException("Missing bot identity");
        if (!api.call("getWebhookInfo", Map.of()).path("url").asText().isEmpty()) {
            LOG.log(System.Logger.Level.WARNING, "Bot has an active webhook. Its settings are unchanged and /lfs stays unavailable until it is removed.");
        }
        for (Address address : store.previous(botId)) {
            posts.put(new Key(address.chat(), address.message()), new Post(address, 0, 0));
        }
        if (!overrides.equalsIgnoreCase("off")) {
            try {
                JsonNode set = api.call("getStickerSet", Map.of("name", "LastFlyStanding"));
                emoji = Emoji.fromSet(set.path("stickers"), overrides);
            } catch (IOException unavailable) {
                LOG.log(System.Logger.Level.WARNING, "Emoji set unavailable. Using configured IDs and standard emoji.");
                emoji = Emoji.fromSet(null, overrides);
            }
        }
        publishCommands();
    }

    /** Fills the client's command menu. Russian is the fallback for every language without its own list. */
    private void publishCommands() throws InterruptedException {
        try {
            api.call("setMyCommands", Map.of("commands", commands("Создать комнату: Классика или Tower Defense")));
            api.call("setMyCommands", Map.of("commands", commands("Create a room: Classic or Tower Defense"), "language_code", "en"));
        } catch (IOException unavailable) {
            LOG.log(System.Logger.Level.WARNING, "Command menu not updated. /lfs still works when typed.");
        }
    }

    private static List<Map<String, String>> commands(String description) {
        return List.of(Map.of("command", "lfs", "description", description));
    }

    private void run() {
        try {
            while (!stopping) {
                try { initialize(); break; }
                catch (IOException | RuntimeException failure) { pause("initialization", failure); }
            }
            if (stopping) return;
            poller.start();
            while (!stopping) {
                JsonNode update = inbox.poll(150, TimeUnit.MILLISECONDS);
                try {
                    if (update != null) {
                        try { accept(update, System.currentTimeMillis()); }
                        catch (BotApi.Failure rejected) {
                            // A stale callback or a chat without posting rights must not delay other rooms.
                            if (rejected.status != 400 && rejected.status != 403) throw rejected;
                        }
                    }
                    flush(System.currentTimeMillis());
                } catch (IOException | RuntimeException failure) {
                    // Do not log exceptions/URLs: an HTTP request contains the bot credential.
                    pause("message processing", failure);
                }
            }
        } catch (InterruptedException shutdown) { Thread.currentThread().interrupt(); }
    }

    private void poll() {
        long offset = 0;
        try {
            while (!stopping) {
                try {
                    var batch = api.call("getUpdates", Map.of("offset", offset, "timeout", 20, "limit", 16,
                            "allowed_updates", List.of("message", "callback_query")));
                    for (JsonNode update : batch) {
                        long id = update.path("update_id").asLong(-1);
                        if (id < offset) continue;
                        inbox.put(update);
                        offset = id + 1;
                    }
                } catch (IOException | RuntimeException failure) { pause("polling", failure); }
            }
        } catch (InterruptedException shutdown) { Thread.currentThread().interrupt(); }
    }

    private void pause(String operation, Exception failure) throws InterruptedException {
        int seconds = 5;
        if (failure instanceof BotApi.Failure apiFailure) {
            if (apiFailure.status == 409) {
                LOG.log(System.Logger.Level.WARNING, "Bot polling conflict. Check webhook and other pollers.");
                seconds = 60;
            } else if (apiFailure.status == 429) seconds = apiFailure.retry;
        }
        LOG.log(System.Logger.Level.WARNING, "Room bot " + operation + " failed. Retrying in " + seconds + "s.");
        TimeUnit.SECONDS.sleep(seconds);
    }

    void accept(JsonNode update, long now) throws IOException, InterruptedException {
        if (update.has("callback_query")) { choose(update.get("callback_query"), now); return; }
        JsonNode message = update.path("message");
        String command = message.path("text").asText().strip();
        if (!command.equals("/lfs") && !command.equalsIgnoreCase("/lfs@" + username)) return;
        JsonNode from = message.path("from");
        long author = from.path("id").asLong(), chat = message.path("chat").path("id").asLong();
        if (chat == 0 || author <= 0 || from.path("is_bot").asBoolean() || message.has("sender_chat")) return;
        if (message.has("date") && now - message.path("date").asLong() * 1000 > MENU_MS) return;
        if (posts.size() >= MAX_POSTS) return;
        boolean en = from.path("language_code").asText().toLowerCase(Locale.ROOT).startsWith("en");
        var payload = new HashMap<>(new Messages(en, origin, emoji).menu().payload(chat));
        if (message.path("is_topic_message").asBoolean() && message.has("message_thread_id"))
            payload.put("message_thread_id", message.path("message_thread_id").asLong());
        long id;
        try {
            id = api.call("sendMessage", payload).path("message_id").asLong();
        } catch (BotApi.Failure failure) {
            // Only an explicit flood rejection is safe to resend. A timed-out POST may already exist.
            if (failure.status != 429 || failure.retry * 1000L >= MENU_MS) throw failure;
            TimeUnit.SECONDS.sleep(failure.retry);
            id = api.call("sendMessage", payload).path("message_id").asLong();
        }
        if (id <= 0) return;
        var address = new Address(chat, id, en);
        posts.put(new Key(chat, id), new Post(address, author, now + MENU_MS));
        store.remember(botId, address);
    }

    private void choose(JsonNode query, long now) throws IOException, InterruptedException {
        String data = query.path("data").asText();
        if (!data.equals("lfs:classic") && !data.equals("lfs:td")) return;
        JsonNode message = query.path("message");
        var key = new Key(message.path("chat").path("id").asLong(), message.path("message_id").asLong());
        Post post = posts.get(key);
        boolean en = query.path("from").path("language_code").asText().startsWith("en");
        String reply;
        if (post == null || post.retiring || post.feed != null || now >= post.deadline) {
            reply = en ? "Menu no longer active. Send /lfs" : "Меню уже закрыто. Отправьте /lfs";
        } else if (query.path("from").path("id").asLong() != post.author) {
            reply = en ? "Send /lfs to create your own room" : "Чтобы создать свою комнату, отправьте /lfs";
        } else {
            var reservation = rooms.reserve(data.equals("lfs:td"));
            try { post.feed = reservation.completeOnTimeout(null, 2, TimeUnit.SECONDS).get(); }
            catch (ExecutionException failure) { post.feed = null; }
            reply = post.feed == null ? (en ? "Server busy. Try again later." : "Сервер занят. Попробуйте позже.") : "";
        }
        api.call("answerCallbackQuery", Map.of("callback_query_id", query.path("id").asText(), "text", reply));
    }

    /** Rotate after each write and collapse bursts into the latest immutable room state. */
    void flush(long now) throws InterruptedException {
        if (now < nextEdit) return;
        chatCooldown.values().removeIf(until -> until <= now);
        for (var entry : posts.entrySet()) {
            var post = entry.getValue();
            if (post.retiring) { forget(entry.getKey(), post); return; }
            long chat = post.address.chat();
            if (now < post.retryAt || chatCooldown.containsKey(chat)) continue;
            var feed = post.feed;
            boolean closed = feed == null ? now >= post.deadline : feed.closed();
            RoomCard current = feed == null ? null : feed.latest();
            if (!closed && current == post.rendered) continue;
            var renderer = new Messages(post.address.english(), origin, post.plain ? new Emoji(Map.of()) : emoji);
            var next = current == null ? renderer.expired(post.author != 0) : renderer.room(current, closed);
            if (!closed && next.equals(post.sent)) { post.rendered = current; continue; }
            var body = new HashMap<>(next.payload(chat));
            body.put("message_id", post.address.message());
            nextEdit = now + 60;
            chatCooldown.put(chat, now + (chat < 0 ? 3100 : 1050));
            try {
                api.call("editMessageText", body);
            } catch (BotApi.Failure ex) {
                if (ex.status == 429) { nextEdit = now + ex.retry * 1000L; return; }
                if (!ex.unchanged) {
                    if (ex.status == 400 && next.text().contains("<tg-emoji")) {
                        // A missing message can also produce HTTP 400. Never disable the set for other rooms.
                        post.plain = true;
                        post.retryAt = now + 1000;
                        return;
                    }
                    if (ex.status == 400 || ex.status == 403) { forget(entry.getKey(), post); return; }
                    post.retryAt = now + 10000;
                    return;
                }
            } catch (IOException ex) { post.retryAt = now + 5000; return; }
            post.rendered = current;
            post.sent = next;
            if (closed) forget(entry.getKey(), post);
            else posts.putLast(entry.getKey(), post);
            return;
        }
    }

    private void forget(Key key, Post post) {
        post.retiring = true;
        if (post.feed != null) post.feed.detach();
        store.forget(botId, post.address);
        posts.remove(key);
    }

    @Override public void close() {
        stopping = true;
        poller.interrupt();
        worker.interrupt();
        if (api instanceof BotApi.Http http) http.close();
    }
}
