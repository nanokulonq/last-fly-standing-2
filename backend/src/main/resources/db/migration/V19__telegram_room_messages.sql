CREATE TABLE telegram_room_messages (
    bot_id INTEGER NOT NULL,
    chat_id INTEGER NOT NULL,
    message_id INTEGER NOT NULL,
    english INTEGER NOT NULL,
    PRIMARY KEY (bot_id, chat_id, message_id)
);
