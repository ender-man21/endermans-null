package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.CommanderStore;
import enderman21.nullarmy.EndermanSNull;
import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.lang.reflect.Constructor;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Генералы (по лору охотники Нулла) стреляют из арбалета чёрными фейерверками. Включается в меню (Misc) для всей армии.
 * Воин достаёт арбалет, натягивает его и выпускает залп из двух ракет по цели.
 */
public class FireworkCrossbow implements Ability {
	private static final int DRAW_TICKS = 25;
	private static final int SECOND_SHOT = 12;
	private static final int BLACK = 1908001;

	private final NullWarrior warrior;
	private int ticks;
	private int shots;
	private boolean done;

	public FireworkCrossbow(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "firework_crossbow";
	}

	@Override
	public boolean usable() {
		return warrior.getRank() == NullWarrior.Rank.GENERAL && !warrior.isBoss() && !warrior.isWraith()
				&& !warrior.getArmyId().isEmpty() && CommanderStore.generalCrossbow(warrior.getArmyId())
				&& !warrior.isSurveying();
	}

	@Override
	public float utility() {
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive() || !warrior.onGround() || warrior.isFallFlying()) {
			return 0.0F;
		}
		double d = warrior.distanceTo(target);
		return d >= 8.0 && d <= 28.0 && warrior.hasLineOfSight(target) ? 0.65F : 0.0F;
	}

	@Override
	public int initialDelay() {
		return 40;
	}

	@Override
	public int cooldownAfter() {
		return 100 + warrior.getRandom().nextInt(60);
	}

	@Override
	public boolean canContinue() {
		LivingEntity target = warrior.getTarget();
		return !done && target != null && target.isAlive();
	}

	@Override
	public void start() {
		done = false;
		ticks = 0;
		shots = 0;
		warrior.getNavigation().stop();
		warrior.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
		warrior.startUsingItem(InteractionHand.MAIN_HAND);
	}

	@Override
	public boolean tick() {
		LivingEntity target = warrior.getTarget();
		if (target == null || !(warrior.level() instanceof ServerLevel level)) {
			return true;
		}
		warrior.getNavigation().stop();
		// Жёстко смотрим на цель всё время натяжения: выстрел всегда в ту сторону, куда повёрнуто тело
		AbilityUtil.faceNow(warrior, target.position().add(0.0, target.getBbHeight() * 0.6, 0.0));
		ticks++;
		if (shots == 0 && ticks >= DRAW_TICKS) {
			fire(level, target);
			shots = 1;
			ticks = 0;
		} else if (shots == 1 && ticks >= SECOND_SHOT) {
			fire(level, target);
			shots = 2;
			done = true;
		}
		return done;
	}

	private void fire(ServerLevel level, LivingEntity target) {
		ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
		FireworkExplosion star = new FireworkExplosion(FireworkExplosion.Shape.SMALL_BALL,
				new IntArrayList(new int[] {BLACK}), new IntArrayList(), false, false);
		// Рецепт максимального урона: ракета с 7 звёздами (по звезде = порох + краситель), порох в ракете один (полёт 1)
		rocket.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(star, star, star, star, star, star, star)));
		Vec3 from = warrior.getEyePosition();
		Projectile projectile = createRocket(level, rocket, from);
		if (projectile == null) {
			done = true;
			return;
		}
		Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.6, 0.0);
		Vec3 d = to.subtract(from);
		projectile.shoot(d.x, d.y, d.z, 1.6F, 2.0F);
		level.addFreshEntity(projectile);
		AbilityUtil.sound(warrior, SoundEvents.CROSSBOW_SHOOT, 1.0F, 1.0F);
	}

	/** Конструктор ракеты менялся между версиями: ищем подходящий по типам аргументов. */
	private Projectile createRocket(Level level, ItemStack rocket, Vec3 pos) {
		try {
			for (Constructor<?> c : net.minecraft.world.entity.projectile.FireworkRocketEntity.class.getConstructors()) {
				Class<?>[] types = c.getParameterTypes();
				int doubles = 0;
				boolean hasLevel = false;
				boolean hasStack = false;
				for (Class<?> t : types) {
					if (t == double.class) {
						doubles++;
					} else if (t == Level.class) {
						hasLevel = true;
					} else if (t == ItemStack.class) {
						hasStack = true;
					}
				}
				if (doubles != 3 || !hasLevel || !hasStack) {
					continue;
				}
				Object[] args = new Object[types.length];
				double[] xyz = {pos.x, pos.y, pos.z};
				int di = 0;
				for (int i = 0; i < types.length; i++) {
					Class<?> t = types[i];
					if (t == double.class) {
						args[i] = xyz[di++];
					} else if (t == Level.class) {
						args[i] = level;
					} else if (t == ItemStack.class) {
						args[i] = rocket;
					} else if (t == boolean.class) {
						args[i] = true;
					} else if (t.isAssignableFrom(NullWarrior.class)) {
						args[i] = warrior;
					} else {
						args[i] = null;
					}
				}
				return (Projectile) c.newInstance(args);
			}
			EndermanSNull.LOGGER.warn("[fireworks] подходящий конструктор ракеты не найден");
		} catch (Throwable t) {
			EndermanSNull.LOGGER.warn("[fireworks] ракета не создана: {}", t.toString());
		}
		return null;
	}

	@Override
	public void stop() {
		warrior.stopUsingItem();
		NullGear.giveWeapon(warrior);
	}
}
