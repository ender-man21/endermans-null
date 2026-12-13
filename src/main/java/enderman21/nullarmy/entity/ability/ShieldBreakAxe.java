package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Против щита (пассивно, у всех кроме Jamato: у него свой выбор оружия): пока цель блокирует щитом, воин берёт топор
 * (ванильный топор отключает щит на 5 секунд), затем возвращает обычное оружие. Булаву командира не трогает.
 */
public class ShieldBreakAxe extends PassiveAbility {
	private static final int HOLD_TICKS = 40;

	private final NullWarrior warrior;
	private long axeUntil;

	public ShieldBreakAxe(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "shield_break_axe";
	}

	@Override
	public boolean usable() {
		return !warrior.isBoss() && !warrior.isSurveying();
	}

	@Override
	public void passiveTick() {
		long now = warrior.level().getGameTime();
		LivingEntity target = warrior.getTarget();
		if (target != null && target.isAlive() && target.isBlocking() && warrior.distanceToSqr(target) < 36.0) {
			axeUntil = now + HOLD_TICKS;
		}
		ItemStack main = warrior.getMainHandItem();
		if (now < axeUntil) {
			if (main.is(Items.NETHERITE_SWORD)) {
				NullGear.giveBossWeapon(warrior, 1);
			}
		} else if (main.is(Items.NETHERITE_AXE)) {
			NullGear.giveWeapon(warrior);
		}
	}
}
