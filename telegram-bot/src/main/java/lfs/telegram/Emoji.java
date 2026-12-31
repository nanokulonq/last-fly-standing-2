package lfs.telegram;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Numbers refer to the owner's numbered upload sheet, not to Telegram document IDs. */
final class Emoji {
    private record Icon(int index, String fallback) {}
    private static final Map<String, Icon> ICONS = load();
    private final Map<String, String> ids;

    private static Map<String, Icon> load() {
        var result = new HashMap<String, Icon>();
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(Emoji.class.getResourceAsStream("/lfs-emoji.tsv")), StandardCharsets.UTF_8))) {
            for (String line : in.lines().toList()) {
                String[] parts = line.split("\t");
                Icon icon = new Icon(Integer.parseInt(parts[0].substring(0, 2)) - 1, parts[2]);
                for (String key : parts[1].split(",")) result.put(key, icon);
            }
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
        return Map.copyOf(result);
    }

    Emoji(Map<String, String> ids) { this.ids = Map.copyOf(ids); }

    static Emoji fromSet(JsonNode stickers, String overrides) {
        Map<String, String> ids = new HashMap<>();
        if (stickers != null) ICONS.forEach((key, icon) -> {
            String id = stickers.path(icon.index).path("custom_emoji_id").asText("");
            if (id.matches("[0-9]{1,24}")) ids.put(key, id);
        });
        for (String pair : overrides.split(",")) {
            String[] parts = pair.strip().split("=", 2);
            if (parts.length == 2 && ICONS.containsKey(parts[0]) && parts[1].matches("[0-9]{1,24}"))
                ids.put(parts[0], parts[1]);
        }
        return new Emoji(ids);
    }

    String icon(String key) {
        if (key.isEmpty()) return "·";
        if (key.equals("?")) return "❔";
        Icon icon = ICONS.get(key);
        if (icon == null) return "◻️";
        String id = ids.get(key);
        return id == null ? icon.fallback : "<tg-emoji emoji-id=\"" + id + "\">" + icon.fallback + "</tg-emoji>";
    }
}
