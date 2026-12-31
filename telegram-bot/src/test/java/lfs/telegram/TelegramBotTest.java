package lfs.telegram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;

import static lfs.telegram.RoomCard.*;
import static org.junit.jupiter.api.Assertions.*;

class TelegramBotTest {
    private final ObjectMapper json = new ObjectMapper();
    private final List<JsonNode> sends = new ArrayList<>(), edits = new ArrayList<>(), answers = new ArrayList<>(), menus = new ArrayList<>();
    private final List<Feed> feeds = new ArrayList<>();
    private final List<MessageStore.Address> addresses = new ArrayList<>();
    private int error;
    private boolean menuRejected;
    private TelegramBot bot;

    @BeforeEach void setup() throws Exception {
        BotApi api = (method, params) -> {
            JsonNode body = json.valueToTree(params);
            return switch (method) {
                case "getMe" -> json.readTree("{\"id\":10,\"username\":\"GameBot\"}");
                case "getWebhookInfo" -> json.readTree("{\"url\":\"\"}");
                case "getStickerSet" -> json.readTree("{\"stickers\":[{\"custom_emoji_id\":\"100\"}]}");
                case "setMyCommands" -> {
                    if (menuRejected) throw new BotApi.Failure(429, 8, "error");
                    menus.add(body); yield json.valueToTree(true);
                }
                case "sendMessage" -> {
                    sends.add(body);
                    yield json.valueToTree(Map.of("message_id", sends.size()));
                }
                case "editMessageText" -> {
                    if (error > 0) throw new BotApi.Failure(error, 8, "error");
                    edits.add(body); yield body;
                }
                case "answerCallbackQuery" -> { answers.add(body); yield body; }
                default -> throw new AssertionError(method);
            };
        };
        bot = new TelegramBot(api, "https://game.example", "", defense -> {
            Feed feed = new Feed(RoomCard.empty(defense ? "ABCDEF" : "XYZABC", defense, defense ? 12 : 10));
            feeds.add(feed);
            return CompletableFuture.completedFuture(feed);
        }, new MessageStore() {
            public List<Address> previous(long id) { return List.copyOf(addresses); }
            public void remember(long id, Address a) { addresses.add(a); }
            public void forget(long id, Address a) { addresses.remove(a); }
        });
        bot.initialize();
    }

    private void command(String text) throws Exception {
        bot.accept(json.valueToTree(Map.of("message", Map.of("text", text, "from", Map.of("id", 7),
                "chat", Map.of("id", -5), "is_topic_message", true, "message_thread_id", 9))), 100);
    }
    private void click(int message, int user, String mode) throws Exception {
        bot.accept(json.valueToTree(Map.of("callback_query", Map.of("id", "query", "data", "lfs:" + mode,
                "from", Map.of("id", user), "message", Map.of("message_id", message, "chat", Map.of("id", -5))))), 200);
    }

    @Test void commandMenuIsLocalizedAndItsRejectionDoesNotStopTheBot() throws Exception {
        assertEquals(2, menus.size());
        assertFalse(menus.getFirst().has("language_code"));
        assertEquals("en", menus.getLast().path("language_code").asText());
        for (JsonNode menu : menus) {
            assertEquals(1, menu.path("commands").size());
            assertEquals("lfs", menu.at("/commands/0/command").asText());
        }
        menuRejected = true;
        bot.initialize();
        command("/lfs@GameBot");
        assertEquals(1, sends.size());
    }

    @Test void menuOwnershipAndDuplicateClicksAreLocalToEachPost() throws Exception {
        command("/start"); command("/lfs@OtherBot"); command("/lfs"); command("/lfs@GameBot");
        assertEquals(2, sends.size());
        assertEquals(9, sends.getFirst().path("message_thread_id").asInt());
        assertEquals(2, sends.getFirst().at("/reply_markup/inline_keyboard").size());
        click(1, 8, "classic");
        assertTrue(feeds.isEmpty());
        assertTrue(answers.getFirst().path("text").asText().contains("/lfs"));
        click(1, 7, "td"); click(1, 7, "classic"); click(2, 7, "classic");
        assertEquals(2, feeds.size());
        assertEquals(4, answers.size());
        bot.flush(300); bot.flush(4000);
        assertEquals(1, edits.getFirst().path("message_id").asInt());
        assertEquals(2, edits.getLast().path("message_id").asInt());
        assertTrue(edits.getFirst().at("/reply_markup/inline_keyboard/0/0/url").asText().contains("room=ABCDEF&from=telegram"));
        assertTrue(edits.getLast().path("text").asText().contains("0/10"));
        bot.flush(9000);
        assertEquals(2, edits.size());
        feeds.getFirst().close();
        bot.flush(9500);
        assertTrue(edits.getLast().path("text").asText().contains("закрыта"));
        assertTrue(edits.getLast().at("/reply_markup/inline_keyboard").isEmpty());
        assertEquals(1, addresses.size());
    }

    @Test void restartAndExpiryRetireOldButtonsWithoutCreatingRooms() throws Exception {
        command("/lfs");
        bot.initialize();
        click(1, 7, "td");
        bot.flush(250);
        assertTrue(addresses.isEmpty());
        command("/lfs");
        bot.flush(700000);
        assertTrue(edits.getLast().path("text").asText().contains("устарело"));
        assertTrue(feeds.isEmpty());
    }

    @Test void delayedEditUsesLatestRosterAndLosingAccessDetachesFeed() throws Exception {
        command("/lfs"); click(1, 7, "td");
        error = 429;
        bot.flush(300);
        Feed feed = feeds.getFirst();
        feed.publish(fullRoom());
        error = 0; bot.flush(5000);
        assertTrue(edits.isEmpty());
        bot.flush(8400);
        String text = edits.getFirst().path("text").asText();
        assertTrue(text.contains("12/12"));
        assertTrue(text.contains("emoji-id=\"100\""));
        assertFalse(text.contains("<Fly"));
        assertTrue(text.contains("&lt;Fly &amp;"));
        assertTrue(text.replaceAll("<[^>]+>", "").length() < 4096);
        assertTrue(edits.getFirst().at("/reply_markup/inline_keyboard").isEmpty());
        error = 403; feed.close(); bot.flush(12000);
        assertTrue(feed.detached());
        assertTrue(addresses.isEmpty());
    }

    private static RoomCard fullRoom() {
        var players = new ArrayList<Player>();
        for (int i = 0; i < 12; i++)
            players.add(new Player("<Fly & " + i + "🚀".repeat(12), "VOLT", i == 0, i / 2, false, true, true,
                    315, List.of("HONEY", "FIRE", "WRENCH", "COIN", "BUS", "QUEEN")));
        return new RoomCard("ABCDEF", true, 12, Phase.PLAYING, 5, "", false, false, false, false, 0, 0, players, List.of());
    }

    @Test void classicResultsAndReplaysEditTheSamePost() throws Exception {
        command("/lfs"); click(1, 7, "classic");
        Feed feed = feeds.getFirst();
        feed.publish(new RoomCard("XYZABC", false, 10, Phase.DEFEAT, 8, "MENTOR", false, false, false, false,
                721, 7, List.of(), List.of(new Result("A", 0, 50, 710, 0, 0, 0), new Result("B", 0, 75, 700, 0, 0, 0))));
        bot.flush(300);
        String text = edits.getFirst().path("text").asText();
        assertTrue(text.contains("12:01") && text.contains("B · 75") && text.contains("A · 11:50"));
        assertEquals("https://game.example/?view=statistics", edits.getFirst().at("/reply_markup/inline_keyboard/0/0/url").asText());
        feed.publish(RoomCard.empty("XYZABC", false, 10));
        bot.flush(4000);
        assertEquals(1, sends.size());
        assertEquals(2, edits.size());
        assertEquals(edits.getFirst().path("message_id"), edits.getLast().path("message_id"));
    }

    @Test void overridesSeparateQueenClassFromRitaContract() throws Exception {
        Emoji icons = Emoji.fromSet(json.readTree("[]"), "QUEEN=111,CLASS_QUEEN=222,GOLD=<unsafe>");
        assertTrue(icons.icon("QUEEN").contains("111"));
        assertTrue(icons.icon("CLASS_QUEEN").contains("222"));
        assertEquals("🪙", icons.icon("GOLD"));
    }

    @Test void customEmojiRejectionDoesNotDisableOtherRooms() throws Exception {
        command("/lfs"); command("/lfs");
        click(1, 7, "td"); click(2, 7, "td");
        feeds.forEach(feed -> feed.publish(fullRoom()));
        error = 400; bot.flush(300);
        error = 0; bot.flush(3500); bot.flush(6700);
        assertFalse(edits.getFirst().path("text").asText().contains("<tg-emoji"));
        assertTrue(edits.getLast().path("text").asText().contains("<tg-emoji"));
    }

    @Test void englishDefenseScoreboardSortsWithinTeamsAndKeepsResultsAfterClosure() {
        var renderer = new Messages(true, "https://game.example", new Emoji(Map.of()));
        var board = new RoomCard("ABCDEF", true, 12, Phase.DEFEAT, 12, "", false, false,
                true, false, 0, 0, List.of(), List.of(
                    new Result("High", 1, 5000, 0, 250, 1, 3),
                    new Result("Low", 0, 200, 0, 0, 0, 3),
                    new Result("Middle", 0, 400, 0, 100, 2, 3)));
        var message = renderer.room(board, true);
        assertTrue(message.text().contains("Training · Wave 12"));
        assertTrue(message.text().contains("Middle · 400 · 100 · 2/3"));
        assertTrue(message.text().indexOf("Middle") < message.text().indexOf("Low"));
        assertTrue(message.text().indexOf("Low") < message.text().indexOf("High"));
        assertTrue(message.text().endsWith("Room closed"));
        assertTrue(message.buttons().isEmpty());
    }
}
