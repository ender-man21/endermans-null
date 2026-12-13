package enderman21.nullarmy.world;

import enderman21.nullarmy.ModEntities;
import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Стражи Purgatory спавнятся возле игроков в зале на заранее найденных площадках (список точек из схемы),
 * пока жив JamatoP. После его смерти новые стражи не появляются.
 */
public final class GuardSpawner {
	private GuardSpawner() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(GuardSpawner::tick);
	}

	private static void tick(ServerLevel level) {
		if (level.dimension() != Level.NETHER || !NullConfig.purgatoryEnabled || !PurgatoryState.jamatoAlive()) {
			return;
		}
		long interval = Math.max(1L, Math.round(NullConfig.guardSpawnSeconds * 20.0));
		if (level.getGameTime() % interval != 0) {
			return;
		}
		PurgatoryData data = PurgatoryData.get();
		if (data == null) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			double lx = player.getX() - PurgatoryPlacement.x0();
			double lz = player.getZ() - PurgatoryPlacement.z0();
			if (lx < 0 || lz < 0 || lx >= data.sizeX || lz >= data.sizeZ) {
				continue;
			}
			java.util.List<NullWarrior> guards = level.getEntitiesOfClass(NullWarrior.class, player.getBoundingBox().inflate(80.0),
					w -> w.isGuard() && !w.isCommander());
			int near = guards.size();
			// Давно простаивающих и далёких от всех игроков стражей убираем: они не должны занимать лимит
			for (NullWarrior g : guards) {
				if (g.tickCount > 600 && g.getTarget() == null) {
					boolean seen = false;
					for (ServerPlayer other : level.players()) {
						seen |= other.distanceToSqr(g) < 30.0 * 30.0;
					}
					if (!seen) {
						g.discard();
						near--;
					}
				}
			}
			if (near >= NullConfig.guardCap) {
				continue;
			}
			spawnNear(level, data, player);
		}
	}

	private static void spawnNear(ServerLevel level, PurgatoryData data, ServerPlayer player) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int attempt = 0; attempt < 30; attempt++) {
			double ang = level.getRandom().nextDouble() * Math.PI * 2.0;
			double d = 14.0 + level.getRandom().nextDouble() * 26.0;
			int bx = (int) Math.floor(player.getX() + Math.cos(ang) * d);
			int bz = (int) Math.floor(player.getZ() + Math.sin(ang) * d);
			int top = (int) player.getY() + 10;
			int bottom = Math.max(level.getMinY() + 2, (int) player.getY() - 16);
			for (int y = top; y >= bottom; y--) {
				pos.set(bx, y, bz);
				if (!level.hasChunkAt(pos)) {
					break;
				}
				BlockState ground = level.getBlockState(pos);
				if (ground.getCollisionShape(level, pos).isEmpty() || !ground.getFluidState().isEmpty()) {
					continue;
				}
				pos.set(bx, y + 1, bz);
				boolean free1 = level.getBlockState(pos).isAir();
				pos.set(bx, y + 2, bz);
				boolean free2 = level.getBlockState(pos).isAir();
				if (free1 && free2 && player.distanceToSqr(bx + 0.5, y + 1, bz + 0.5) > 12.0 * 12.0) {
					spawnGuard(level, bx + 0.5, y + 1, bz + 0.5);
					return;
				}
				break;
			}
		}
	}

	/** Создаёт стража в точке: экипировка воина и имя как у солдата, снаряжение не выпадает, пост в точке спавна. */
	public static NullWarrior spawnGuard(ServerLevel level, double x, double y, double z) {
		NullWarrior guard = ModEntities.NULL_GUARD.create(level, EntitySpawnReason.NATURAL);
		if (guard == null) {
			return null;
		}
		guard.setPos(x, y, z);
		guard.setYRot(level.getRandom().nextFloat() * 360.0F);
		NullGear.equip(guard, NullWarrior.Rank.SOLDIER);
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			guard.setDropChance(slot, 0.0F);
		}
		guard.guardHere(BlockPos.containing(x, y, z));
		level.addFreshEntity(guard);
		return guard;
	}
}
