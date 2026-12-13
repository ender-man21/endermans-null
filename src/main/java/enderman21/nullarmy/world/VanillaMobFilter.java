package enderman21.nullarmy.world;

import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullWarrior;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;

/** Пока нет своего биома: враждебные мобы не из мода исчезают сразу, как появляются в области Purgatory (структура плюс запас PurgatoryPlacement.mobMargin). */
public final class VanillaMobFilter {
	private VanillaMobFilter() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!NullConfig.purgatoryNoVanillaMobs || level.dimension() != Level.NETHER || !(entity instanceof Enemy)
					|| entity instanceof NullWarrior) {
				return;
			}
			PurgatoryData data = PurgatoryData.get();
			if (data == null) {
				return;
			}
			int margin = PurgatoryPlacement.mobMargin();
			double x = entity.getX() - PurgatoryPlacement.x0();
			double z = entity.getZ() - PurgatoryPlacement.z0();
			if (x >= -margin && z >= -margin && x <= data.sizeX + margin && z <= data.sizeZ + margin) {
				level.getServer().execute(entity::discard);
			}
		});
	}
}
