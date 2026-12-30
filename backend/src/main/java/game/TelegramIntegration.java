package game;

import jakarta.annotation.PreDestroy;
import lfs.telegram.MessageStore;
import lfs.telegram.TelegramBot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Spring lifecycle and restart cleanup. Only the bot worker waits for the bounded database executor. */
@Component
final class TelegramIntegration implements MessageStore {
    private final GameServer server;
    private final AuthSettings settings;
    private final String token, emojiIds;
    private TelegramBot bot;

    TelegramIntegration(GameServer server, AuthSettings settings, @Value("${game.telegram.bot-token:}") String token,
                        @Value("${game.telegram.emoji-ids:}") String emojiIds) {
        this.server = server;
        this.settings = settings;
        this.token = token.strip();
        this.emojiIds = emojiIds;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        bot = TelegramBot.start(token, settings.publicOrigin, emojiIds, server.telegram, this);
    }

    @PreDestroy void stop() { if (bot != null) bot.close(); }

    @Override public List<Address> previous(long botId) {
        return server.authDatabase.execute(() -> {
            var addresses = new ArrayList<Address>();
            try (var db = server.authDatabase.connection(); var query = db.prepareStatement(
                    "SELECT chat_id,message_id,english FROM telegram_room_messages WHERE bot_id=?")) {
                query.setLong(1, botId);
                try (var rows = query.executeQuery()) {
                    while (rows.next()) addresses.add(new Address(rows.getLong(1), rows.getLong(2), rows.getBoolean(3)));
                }
            }
            return addresses;
        }).block();
    }

    @Override public void remember(long botId, Address address) {
        update(botId, address, "INSERT OR IGNORE INTO telegram_room_messages(bot_id,chat_id,message_id,english) VALUES (?,?,?,?)");
    }

    @Override public void forget(long botId, Address address) {
        update(botId, address, "DELETE FROM telegram_room_messages WHERE bot_id=? AND chat_id=? AND message_id=? AND english=?");
    }

    private void update(long botId, Address address, String sql) {
        server.authDatabase.execute(() -> {
            try (var db = server.authDatabase.connection(); var query = db.prepareStatement(sql)) {
                query.setLong(1, botId);
                query.setLong(2, address.chat());
                query.setLong(3, address.message());
                query.setBoolean(4, address.english());
                return query.executeUpdate();
            }
        }).block();
    }
}
