package enderman21.nullarmy.world;

import enderman21.nullarmy.EndermanSNull;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Схема Purgatory в компактном виде (ресурс endermans-null/purgatory.bin, см. формат PGT1 в tools/convert.py).
 * Загружается один раз при первом обращении; чанки схемы разжимаются по запросу.
 */
public final class PurgatoryData {
	/**
	 * Раскладка схемы (ресурс endermans-null/purgatory_layout.json, его пишет tools/convert.py): все координаты в системе
	 * холста, то есть относительно угла схемы. Положение самой схемы в мире задаёт {@link PurgatoryPlacement}.
	 */
	public static final class Layout {
		/** Где стоит босс в кабинете, куда телепортируются игроки перед ломкой пола и где босс появляется на арене: x, y, z блока. */
		public int[] office;
		public int[] cell;
		public int[] arena;
		public Glass glass;
		/** Нижний слой бедроковой крыши (над ним потолок открытой зоны). */
		public int roofUnder;

		public static final class Glass {
			public int y, x0, x1, z0, z1;
		}

		void validate() {
			if (office == null || office.length != 3 || cell == null || cell.length != 3 || arena == null || arena.length != 3
					|| glass == null || glass.x1 < glass.x0 || glass.z1 < glass.z0 || roofUnder <= 0) {
				throw new IllegalStateException("bad purgatory_layout.json");
			}
		}
	}

	private static PurgatoryData instance;
	private static boolean failed;

	public final int sizeX, sizeY, sizeZ;
	public final int entryX, entryY, entryZ;
	private final BlockState[] palette;
	private final int gridX, gridZ;
	private final byte[] file;
	private final int[] offsets;
	private final int[] lengths;
	/** Точки (x, y, z относительно угла схемы), где могут стоять стражи: у стен зала и на арене. */
	public final int[] perimeter;
	public final int[] arena;
	public final Layout layout;

	private PurgatoryData(byte[] file, Layout layout) {
		this.file = file;
		this.layout = layout;
		ByteBuffer buf = ByteBuffer.wrap(file);
		byte[] magic = new byte[4];
		buf.get(magic);
		if (!new String(magic, StandardCharsets.US_ASCII).equals("PGT1")) {
			throw new IllegalStateException("bad purgatory.bin magic");
		}
		sizeX = buf.getInt();
		sizeY = buf.getInt();
		sizeZ = buf.getInt();
		entryX = buf.getInt();
		entryY = buf.getInt();
		entryZ = buf.getInt();
		int n = buf.getInt();
		palette = new BlockState[n];
		for (int i = 0; i < n; i++) {
			String name = utf(buf);
			int props = buf.get() & 255;
			Block block = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath(name.substring(0, name.indexOf(':')), name.substring(name.indexOf(':') + 1)));
			if (block == Blocks.AIR && !name.equals("minecraft:air")) {
				EndermanSNull.LOGGER.warn("Purgatory: unknown block {}", name);
			}
			BlockState state = block.defaultBlockState();
			for (int p = 0; p < props; p++) {
				String key = utf(buf);
				String value = utf(buf);
				Property<?> property = block.getStateDefinition().getProperty(key);
				if (property != null) {
					state = apply(state, property, value);
				}
			}
			palette[i] = state;
		}
		gridX = buf.getInt();
		gridZ = buf.getInt();
		offsets = new int[gridX * gridZ];
		lengths = new int[gridX * gridZ];
		for (int i = 0; i < offsets.length; i++) {
			int len = buf.getInt();
			offsets[i] = buf.position();
			lengths[i] = len;
			buf.position(buf.position() + len);
		}
		perimeter = readPoints(buf);
		arena = readPoints(buf);
	}

	private static int[] readPoints(ByteBuffer buf) {
		int n = buf.getInt();
		int[] out = new int[n * 3];
		for (int i = 0; i < out.length; i++) {
			out[i] = buf.getInt();
		}
		return out;
	}

	private static String utf(ByteBuffer buf) {
		int len = buf.getShort() & 0xFFFF;
		byte[] bytes = new byte[len];
		buf.get(bytes);
		return new String(bytes, StandardCharsets.UTF_8);
	}

	private static <T extends Comparable<T>> BlockState apply(BlockState state, Property<T> property, String value) {
		Optional<T> parsed = property.getValue(value);
		return parsed.isPresent() ? state.setValue(property, parsed.get()) : state;
	}

	/** Данные схемы или null, если ресурс не найден или повреждён. */
	public static synchronized PurgatoryData get() {
		if (instance == null && !failed) {
			try (InputStream in = PurgatoryData.class.getResourceAsStream("/endermans-null/purgatory.bin")) {
				if (in == null) {
					throw new IOException("resource missing");
				}
				byte[] bin = in.readAllBytes();
				instance = new PurgatoryData(bin, readLayout());
				EndermanSNull.LOGGER.info("Purgatory schematic loaded: {}x{}x{}", instance.sizeX, instance.sizeY, instance.sizeZ);
			} catch (Exception e) {
				failed = true;
				EndermanSNull.LOGGER.error("Purgatory schematic failed to load", e);
			}
		}
		return instance;
	}

	private static Layout readLayout() throws IOException {
		try (InputStream in = PurgatoryData.class.getResourceAsStream("/endermans-null/purgatory_layout.json")) {
			if (in == null) {
				throw new IOException("layout resource missing");
			}
			Layout layout = new com.google.gson.Gson().fromJson(new java.io.InputStreamReader(in, StandardCharsets.UTF_8), Layout.class);
			if (layout == null) {
				throw new IOException("layout resource empty");
			}
			layout.validate();
			return layout;
		}
	}

	public BlockState state(int index) {
		return palette[index];
	}

	/** Содержимое чанка схемы (cx, cz внутри сетки): sizeY*256 индексов палитры в порядке y, z, x. */
	public int[] chunk(int cx, int cz) {
		int i = cz * gridX + cx;
		int cells = sizeY * 256;
		byte[] raw = new byte[cells * 2];
		Inflater inflater = new Inflater();
		try {
			inflater.setInput(file, offsets[i], lengths[i]);
			int got = 0;
			while (got < raw.length && !inflater.finished()) {
				int r = inflater.inflate(raw, got, raw.length - got);
				if (r == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
					break;
				}
				got += r;
			}
		} catch (DataFormatException e) {
			throw new IllegalStateException(e);
		} finally {
			inflater.end();
		}
		int[] out = new int[cells];
		for (int k = 0; k < cells; k++) {
			out[k] = (raw[k] & 255) | ((raw[cells + k] & 255) << 8);
		}
		return out;
	}

	private int cachedCx = -1;
	private int cachedCz = -1;
	private int[] cachedCells;

	/** Блок схемы по координатам относительно угла схемы (для восстановления стекла пола). */
	public synchronized BlockState stateAt(int lx, int ly, int lz) {
		int cx = lx >> 4;
		int cz = lz >> 4;
		if (cx != cachedCx || cz != cachedCz || cachedCells == null) {
			cachedCells = chunk(cx, cz);
			cachedCx = cx;
			cachedCz = cz;
		}
		return palette[cachedCells[(ly * 16 + (lz & 15)) * 16 + (lx & 15)]];
	}

	public int gridX() {
		return gridX;
	}

	public int gridZ() {
		return gridZ;
	}
}
