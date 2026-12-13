package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Wraith в воде не плывёт к берегу, а выбирается быстро тем, что у него есть: трезубец Riptide III выстреливает им к берегу,
 * остальные бросают жемчуг на берег. Включается, когда он уже пару секунд в воде.
 */
public class WaterEscape implements Ability {
	private static final int IN_WATER_TICKS = 30;
	private static final double MAX_SHORE = 45.0;
	private static final int WINDUP = 6;
	private static final int FLIGHT_TICKS = 30;
	private static final int RIPTIDE_LEVEL = 3;

	private final NullWarrior warrior;
	private int waterTicks;
	private Vec3 shore;
	private int windup;
	private int flight;
	private boolean launched;
	private boolean done;
	private boolean riptide;

	public WaterEscape(NullWarrior warrior) {
		this.warrior = warrior;
	}

	@Override
	public String id() {
		return "water_escape";
	}

	@Override
	public boolean usable() {
		return warrior.isWraith() && !warrior.isSurveying();
	}

	@Override
	public float utility() {
		if (!warrior.isInWater() || warrior.isPassenger()) {
			waterTicks = 0;
			return 0.0F;
		}
		waterTicks++;
		return waterTicks >= IN_WATER_TICKS && findShore() != null ? 0.95F : 0.0F;
	}

	@Override
	public int cooldownAfter() {
		return 30;
	}

	@Override
	public boolean canContinue() {
		return !done;
	}

	@Override
	public void start() {
		done = false;
		launched = false;
		flight = 0;
		windup = WINDUP;
		shore = findShore();
		riptide = warrior.getOffhandItem().is(Items.TRIDENT);
		warrior.getNavigation().stop();
		if (!riptide) {
			warrior.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.ENDER_PEARL));
			AbilityUtil.sound(warrior, SoundEvents.ENDER_PEARL_THROW, 0.8F, 1.0F);
		}
	}

	@Override
	public boolean tick() {
		if (shore == null) {
			return true;
		}
		if (launched) {
			// Ждём, пока рывок донесёт воина; конец, когда он на суше или время вышло
			if (warrior.level() instanceof ServerLevel sl) {
				sl.sendParticles(ParticleTypes.SPLASH, warrior.getX(), warrior.getY() + 0.5, warrior.getZ(), 6, 0.3, 0.3, 0.3, 0.1);
			}
			if (++flight > FLIGHT_TICKS || (!warrior.isInWater() && warrior.onGround())) {
				done = true;
				return true;
			}
			return false;
		}
		warrior.getNavigation().stop();
		AbilityUtil.faceNow(warrior, shore.add(0.0, 1.0, 0.0));
		if (--windup > 0) {
			return false;
		}
		if (riptide) {
			Vec3 dir = shore.subtract(warrior.position());
			Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
			if (flat.lengthSqr() < 1.0e-4) {
				done = true;
				return true;
			}
			Vec3 push = flat.normalize().add(0.0, 0.35, 0.0).normalize().scale(3.0 * (1 + RIPTIDE_LEVEL) / 4.0);
			warrior.setDeltaMovement(warrior.getDeltaMovement().add(push));
			AbilityUtil.startSpin(warrior, 12, 0.0F, warrior.getOffhandItem());
			AbilityUtil.sound(warrior, SoundEvents.TRIDENT_RIPTIDE_3.value(), 1.0F, 1.0F);
			launched = true;
			return false;
		}
		if (warrior.level() instanceof ServerLevel level) {
			Vec3 start = warrior.position();
			for (int i = 1; i <= 8; i++) {
				Vec3 p = start.lerp(shore, i / 8.0);
				level.sendParticles(ParticleTypes.PORTAL, p.x, p.y + 1.0, p.z, 4, 0.1, 0.1, 0.1, 0.1);
			}
			fx(level, start);
			warrior.setPos(shore.x, shore.y, shore.z);
			warrior.setDeltaMovement(0.0, 0.0, 0.0);
			warrior.fallDistance = 0;
			fx(level, shore);
		}
		done = true;
		return true;
	}

	@Override
	public void stop() {
		AbilityUtil.setSpinFlag(warrior, false);
		NullGear.giveWeapon(warrior);
		warrior.fallDistance = 0.0F;
		waterTicks = 0;
	}

	private void fx(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.PORTAL, at.x, at.y + 1.0, at.z, 40, 0.4, 0.9, 0.4, 0.4);
		AbilityUtil.sound(warrior, SoundEvents.ENDERMAN_TELEPORT, 1.0F, 1.0F);
	}

	/** Ближайшее место на суше (твёрдая опора, воздух над ней, без воды) в кольцах вокруг воина. */
	private Vec3 findShore() {
		for (double r = 4.0; r <= MAX_SHORE; r += 3.0) {
			Vec3 best = null;
			for (int i = 0; i < 16; i++) {
				double a = i * (Math.PI * 2.0 / 16.0);
				double x = warrior.getX() + Math.cos(a) * r;
				double z = warrior.getZ() + Math.sin(a) * r;
				for (int dy = 4; dy >= -4; dy--) {
					double y = Math.floor(warrior.getY()) + dy;
					BlockPos feet = BlockPos.containing(x, y, z);
					BlockPos below = feet.below();
					AABB box = warrior.getBoundingBox().move(x - warrior.getX(), y - warrior.getY(), z - warrior.getZ());
					if (warrior.level().noCollision(warrior, box)
							&& warrior.level().getFluidState(feet).isEmpty()
							&& warrior.level().getFluidState(below).isEmpty()
							&& !warrior.level().getBlockState(below).getCollisionShape(warrior.level(), below).isEmpty()) {
						best = new Vec3(x, y, z);
						break;
					}
				}
				if (best != null) {
					return best;
				}
			}
		}
		return null;
	}
}
