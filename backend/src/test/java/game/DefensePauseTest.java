package game;

import org.junit.jupiter.api.Test;

import static game.DefenseContent.*;
import static org.junit.jupiter.api.Assertions.*;

class DefensePauseTest {
    final TowerDefense game = new TowerDefense(new DefenseContent(TOWERS, n ->
            new Wave(EnemyType.ANDREY.enemy(Element.FIRE, 1, 70), 30, 120)));

    void start(int players) {
        for (int i = 1; i <= players; i++) game.join(i, "Player " + i);
        game.reset(1, true);
    }

    void pause(int id, boolean paused) { game.pause(id, game.epoch, paused); }

    @Test void stopsTheMatchAndRejectsCommandsUntilResumed() {
        start(1);
        var m = game.members.get(1);
        game.move(1, game.epoch, 1, 900, 600);
        for (int i = 0; i <= OPENING_TICKS; i++) game.step();
        game.cast(1, game.epoch, 0);
        double x = m.x;
        int tick = game.tick, gold = m.gold;
        pause(1, true);
        assertTrue(game.snapshot("ABCDEF").paused());
        assertNull(m.fishing);
        for (int i = 0; i < 1000; i++) game.step();
        game.move(1, game.epoch, 2, 300, 300);
        assertEquals(1, m.sequence);
        assertThrows(IllegalArgumentException.class, () -> game.build(1, game.epoch, 0, 0, "ELECTRIC_BASIC"));
        assertThrows(IllegalArgumentException.class, () -> game.buyOrb(1, game.epoch, "FIRE"));
        assertThrows(IllegalArgumentException.class, () -> game.cast(1, game.epoch, 0));
        assertEquals(tick, game.tick);
        assertEquals(x, m.x);
        assertEquals(gold, m.gold);
        pause(1, false);
        game.step();
        assertEquals(tick + 1, game.tick);
        game.build(1, game.epoch, 0, 0, "ELECTRIC_BASIC");
    }

    @Test void onlyTheSingleConnectedDefenderCanPause() {
        assertThrows(IllegalArgumentException.class, () -> pause(1, true));
        start(2);
        assertThrows(IllegalArgumentException.class, () -> pause(1, true));
        game.join(3, "Spectator");
        game.leave(1);
        assertThrows(IllegalArgumentException.class, () -> pause(3, true));
        assertThrows(IllegalArgumentException.class, () -> game.pause(2, game.epoch - 1, true));
        pause(2, true);
        game.join(4, "Another spectator");
        assertTrue(game.paused);
        game.join(5, "Player 1", 1);
        assertFalse(game.paused, "A returning teammate resumes the match");
    }

    @Test void eliminatedPlayersDoNotPreventAPause() {
        start(3);
        game.lanes[0].hp = 0;
        assertThrows(IllegalArgumentException.class, () -> pause(1, true));
        pause(3, true);
        assertTrue(game.paused);
    }

    @Test void departureAndDefeatClearThePause() {
        start(1);
        game.join(2, "Spectator");
        pause(1, true);
        game.leave(1);
        assertFalse(game.paused, "Spectators cannot be left in a paused match");
        game.join(3, "Player 1", 1);
        pause(1, true);
        game.surrender(game.host);
        assertFalse(game.paused);
        assertThrows(IllegalArgumentException.class, () -> pause(1, true));
        game.reset(game.host, true);
        assertFalse(game.paused);
    }
}
