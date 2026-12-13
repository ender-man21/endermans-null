package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Общие мелочи способностей. */
public final class AbilityUtil {
	private AbilityUtil() {
	}

	/** Враг ли это для воина (чужие воины, монстры, игроки кроме владельца). */
	static boolean isFoe(NullWarrior w, LivingEntity e) {
		if (e == w || !e.isAlive()) {
			return false;
		}
		if (e instanceof NullWarrior other && w.hostileToPlayers() && other.hostileToPlayers()) {
			return false;
		}
		if (e instanceof NullWarrior mate && !w.getArmyId().isEmpty() && w.getArmyId().equals(mate.getArmyId())) {
			return false;
		}
		return (e instanceof Enemy || (e instanceof Player && !e.getUUID().equals(w.getOwnerUuid()))) && w.canAttack(e);
	}

	private static java.lang.reflect.Method spinMethod;
	private static boolean spinSearched;

	/**
	 * Ванильное вращение Riptide (анимация и урон по пути). Сигнатура startAutoSpinAttack менялась между версиями,
	 * поэтому метод ищется по имени и вызывается с подходящими аргументами; найденная сигнатура пишется в лог.
	 */
	public static boolean startSpin(NullWarrior w, int ticks, float damage, net.minecraft.world.item.ItemStack stack) {
		try {
			if (!spinSearched) {
				spinSearched = true;
				for (Class<?> c = w.getClass(); c != null && spinMethod == null; c = c.getSuperclass()) {
					for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
						if (m.getName().equals("startAutoSpinAttack")) {
							m.setAccessible(true);
							spinMethod = m;
							enderman21.nullarmy.EndermanSNull.LOGGER.info("[riptide] найден {}", m);
							break;
						}
					}
				}
				if (spinMethod == null) {
					StringBuilder names = new StringBuilder();
					for (java.lang.reflect.Method m : net.minecraft.world.entity.LivingEntity.class.getDeclaredMethods()) {
						String n = m.getName().toLowerCase();
						if (n.contains("spin") || n.contains("riptide")) {
							names.append(m).append("; ");
						}
					}
					enderman21.nullarmy.EndermanSNull.LOGGER.warn("[riptide] startAutoSpinAttack не найден, похожие: {}", names);
				}
			}
			if (spinMethod == null) {
				return setSpinFlag(w, true);
			}
			Class<?>[] types = spinMethod.getParameterTypes();
			Object[] args = new Object[types.length];
			boolean intDone = false;
			for (int i = 0; i < types.length; i++) {
				Class<?> t = types[i];
				if (t == int.class) {
					args[i] = ticks;
				} else if (t == float.class) {
					args[i] = damage;
				} else if (t == double.class) {
					args[i] = (double) damage;
				} else if (t == boolean.class) {
					args[i] = false;
				} else if (t.isAssignableFrom(net.minecraft.world.item.ItemStack.class)) {
					args[i] = stack;
				} else {
					args[i] = null;
				}
			}
			spinMethod.invoke(w, args);
			return true;
		} catch (Throwable t) {
			enderman21.nullarmy.EndermanSNull.LOGGER.warn("[riptide] вращение не запущено: {}", t.toString());
			return false;
		}
	}

	private static java.lang.reflect.Method flagMethod;

	/** Запасной вариант: включает/выключает флаг «крутится» (бит 4 флагов LivingEntity), по нему клиент рисует вращение. */
	public static boolean setSpinFlag(NullWarrior w, boolean on) {
		try {
			if (flagMethod == null) {
				for (Class<?> c = w.getClass(); c != null && flagMethod == null; c = c.getSuperclass()) {
					for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
						Class<?>[] t = m.getParameterTypes();
						if (m.getName().equals("setLivingEntityFlag") && t.length == 2 && t[0] == int.class && t[1] == boolean.class) {
							m.setAccessible(true);
							flagMethod = m;
							break;
						}
					}
				}
				if (flagMethod == null) {
					enderman21.nullarmy.EndermanSNull.LOGGER.warn("[riptide] setLivingEntityFlag не найден");
				}
			}
			if (flagMethod == null) {
				return false;
			}
			flagMethod.invoke(w, 4, on);
			return true;
		} catch (Throwable t) {
			enderman21.nullarmy.EndermanSNull.LOGGER.warn("[riptide] флаг вращения: {}", t.toString());
			return false;
		}
	}

	/** Мгновенно разворачивает воина (тело, голову, наклон) к точке: нужно перед выстрелом и броском, чтобы поза совпадала с направлением. */
	public static void faceNow(NullWarrior w, Vec3 point) {
		double dx = point.x - w.getX();
		double dz = point.z - w.getZ();
		double dy = point.y - w.getEyeY();
		float yaw = (float) (Mth.atan2(dz, dx) * (180.0F / (float) Math.PI)) - 90.0F;
		float pitch = (float) (-(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * (180.0F / (float) Math.PI)));
		w.setYRot(yaw);
		w.setXRot(pitch);
		w.setYHeadRot(yaw);
		w.setYBodyRot(yaw);
	}

	public static void sound(NullWarrior w, SoundEvent sound, float volume, float pitch) {
		if (w.level() instanceof ServerLevel level) {
			level.playSound(null, w.getX(), w.getY(), w.getZ(), sound, SoundSource.HOSTILE, volume, pitch);
		}
	}
}
