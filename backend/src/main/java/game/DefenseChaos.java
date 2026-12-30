package game;

import java.util.ArrayList;
import java.util.List;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;

/** Branch exclusivity gives each victim at most one Chaos caster in its lane. */
final class DefenseChaos {
    static final class Combo {
        final int[] until = new int[Element.NONE.ordinal()];
        int next;
    }

    record Event(Creep source, double x, double y, Element element, int owner, double damage) {}

    static void register(TowerDefense game, Lane lane, Creep c, Member owner, Element element, double damage) {
        if (element == null || element == Element.NONE || damage <= 0) return;
        var s = owner.talents.s;
        if (c.combo == null) c.combo = new Combo();
        Combo combo = c.combo;
        combo.until[element.ordinal()] = game.tick + s.chaosWindow() * 60;
        if (game.tick < combo.next) return;
        int count = 0;
        for (int end : combo.until) if (end > game.tick) count++;
        if (count < s.chaosTypes()) return;
        combo.next = game.tick + s.chaosCooldown() * 60;
        if (element == Element.PHYSICAL) {
            c.vulnerableUntil = game.tick + s.chaosDuration() * 60;
            c.vulnerablePercent = s.chaosDamage();
        } else if (element == Element.NEUTRAL) {
            owner.earn(c.bounty * s.chaosGold() / 100);
            game.dirty = true;
        } else lane.reactions.addLast(new Event(c, c.x, c.y, element, owner.id, damage));
    }

    // Reactions never build up another reaction. Cosmetic lightning links remain bounded.
    static void resolve(TowerDefense game, Lane lane, int team, Event event) {
        var s = game.members.get(event.owner).talents.s;
        int tick = game.tick;
        boolean chain = event.element == Element.ELECTRIC;
        int radius = switch (event.element) {
            case FIRE -> s.chaosFireRadius();
            case ELECTRIC -> 0;
            default -> s.chaosRadius();
        };
        List<Link> links = chain ? new ArrayList<>() : List.of();
        double x = event.x, y = event.y;
        for (int i = 0; i < lane.size; i++) {
            Creep c = lane.enemies[i];
            if (c == null || !c.targetable(tick) || c.ghostUntil != 0) continue;
            if (!chain && Math.hypot(c.x - x, c.y - y) > radius) continue;
            switch (event.element) {
                case FIRE -> {
                    game.burn(c, game.chaosBurn(), event.owner, Element.FIRE);
                    game.effectHit(team, lane, i, c.maxHp() * s.chaosFire() / 100, Element.FIRE, event.owner, x, y);
                }
                case FROST -> {
                    if (!c.controlImmune(tick)) c.frozenUntil = Math.max(c.frozenUntil, tick + s.chaosFreeze() * 60);
                }
                case WATER -> c.pushBack(tick, s.chaosPush());
                case ELECTRIC -> {
                    if (links.size() < 64) links.add(new Link(c.id, c.x, c.y));
                    if (!c.parry()) game.effectHit(team, lane, i, event.damage * s.chaosLightning(),
                            Element.ELECTRIC, event.owner, x, y);
                    x = c.x;
                    y = c.y;
                }
            }
        }
        if (game.shots.size() < TEAMS * CELLS.size())
            game.shots.add(new Shot(team, -1, -1, event.x, event.y, tick, 0, links, null, null,
                    false, radius, 0, null, event.element, false));
    }
}
