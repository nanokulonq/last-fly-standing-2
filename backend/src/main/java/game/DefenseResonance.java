package game;

import java.util.ArrayList;
import java.util.List;

import static game.DefenseContent.*;
import static game.DefenseMap.*;
import static game.TowerDefense.*;

/** Per-lane phase clock and strongest matching aura. Recompute only on layout or phase changes. */
final class DefenseResonance {
    private static final int PHASE_TICKS = 5 * 60;
    private static final Element[] CYCLE = {Element.FROST, Element.ELECTRIC, Element.WATER, Element.FIRE};

    static void refresh(Lane lane, DefenseBalance balance, int tick) {
        lane.nextPhase = Integer.MAX_VALUE;
        for (Turret t : lane.towers) if (t != null) t.resonance = t.fireResonance = 0;
        for (int i = 0; i < lane.towers.length; i++) {
            Turret source = lane.towers[i];
            if (source == null || !source.type.synthesizer()) continue;
            int age = tick - source.builtAt;
            source.phase = CYCLE[age / PHASE_TICKS % CYCLE.length];
            source.phaseUntil = tick + PHASE_TICKS - age % PHASE_TICKS;
            lane.nextPhase = Math.min(lane.nextPhase, source.phaseUntil);
            var tier = balance.synthesizer().get(source.level - 1);
            Cell center = CELLS.get(i);
            for (int j = 0; j < lane.towers.length; j++) {
                Turret t = lane.towers[j];
                if (t == null || t.type.synthesizer()) continue;
                Cell point = CELLS.get(j);
                int dx = point.x() - center.x(), dy = point.y() - center.y();
                if (dx * dx + dy * dy > tier.auraRadius() * tier.auraRadius()) continue;
                if (source.phase == t.type.element()) t.resonance = Math.max(t.resonance, tier.bonusPercent());
                if (t.type.dual() == Dual.THERMAL && source.phase == Element.FIRE)
                    t.fireResonance = Math.max(t.fireResonance, tier.bonusPercent());
            }
        }
    }

    static void attack(TowerDefense game, int team, Lane lane, int cell, int target,
                       Turret turret, DefenseBalance.SynthLevel tier) {
        Creep center = lane.enemies[target];
        double x = center.x, y = center.y, power = turret.damagePower();
        Element phase = turret.phase;
        int radius = tier.effectRadius();
        double damage = tier.damage() * power;
        List<Link> links = List.of();
        if (phase == Element.ELECTRIC) {
            links = chain(game, team, lane, center, radius, damage, turret);
        } else {
            for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                if (c == null || !c.targetable(game.tick)) continue;
                double dx = c.x - x, dy = c.y - y;
                if (dx * dx + dy * dy > radius * radius) continue;
                switch (phase) {
                    case FROST -> c.slow(game.tick, turret.talents.slow(180),
                            game.slowPercent(Slowing.SYNTHESIZER, turret.level));
                    case FIRE -> game.burn(c, tier.burnDamage() * power, turret.owner, phase);
                    case WATER -> {
                        if (c == center) damage += tier.skillDamage() * power;
                        else game.secondaryHit(team, lane, i, tier.skillDamage() * power, phase, turret.owner, x, y);
                    }
                }
            }
        }
        Cell origin = CELLS.get(cell);
        double paid = game.hit(team, lane, target, damage * turret.talents.affinity(phase, lane.multiplier(phase, center.type.element())), phase, turret.owner,
                origin.x(), origin.y());
        if (game.shots.size() < TEAMS * CELLS.size())
            game.shots.add(new Shot(team, cell, center.id, x, y, game.tick, paid, links,
                    null, null, false, radius, 0, null, phase, false));
    }

    // Only the first victim needs to be in tower range. Each jump starts at the last impact.
    static List<Link> chain(TowerDefense game, int team, Lane lane, Creep center,
                            int radius, double damage, Turret turret) {
        boolean extract = turret.type.dual() == Dual.ELECTROLYSIS;
        if (extract) DefenseAlchemy.extract(game, center, turret.owner, turret.level);
        else center.stun(game.tick);
        List<Link> links = new ArrayList<>(4);
        double x = center.x, y = center.y;
        for (int jump = 0; jump < 4; jump++) {
            int target = -1;
            double nearest = Double.POSITIVE_INFINITY;
            candidates: for (int i = 0; i < lane.size; i++) {
                Creep c = lane.enemies[i];
                if (c == null || c == center || !c.targetable(game.tick)) continue;
                for (int j = 0; j < links.size(); j++) if (links.get(j).target() == c.id) continue candidates;
                double dx = c.x - x, dy = c.y - y;
                double distance = dx * dx + dy * dy;
                if (distance <= radius * radius && distance < nearest) {
                    nearest = distance;
                    target = i;
                }
            }
            if (target < 0) break;
            Creep c = lane.enemies[target];
            double fromX = x, fromY = y;
            x = c.x;
            y = c.y;
            links.add(new Link(c.id, x, y));
            if (c.parry()) break;
            if (extract) DefenseAlchemy.extract(game, c, turret.owner, turret.level);
            else c.stun(game.tick);
            game.secondaryHit(team, lane, target, damage, Element.ELECTRIC, turret.owner, fromX, fromY);
        }
        return links;
    }
}
