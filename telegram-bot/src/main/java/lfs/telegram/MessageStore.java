package lfs.telegram;

import java.util.List;

/** Only the addresses needed to retire old posts after a process restart. Called on the bot worker. */
public interface MessageStore {
    record Address(long chat, long message, boolean english) {}
    List<Address> previous(long botId);
    void remember(long botId, Address address);
    void forget(long botId, Address address);
}
