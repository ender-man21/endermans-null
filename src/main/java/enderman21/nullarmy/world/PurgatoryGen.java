package enderman21.nullarmy.world;

import enderman21.nullarmy.NullConfig;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.EnumSet;

/**
 * Purgatory: гигантская схема на дне Нижнего мира плюс плавная рампа потолка вокруг неё.
 * Работает на событии «чанк только что сгенерирован» (без API генерации мира, он меняется между версиями)
 * и пишет только в этот самый чанк: внутри прямоугольника схемы копирует данные, вокруг поднимает потолок.
 */
public final class PurgatoryGen {
	/** Порог «открытой» зоны: плоское лавовое море и высокий потолок. */
	private static final double OPEN_T = 0.55;
	/** Высота ванильного потолка Нижнего мира (над дном). Низ потолка в открытой зоне берётся из раскладки схемы (roofUnder). */
	private static final int VANILLA_ROOF = 127;
	/** С какой высоты вычищаем ванильный потолок на рампе. */
	private static final int CLEAR_FROM = 120;

	private PurgatoryGen() {
	}

	public static void register() {
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, newlyGenerated) -> {
			if (newlyGenerated && NullConfig.purgatoryEnabled && level.dimension() == Level.NETHER) {
				generate(level, chunk);
			}
		});
	}

	private static void generate(ServerLevel level, LevelChunk chunk) {
		PurgatoryData data = PurgatoryData.get();
		if (data == null) {
			return;
		}
		int x0 = PurgatoryPlacement.x0();
		int z0 = PurgatoryPlacement.z0();
		int zoneR = PurgatoryPlacement.zoneRadius();
		int inner = PurgatoryPlacement.innerRadius();
		int roofUnder = data.layout.roofUnder;
		PurgatoryBiome.apply(level, chunk, data);
		int cx0 = chunk.getPos().getMinBlockX();
		int cz0 = chunk.getPos().getMinBlockZ();
		int bx1 = x0 + data.sizeX - 1;
		int bz1 = z0 + data.sizeZ - 1;
		// Далеко от структуры: ничего не делаем
		int sdx = Math.max(Math.max(x0 - (cx0 + 15), cx0 - bx1), 0);
		int sdz = Math.max(Math.max(z0 - (cz0 + 15), cz0 - bz1), 0);
		if ((double) sdx * sdx + (double) sdz * sdz >= (double) zoneR * zoneR) {
			return;
		}
		int minY = level.getMinY();
		int maxY = minY + level.getHeight() - 1;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		boolean inside = cx0 >= x0 && cx0 + 15 <= bx1 && cz0 >= z0 && cz0 + 15 <= bz1;
		if (inside) {
			int[] cells = data.chunk((cx0 - x0) >> 4, (cz0 - z0) >> 4);
			int top = Math.min(data.sizeY - 1, maxY - minY);
			for (int y = 0; y <= top; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						put(chunk, pos, x, minY + y, z, data.state(cells[(y * 16 + z) * 16 + x]));
					}
				}
			}
			// Неровный низ бедроковой крыши: до 3 блоков вниз от плиты, но только там, где над воздухом лежит сама плита
			// (так кабинет и другие помещения в крыше не задеваются)
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					int r = roughDepth(cx0 + x, cz0 + z);
					boolean supported = !data.state(cells[(roofUnder * 16 + z) * 16 + x]).isAir();
					for (int y = roofUnder - 1; supported && y >= roofUnder - r; y--) {
						if (data.state(cells[(y * 16 + z) * 16 + x]).isAir()) {
							put(chunk, pos, x, minY + y, z, Blocks.BEDROCK.defaultBlockState());
						} else {
							supported = false;
						}
					}
				}
			}
			finish(chunk);
			return;
		}
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
		BlockState lava = Blocks.LAVA.defaultBlockState();
		BlockState netherrack = Blocks.NETHERRACK.defaultBlockState();
		int top = maxY - minY;
		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				int wx = cx0 + x;
				int wz = cz0 + z;
				int dx = Math.max(Math.max(x0 - wx, wx - bx1), 0);
				int dz = Math.max(Math.max(z0 - wz, wz - bz1), 0);
				double d = Math.sqrt((double) dx * dx + (double) dz * dz);
				if (d >= zoneR) {
					continue;
				}
				double a = d <= inner ? 1.0 : 1.0 - smooth((d - inner) / (zoneR - inner));
				double ap = a + noise(wx, wz) * 2.0 * a * (1.0 - a);
				ap = Math.max(0.0, Math.min(1.0, ap));
				if (ap < 0.04) {
					continue;
				}
				boolean open = ap + hash(wx >> 2, wz >> 2, 77) * 0.025 > OPEN_T;
				int u = open ? roofUnder - roughDepth(wx, wz) : VANILLA_ROOF + (int) Math.round((roofUnder - VANILLA_ROOF) * smooth(ap / OPEN_T));
				if (!open && u < VANILLA_ROOF + 7) {
					continue;
				}
				u = Math.min(u, top);
				if (open) {
					put(chunk, pos, x, minY, z, bedrock);
					put(chunk, pos, x, minY + 1, z, lava);
					for (int y = 2; y < u; y++) {
						put(chunk, pos, x, minY + y, z, air);
					}
					for (int y = u; y <= top; y++) {
						put(chunk, pos, x, minY + y, z, bedrock);
					}
				} else {
					int tn = 5 + (int) Math.round(4.0 * (hash(wx >> 1, wz >> 1, 5) * 0.5 + 0.5));
					for (int y = CLEAR_FROM; y < u; y++) {
						put(chunk, pos, x, minY + y, z, air);
					}
					for (int y = u; y <= top; y++) {
						put(chunk, pos, x, minY + y, z, y < u + tn ? netherrack : bedrock);
					}
				}
			}
		}
		finish(chunk);
	}

	/** Неровность низа крыши: 0..3 блока. */
	private static int roughDepth(int x, int z) {
		double n = valueNoise(x / 9.0, z / 9.0, 91) * 0.7 + hash(x, z, 92) * 0.3;
		return (int) Math.round(Math.max(0.0, Math.min(1.0, n * 0.5 + 0.5)) * 3.0);
	}

	private static double smooth(double t) {
		t = Math.max(0.0, Math.min(1.0, t));
		return t * t * (3.0 - 2.0 * t);
	}

	/** Случайное число в диапазоне [-1, 1] для целой клетки. */
	private static double hash(int x, int z, int seed) {
		int h = x * 374761393 + z * 668265263 + seed * 1442695041;
		h = (h ^ (h >>> 13)) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFF) / 32767.5 - 1.0;
	}

	private static double valueNoise(double x, double z, int seed) {
		int x0 = (int) Math.floor(x);
		int z0 = (int) Math.floor(z);
		double sx = smooth(x - x0);
		double sz = smooth(z - z0);
		double a = hash(x0, z0, seed) * (1 - sx) + hash(x0 + 1, z0, seed) * sx;
		double b = hash(x0, z0 + 1, seed) * (1 - sx) + hash(x0 + 1, z0 + 1, seed) * sx;
		return a * (1 - sz) + b * sz;
	}

	/** Крупный шум для неровной границы зоны, значения примерно в [-1, 1]. */
	private static double noise(int x, int z) {
		return valueNoise(x / 220.0, z / 220.0, 11) * 0.55
				+ valueNoise(x / 80.0, z / 80.0, 23) * 0.3
				+ valueNoise(x / 28.0, z / 28.0, 37) * 0.15;
	}

	/**
	 * Быстрая запись прямо в секцию чанка, без пересчёта освещения и обновлений соседей (по блоку это
	 * слишком медленно: игра зависала). Блоки с блок-сущностями (сундук, коптильня, колокол) идут обычным путём.
	 */
	private static void put(LevelChunk chunk, BlockPos.MutableBlockPos pos, int x, int y, int z, BlockState state) {
		if (state.hasBlockEntity()) {
			pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
			chunk.setBlockState(pos, state, 0);
			return;
		}
		LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
		section.setBlockState(x, y & 15, z, state, false);
	}

	private static void finish(LevelChunk chunk) {
		Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.WORLD_SURFACE, Heightmap.Types.MOTION_BLOCKING));
		chunk.markUnsaved();
	}
}
