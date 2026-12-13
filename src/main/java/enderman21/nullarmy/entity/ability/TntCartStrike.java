package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Wraith с луком: останавливается, в 4 блоках перед собой (в сторону цели) ставит рельс и вагонетку с TNT, достаёт лук,
 * по-настоящему натягивает и стреляет горящей стрелой в вагонетку. Взрыв срабатывает при попадании стрелы.
 * Разрушение блоков по конфигу (wraithTntBlockDamage, по умолчанию выключено): без него взрыв только бьёт по существам.
 */
public class TntCartStrike implements Ability {
	private enum Phase {
		PLACE, DRAW, FLIGHT
	}

	private static final int PLACE_TICKS = 12;
	private static final int DRAW_TICKS = 22;
	private static final float POWER = 3.5F;

	private final NullWarrior warrior;
	private Phase phase = Phase.PLACE;
	private int ticks;
	private boolean done;
	private BlockPos railPos;
	private Entity cart;
	private AbstractArrow arrow;
	private boolean placedRail;

	public TntCartStrike(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "tnt_cart_strike";
	}

	@Override
	public boolean usable() {
		return NullConfig.wraithTntCarts && warrior.isWraith() && warrior.getWraithLoadout() == NullWarrior.WRAITH_TNT_BOW
				&& !warrior.isSurveying();
	}

	@Override
	public float utility() {
		LivingEntity target = warrior.getTarget();
		if (target == null || !target.isAlive() || !warrior.onGround() || warrior.isInWater()) {
			return 0.0F;
		}
		double d = warrior.distanceTo(target);
		if (d < 6.0 || d > 12.0 || !warrior.hasLineOfSight(target)) {
			return 0.0F;
		}
		return spot(target) != null ? 1.0F : 0.0F;
	}

	@Override
	public int initialDelay() {
		return 40;
	}

	@Override
	public int cooldownAfter() {
		return 300 + warrior.getRandom().nextInt(100);
	}

	@Override
	public boolean canContinue() {
		return !done && ticks < 200;
	}

	/** Клетка в 4 блоках от воина в сторону цели: воздух, под ней твёрдый блок. */
	private BlockPos spot(LivingEntity target) {
		Vec3 h = new Vec3(target.getX() - warrior.getX(), 0.0, target.getZ() - warrior.getZ());
		if (h.lengthSqr() < 1.0e-4) {
			return null;
		}
		h = h.normalize();
		BlockPos base = BlockPos.containing(warrior.getX() + h.x * 4.0, warrior.getY(), warrior.getZ() + h.z * 4.0);
		Level level = warrior.level();
		for (int dy = 1; dy >= -2; dy--) {
			BlockPos p = base.above(dy);
			if (level.getBlockState(p).isAir() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
				return p;
			}
		}
		return null;
	}

	@Override
	public void start() {
		done = false;
		phase = Phase.PLACE;
		ticks = 0;
		railPos = null;
		cart = null;
		arrow = null;
		placedRail = false;
		warrior.setMaceDrawn(false);
		warrior.getNavigation().stop();
	}

	@Override
	public boolean tick() {
		if (!(warrior.level() instanceof ServerLevel level)) {
			return true;
		}
		ticks++;
		LivingEntity target = warrior.getTarget();
		warrior.getNavigation().stop();
		switch (phase) {
			case PLACE -> {
				if (target == null || !target.isAlive()) {
					done = true;
					return true;
				}
				warrior.getLookControl().setLookAt(target, 60.0F, 60.0F);
				if (ticks == 4) {
					railPos = spot(target);
					if (railPos == null) {
						done = true;
						return true;
					}
					level.setBlock(railPos, Blocks.RAIL.defaultBlockState(), 3);
					placedRail = true;
					cart = createCart(level);
					if (cart != null) {
						cart.setPos(railPos.getX() + 0.5, railPos.getY() + 0.0625, railPos.getZ() + 0.5);
						level.addFreshEntity(cart);
					}
					AbilityUtil.sound(warrior, SoundEvents.STONE_PLACE, 1.0F, 1.0F);
				}
				if (ticks >= PLACE_TICKS) {
					if (cart == null || !cart.isAlive()) {
						done = true;
						return true;
					}
					warrior.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, NullGear.wraithBow(warrior));
					warrior.startUsingItem(InteractionHand.MAIN_HAND);
					phase = Phase.DRAW;
					ticks = 0;
				}
			}
			case DRAW -> {
				if (cart == null || !cart.isAlive()) {
					done = true;
					return true;
				}
				Vec3 c = cart.position().add(0.0, 0.4, 0.0);
				AbilityUtil.faceNow(warrior, c);
				if (ticks >= DRAW_TICKS) {
					shoot(level, c);
					phase = Phase.FLIGHT;
					ticks = 0;
				}
			}
			case FLIGHT -> {
				if (cart == null || !cart.isAlive()) {
					done = true;
					return true;
				}
				boolean hit = arrow == null || !arrow.isAlive() || arrow.distanceToSqr(cart) < 3.0;
				if (hit || ticks > 40) {
					detonate(level);
					done = true;
				}
			}
		}
		return done;
	}

	/** Тип вагонетки с TNT ищется в реестре по id tnt_minecart (имя константы в разных версиях разное). */
	private static Entity createCart(ServerLevel level) {
		try {
			for (EntityType<?> type : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE) {
				if (EntityType.getKey(type).toString().endsWith("tnt_minecart")) {
					Entity e = type.create(level, EntitySpawnReason.COMMAND);
					if (e == null) {
						enderman21.nullarmy.EndermanSNull.LOGGER.warn("[tnt] create вернул null для {}", EntityType.getKey(type));
					}
					return e;
				}
			}
			enderman21.nullarmy.EndermanSNull.LOGGER.warn("[tnt] тип tnt_minecart не найден в реестре");
		} catch (Throwable t) {
			enderman21.nullarmy.EndermanSNull.LOGGER.warn("[tnt] вагонетка не создана: {}", t.toString());
		}
		return null;
	}

	private void shoot(ServerLevel level, Vec3 aim) {
		warrior.stopUsingItem();
		ItemStack bow = warrior.getMainHandItem();
		ItemStack ammo = new ItemStack(Items.ARROW);
		AbstractArrow a = ((ArrowItem) Items.ARROW).createArrow(level, ammo, warrior, bow);
		a.setPos(warrior.getX(), warrior.getEyeY() - 0.1, warrior.getZ());
		Vec3 from = a.position();
		Vec3 d = aim.subtract(from);
		double hd = Math.sqrt(d.x * d.x + d.z * d.z);
		a.shoot(d.x, d.y + hd * 0.02, d.z, 3.0F, 0.0F);
		a.igniteForSeconds(100.0F);
		a.pickup = AbstractArrow.Pickup.DISALLOWED;
		level.addFreshEntity(a);
		arrow = a;
		AbilityUtil.sound(warrior, SoundEvents.ARROW_SHOOT, 1.0F, 1.0F);
	}

	private void detonate(ServerLevel level) {
		if (cart != null && cart.isAlive()) {
			Vec3 p = cart.position();
			cart.discard();
			level.explode(warrior, p.x, p.y + 0.5, p.z, POWER,
					NullConfig.wraithTntBlockDamage ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE);
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, p.x, p.y + 0.5, p.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		cart = null;
		if (arrow != null && arrow.isAlive()) {
			arrow.discard();
		}
	}

	@Override
	public void stop() {
		if (warrior.level() instanceof ServerLevel level) {
			warrior.stopUsingItem();
			if (cart != null && cart.isAlive()) {
				cart.discard();
			}
			if (arrow != null && arrow.isAlive()) {
				arrow.discard();
			}
			if (placedRail && railPos != null && level.getBlockState(railPos).is(Blocks.RAIL)) {
				level.setBlock(railPos, Blocks.AIR.defaultBlockState(), 3);
			}
		}
		NullGear.giveWeapon(warrior);
	}
}
