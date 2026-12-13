package enderman21.nullarmy.world;

import enderman21.nullarmy.EndermanSNull;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;

/** Биом Purgatory (бирюзовый туман, без мобов): красится поверх только что сгенерированных чанков вокруг структуры. */
public final class PurgatoryBiome {
	public static final ResourceKey<Biome> KEY = ResourceKey.create(Registries.BIOME, EndermanSNull.id("purgatory"));
	private PurgatoryBiome() {
	}

	@SuppressWarnings("unchecked")
	public static void apply(ServerLevel level, LevelChunk chunk, PurgatoryData data) {
		int x0 = chunk.getPos().getMinBlockX();
		int z0 = chunk.getPos().getMinBlockZ();
		int margin = PurgatoryPlacement.biomeMargin();
		int ox = PurgatoryPlacement.x0();
		int oz = PurgatoryPlacement.z0();
		if (x0 + 15 < ox - margin || x0 > ox + data.sizeX + margin
				|| z0 + 15 < oz - margin || z0 > oz + data.sizeZ + margin) {
			return;
		}
		Holder<Biome> biome;
		try {
			biome = level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(KEY);
		} catch (RuntimeException e) {
			return;
		}
		for (LevelChunkSection section : chunk.getSections()) {
			if (section.getBiomes() instanceof PalettedContainer<?> raw) {
				PalettedContainer<Holder<Biome>> container = (PalettedContainer<Holder<Biome>>) raw;
				for (int x = 0; x < 4; x++) {
					for (int y = 0; y < 4; y++) {
						for (int z = 0; z < 4; z++) {
							container.set(x, y, z, biome);
						}
					}
				}
			}
		}
	}
}
