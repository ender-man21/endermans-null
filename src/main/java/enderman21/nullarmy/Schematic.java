package enderman21.nullarmy;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Схема постройки: блоки из ванильного .nbt структуры или Sponge .schem. Только блоки и их состояния. */
public final class Schematic {
	public final int w;
	public final int h;
	public final int l;
	/** Состояния по индексу (y * l + z) * w + x; null это воздух или служебный блок. */
	private final BlockState[] states;
	public final int count;

	private Schematic(int w, int h, int l, BlockState[] states) {
		this.w = w;
		this.h = h;
		this.l = l;
		this.states = states;
		int n = 0;
		for (BlockState s : states) {
			if (s != null) {
				n++;
			}
		}
		this.count = n;
	}

	/** Схема, повёрнутая на rot * 90 градусов, блоки отсортированы по слоям снизу вверх (в слое сначала сплошные). */
	public static final class Built {
		public int w;
		public int h;
		public int l;
		public int[] x;
		public int[] y;
		public int[] z;
		public BlockState[] st;

		public int size() {
			return st.length;
		}
	}

	public Built build(int rot) {
		rot = ((rot % 4) + 4) % 4;
		Rotation rotation = Rotation.values()[rot];
		Built b = new Built();
		b.w = rot % 2 == 0 ? w : l;
		b.l = rot % 2 == 0 ? l : w;
		b.h = h;
		int[] ex = new int[count];
		int[] ey = new int[count];
		int[] ez = new int[count];
		BlockState[] es = new BlockState[count];
		long[] keys = new long[count];
		int n = 0;
		for (int y = 0; y < h; y++) {
			for (int z = 0; z < l; z++) {
				for (int x = 0; x < w; x++) {
					BlockState s = states[(y * l + z) * w + x];
					if (s == null) {
						continue;
					}
					int nx;
					int nz;
					switch (rot) {
						case 1 -> {
							nx = l - 1 - z;
							nz = x;
						}
						case 2 -> {
							nx = w - 1 - x;
							nz = l - 1 - z;
						}
						case 3 -> {
							nx = z;
							nz = w - 1 - x;
						}
						default -> {
							nx = x;
							nz = z;
						}
					}
					BlockState rs = rot == 0 ? s : s.rotate(rotation);
					ex[n] = nx;
					ey[n] = y;
					ez[n] = nz;
					es[n] = rs;
					keys[n] = ((long) (y * 2 + (attached(rs) ? 1 : 0)) << 32) | n;
					n++;
				}
			}
		}
		Arrays.sort(keys, 0, n);
		b.x = new int[n];
		b.y = new int[n];
		b.z = new int[n];
		b.st = new BlockState[n];
		for (int i = 0; i < n; i++) {
			int e = (int) (keys[i] & 0xFFFFFFFFL);
			b.x[i] = ex[e];
			b.y[i] = ey[e];
			b.z[i] = ez[e];
			b.st[i] = es[e];
		}
		return b;
	}

	/** Блок без коллизии (факел, кнопка, ковёр-подобное): ставится после сплошных блоков слоя. */
	private static boolean attached(BlockState s) {
		try {
			return s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
		} catch (Exception e) {
			return false;
		}
	}

	// ---- чтение файлов ----

	public static Schematic parse(byte[] data) throws IOException {
		CompoundTag root;
		try {
			root = NbtIo.readCompressed(new ByteArrayInputStream(data), NbtAccounter.unlimitedHeap());
		} catch (IOException e) {
			root = NbtIo.read(new DataInputStream(new ByteArrayInputStream(data)));
		}
		if (!root.getListOrEmpty("palette").isEmpty() && !root.getListOrEmpty("blocks").isEmpty()) {
			return parseStructure(root);
		}
		return parseSponge(root);
	}

	private static void checkSize(int w, int h, int l) throws IOException {
		if (w <= 0 || h <= 0 || l <= 0 || (long) w * h * l > NullConfig.maxSchematicVolume) {
			throw new IOException("schematic too large or empty: " + w + "x" + h + "x" + l);
		}
	}

	private static Schematic parseStructure(CompoundTag root) throws IOException {
		ListTag size = root.getListOrEmpty("size");
		int w = size.getIntOr(0, 0);
		int h = size.getIntOr(1, 0);
		int l = size.getIntOr(2, 0);
		checkSize(w, h, l);
		ListTag pal = root.getListOrEmpty("palette");
		BlockState[] palette = new BlockState[pal.size()];
		for (int i = 0; i < palette.length; i++) {
			CompoundTag e = pal.getCompoundOrEmpty(i);
			BlockState st = state(e.getStringOr("Name", "minecraft:air"));
			CompoundTag props = e.getCompoundOrEmpty("Properties");
			for (String key : props.keySet()) {
				st = withProperty(st, key, props.getStringOr(key, ""));
			}
			palette[i] = st;
		}
		BlockState[] states = new BlockState[w * h * l];
		ListTag blocks = root.getListOrEmpty("blocks");
		for (int i = 0; i < blocks.size(); i++) {
			CompoundTag b = blocks.getCompoundOrEmpty(i);
			ListTag pos = b.getListOrEmpty("pos");
			int x = pos.getIntOr(0, -1);
			int y = pos.getIntOr(1, -1);
			int z = pos.getIntOr(2, -1);
			int idx = b.getIntOr("state", -1);
			if (x < 0 || y < 0 || z < 0 || x >= w || y >= h || z >= l || idx < 0 || idx >= palette.length) {
				continue;
			}
			states[(y * l + z) * w + x] = usable(palette[idx]);
		}
		return new Schematic(w, h, l, states);
	}

	private static Schematic parseSponge(CompoundTag root) throws IOException {
		CompoundTag s = root;
		CompoundTag inner = root.getCompoundOrEmpty("Schematic");
		if (!inner.isEmpty()) {
			s = inner;
		}
		int w = s.getIntOr("Width", 0);
		int h = s.getIntOr("Height", 0);
		int l = s.getIntOr("Length", 0);
		checkSize(w, h, l);
		CompoundTag paletteTag;
		byte[] data;
		CompoundTag blocksTag = s.getCompoundOrEmpty("Blocks");
		if (!blocksTag.isEmpty()) {
			paletteTag = blocksTag.getCompoundOrEmpty("Palette");
			data = blocksTag.getByteArray("Data").orElse(new byte[0]);
		} else {
			paletteTag = s.getCompoundOrEmpty("Palette");
			data = s.getByteArray("BlockData").orElse(new byte[0]);
		}
		if (paletteTag.isEmpty() || data.length == 0) {
			throw new IOException("unknown schematic format");
		}
		List<BlockState> palette = new ArrayList<>();
		for (String key : paletteTag.keySet()) {
			int idx = paletteTag.getIntOr(key, -1);
			if (idx < 0 || idx > 100000) {
				continue;
			}
			while (palette.size() <= idx) {
				palette.add(null);
			}
			palette.set(idx, usable(parseFull(key)));
		}
		BlockState[] states = new BlockState[w * h * l];
		int pos = 0;
		int i = 0;
		while (i < data.length && pos < states.length) {
			int value = 0;
			int shift = 0;
			while (i < data.length) {
				int b = data[i++] & 0xFF;
				value |= (b & 0x7F) << shift;
				if ((b & 0x80) == 0) {
					break;
				}
				shift += 7;
			}
			states[pos++] = value >= 0 && value < palette.size() ? palette.get(value) : null;
		}
		return new Schematic(w, h, l, states);
	}

	private static BlockState usable(BlockState s) {
		if (s == null || s.isAir() || s.is(Blocks.STRUCTURE_VOID) || s.is(Blocks.JIGSAW) || s.is(Blocks.STRUCTURE_BLOCK)) {
			return null;
		}
		return s;
	}

	private static BlockState state(String name) {
		int colon = name.indexOf(':');
		Identifier id = colon < 0 ? Identifier.fromNamespaceAndPath("minecraft", name)
				: Identifier.fromNamespaceAndPath(name.substring(0, colon), name.substring(colon + 1));
		Block block = BuiltInRegistries.BLOCK.getValue(id);
		return block.defaultBlockState();
	}

	/** Строка вида minecraft:oak_stairs[facing=north,half=bottom]. */
	private static BlockState parseFull(String text) {
		int br = text.indexOf('[');
		BlockState st = state(br < 0 ? text : text.substring(0, br));
		if (br >= 0 && text.endsWith("]")) {
			for (String pair : text.substring(br + 1, text.length() - 1).split(",")) {
				int eq = pair.indexOf('=');
				if (eq > 0) {
					st = withProperty(st, pair.substring(0, eq).trim(), pair.substring(eq + 1).trim());
				}
			}
		}
		return st;
	}

	private static BlockState withProperty(BlockState state, String key, String value) {
		Property<?> property = state.getBlock().getStateDefinition().getProperty(key);
		return property == null ? state : apply(state, property, value);
	}

	private static <T extends Comparable<T>> BlockState apply(BlockState state, Property<T> property, String value) {
		Optional<T> parsed = property.getValue(value);
		return parsed.isPresent() ? state.setValue(property, parsed.get()) : state;
	}
}
