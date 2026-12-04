package game;

import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

/** Immutable registration metadata. A factory creates state for one player, never a shared kit. */
record ClassDefinition(String name, int wireId, int maxPlayers, Projectiles.Definition projectile,
                       Supplier<FlyClass> factory, ToDoubleFunction<ClassSettings> damage,
                       ToDoubleFunction<ClassSettings> qCooldown, ToDoubleFunction<ClassSettings> eCooldown) {
    ClassDefinition {
        Objects.requireNonNull(name); Objects.requireNonNull(projectile); Objects.requireNonNull(factory);
        Objects.requireNonNull(damage); Objects.requireNonNull(qCooldown); Objects.requireNonNull(eCooldown);
        if (name.isBlank() || wireId < 0 || maxPlayers < 1 || maxPlayers > Engine.MAX_PLAYERS)
            throw new IllegalArgumentException("Invalid class definition.");
    }
    FlyClass create(ClassSettings settings, int now) {
        FlyClass kit = factory.get();
        if (kit.kind != this) throw new IllegalArgumentException("Class factory returned a different definition.");
        kit.reset(settings, now);
        return kit;
    }
}
