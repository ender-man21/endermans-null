package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.phys.Vec3;

/**
 * Взрывное зелье усиления (генералы, командиры, Jamato). Воин смотрит вниз и бросает себе под ноги настоящее ванильное
 * взрывное зелье: Сила II, Скорость I, Огнестойкость. Зелье бьётся как обычное, эффекты получают все живые существа в радиусе
 * (он сам и союзники рядом).
 */
public class BuffSplash implements Ability {
	private static final int WINDUP = 8;
	private static final int DURATION = 3600;

	private final NullWarrior warrior;
	private int windup;
	private boolean done;

	public BuffSplash(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "buff_splash";
	}

	@Override
	public boolean usable() {
		return warrior.getRank() != NullWarrior.Rank.SOLDIER && !warrior.isSurveying();
	}

	@Override
	public float utility() {
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive() || warrior.hasEffect(MobEffects.STRENGTH)) {
			return 0.0F;
		}
		double d = warrior.distanceTo(target);
		return d >= 6.0 && d <= 24.0 ? 0.5F : 0.0F;
	}

	@Override
	public int cooldownAfter() {
		return 1200;
	}

	@Override
	public boolean canContinue() {
		return !done;
	}

	/** Взрывное зелье с тремя эффектами (Сила II, Скорость I, Огнестойкость). */
	private static ItemStack potion() {
		ItemStack stack = new ItemStack(Items.SPLASH_POTION);
		PotionContents contents = PotionContents.EMPTY
				.withEffectAdded(new MobEffectInstance(MobEffects.STRENGTH, DURATION, 1))
				.withEffectAdded(new MobEffectInstance(MobEffects.SPEED, DURATION, 0))
				.withEffectAdded(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, DURATION, 0));
		stack.set(DataComponents.POTION_CONTENTS, contents);
		return stack;
	}

	@Override
	public void start() {
		done = false;
		windup = WINDUP;
		warrior.getNavigation().stop();
		warrior.setItemSlot(EquipmentSlot.MAINHAND, potion());
	}

	@Override
	public boolean tick() {
		if (!(warrior.level() instanceof ServerLevel level)) {
			return true;
		}
		warrior.getNavigation().stop();
		// Смотрит вниз, себе под ноги
		Vec3 eye = warrior.getEyePosition();
		warrior.getLookControl().setLookAt(eye.x, eye.y - 3.0, eye.z, 180.0F, 180.0F);
		if (--windup > 0) {
			return false;
		}
		ItemStack stack = potion();
		if (stack.getItem() instanceof ProjectileItem projectileItem) {
			Projectile projectile = projectileItem.asProjectile(level, warrior.position().add(0.0, 0.8, 0.0), stack, Direction.DOWN);
			projectile.setOwner(warrior);
			projectile.shoot(0.0, -1.0, 0.0, 0.3F, 0.0F);
			level.addFreshEntity(projectile);
			AbilityUtil.sound(warrior, SoundEvents.SPLASH_POTION_THROW, 0.8F, 1.0F);
		}
		done = true;
		return true;
	}

	@Override
	public void stop() {
		if (warrior.isBoss()) {
			NullGear.giveBossWeapon(warrior, 0);
		} else {
			NullGear.giveWeapon(warrior);
		}
	}
}
