package enderman21.nullarmy.api;

import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/**
 * Снимок состояния воина на момент запроса (только чтение; приказы отдаются через {@link NullApi}).
 * EXPERIMENTAL: поля могут добавляться между версиями.
 *
 * @param id        UUID воина
 * @param armyId    id армии (по Тотему Нулла)
 * @param rank      SOLDIER, GENERAL или COMMANDER
 * @param wraith    это Wraith
 * @param rebel     армия сейчас восставшая
 * @param group     подгруппа игрока: 0 нет, 1..8
 * @param mode      FOLLOW, HOLD, GUARD, CURSOR, REST, CHASE, SCATTER (ATTACK не используется)
 * @param behavior  PASSIVE, NEUTRAL, AGGRESSIVE, RAID, PACIFIST
 * @param dimension ключ измерения, например "minecraft:overworld"
 * @param target    UUID текущей цели или null
 */
public record WarriorInfo(UUID id, String armyId, String rank, boolean wraith, boolean rebel, int group, String mode, String behavior,
		String dimension, double x, double y, double z, float health, float maxHealth, @Nullable UUID target) {
}
