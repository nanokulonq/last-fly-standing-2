package lfs.telegram;

import java.util.*;

import static lfs.telegram.RoomCard.*;

/** HTML is confined to this renderer. Usernames are always escaped, including in frozen results. */
final class Messages {
    record Message(String text, List<List<Map<String, String>>> buttons) {
        Map<String, Object> payload(long chat) {
            return Map.of("chat_id", chat, "text", text, "parse_mode", "HTML",
                    "link_preview_options", Map.of("is_disabled", true),
                    "reply_markup", Map.of("inline_keyboard", buttons));
        }
    }

    private final boolean english;
    private final String origin;
    private final Emoji emoji;

    Messages(boolean english, String origin, Emoji emoji) {
        this.english = english;
        this.origin = origin;
        this.emoji = emoji;
    }

    private String tr(String ru, String en) { return english ? en : ru; }
    private static String escape(String name) {
        return name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
    private String mode(boolean td) { return td ? "Tower Defense" : tr("Классика", "Classic"); }
    private Map<String, String> link(String text, String query) {
        return Map.of("text", text, "url", origin + "/?" + query);
    }
    Message menu() {
        return new Message("<b>Last Fly Standing</b>\n\n" + tr("Выберите следующее действие", "Choose your next action"), List.of(
                List.of(Map.of("text", tr("Создать Классику", "Create Classic"), "callback_data", "lfs:classic")),
                List.of(Map.of("text", tr("Создать Tower Defense", "Create Tower Defense"), "callback_data", "lfs:td"))));
    }
    Message expired(boolean menu) {
        return new Message("<b>Last Fly Standing</b>\n" + (menu
                ? tr("Меню устарело. Отправьте /lfs", "Menu expired. Send /lfs")
                : tr("Комната закрыта", "Room closed")), List.of());
    }

    Message room(RoomCard c, boolean closed) {
        StringBuilder text = new StringBuilder("<b>Last Fly Standing · ").append(mode(c.defense())).append("</b>");
        List<List<Map<String, String>>> buttons = new ArrayList<>();
        if (c.phase() == Phase.DEFEAT || c.phase() == Phase.VICTORY) {
            text.append("\n\n").append(c.phase() == Phase.VICTORY ? tr("🏆 Победа", "🏆 Victory") : tr("🏁 Поражение", "🏁 Defeat"));
            if (c.training()) text.append(tr(" · Тренировка", " · Training"));
            if (c.defense()) defenseResults(text, c);
            else {
                classicResults(text, c);
                buttons.add(List.of(link(tr("Моя статистика", "My statistics"), "view=statistics"),
                        link(tr("Таблица лидеров", "Leaderboard"), "view=leaderboard")));
            }
        } else if (!closed) {
            boolean playing = c.phase() == Phase.PLAYING;
            text.append("\n").append(playing ? tr("Идёт игра", "In progress") : tr("Сбор игроков", "Lobby"))
                    .append(" · ").append(c.players().size()).append('/').append(c.capacity());
            if (playing && c.defense()) {
                if (c.training()) text.append(tr(" · Тренировка", " · Training"));
                if (c.preparing()) text.append(tr("\nПодготовка к волне ", "\nPreparing for wave ")).append(c.wave() + 1);
                else text.append(tr("\n🌊 Волна ", "\n🌊 Wave ")).append(c.wave());
                text.append(c.wave() == 0 ? tr("\nСтартовый капитал", "\nStarting gold")
                        : tr("\nЗолото на старте волны ", "\nGold at start of wave ") + c.wave());
            } else if (playing) {
                classicStatus(text, c);
                long living = c.players().stream().filter(Player::alive).count();
                long fighters = c.players().stream().filter(p -> !p.waiting()).count();
                text.append(tr("\n❤️ В живых ", "\n❤️ Alive ")).append(living).append('/').append(fighters);
                if (c.choosing()) text.append(tr("\nВыбор улучшений", "\nChoosing upgrades"));
            }
            roster(text, c);
            if (c.players().size() < c.capacity()) {
                buttons.add(List.of(link(playing ? tr("Наблюдать", "Watch") : tr("Присоединиться", "Join"),
                        "room=" + c.code() + "&from=telegram")));
            }
        }
        if (closed) text.append(tr("\n\nКомната закрыта", "\n\nRoom closed"));
        return new Message(text.toString(), buttons);
    }

    private void roster(StringBuilder text, RoomCard c) {
        boolean playing = c.phase() == Phase.PLAYING;
        var sorted = c.players().stream().sorted(Comparator.comparing(Player::waiting).thenComparingInt(Player::team)).toList();
        int team = Integer.MIN_VALUE;
        for (Player p : sorted) {
            if (team != p.team()) {
                team = p.team();
                text.append('\n');
                if (p.waiting()) text.append(tr("\nЗрители", "\nSpectators"));
                else if (c.defense()) text.append(tr("\nКоманда ", "\nTeam ")).append(team + 1);
            }
            text.append('\n');
            if (p.host()) text.append("👑 ");
            text.append(emoji.icon("CLASS_" + p.kind())).append(' ').append(escape(p.name()));
            if (!p.online()) text.append(tr(" · вне сети", " · offline"));
            if (!playing || p.waiting()) continue;
            if (!p.alive()) text.append(c.defense() ? tr(" · выбыл", " · eliminated") : " 💀");
            if (c.defense()) {
                text.append(" · ").append(p.gold()).append(' ').append(emoji.icon("GOLD")).append("\n");
                for (String slot : p.slots()) text.append(emoji.icon(slot)).append(' ');
            }
        }
    }

    private void classicStatus(StringBuilder text, RoomCard c) {
        text.append(c.singleBoss() ? tr("\nБой с боссом", "\nBoss battle") : tr("\n🌊 Волна ", "\n🌊 Wave ") + c.wave());
        text.append(" · ").append(emoji.icon("BOSS_" + c.boss())).append(' ').append(switch (c.boss()) {
            case "TIMUR" -> tr("Тимур и Бруно", "Timur & Bruno");
            case "VLAD" -> tr("Влад Левчик", "Vlad Levchik");
            case "MENTOR" -> tr("IT-Ментор", "IT Mentor");
            case "KIRILL" -> tr("Кирилл Жуков", "Kirill Zhukov");
            default -> escape(c.boss());
        });
    }

    private String number(double value) {
        var fmt = java.text.NumberFormat.getNumberInstance(english ? Locale.US : Locale.forLanguageTag("ru"));
        fmt.setMaximumFractionDigits(2);
        return fmt.format(value);
    }

    private static String time(int secs) { return "%d:%02d".formatted(secs / 60, secs % 60); }

    private void classicResults(StringBuilder text, RoomCard c) {
        classicStatus(text, c);
        if (!c.singleBoss()) text.append(tr("\nПройдено волн — ", "\nWaves cleared — ")).append(c.clearedWaves());
        text.append("\n⏱ ").append(time(c.seconds()));
        c.results().stream().max(Comparator.comparingDouble(Result::damage)).ifPresent(best ->
                text.append(tr("\n\n⚔️ Больше всего урона — ", "\n\n⚔️ Most damage — "))
                        .append(escape(best.name())).append(" · ").append(number(best.damage())));
        c.results().stream().max(Comparator.comparingDouble(Result::survivalSeconds)).ifPresent(best ->
                text.append(tr("\n❤️ Дольше всех в живых — ", "\n❤️ Longest survival — "))
                        .append(escape(best.name())).append(" · ").append(time((int) best.survivalSeconds())));
    }

    private void defenseResults(StringBuilder text, RoomCard c) {
        if (c.wave() > 0) text.append(tr(" · Волна ", " · Wave ")).append(c.wave());
        else text.append(tr(" · До первой волны", " · Before wave one"));
        text.append(tr("\n⚔️ Урон · 🪙 Заработано · 🎣 Улов", "\n⚔️ Damage · 🪙 Earned · 🎣 Catches"));
        int team = -1;
        for (Result row : c.results().stream().sorted(Comparator.comparingInt(Result::team)
                .thenComparing(Comparator.comparingDouble(Result::damage).reversed())).toList()) {
            if (team != row.team()) {
                team = row.team();
                text.append(tr("\n\nКоманда ", "\n\nTeam ")).append(team + 1);
            }
            text.append('\n').append(escape(row.name())).append(" · ").append(number(row.damage()))
                    .append(" · ").append(number(row.earned())).append(" · ").append(row.catches()).append('/').append(row.chances());
        }
    }
}
