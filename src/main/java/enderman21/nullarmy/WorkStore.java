package enderman21.nullarmy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Рабочие посты армий (ключ: id тотема): профессия поста, квадратная зона вокруг него и группы, которые на нём работают. */
public final class WorkStore {
	public static final int JOB_NONE = 0;
	public static final int JOB_WOOD = 1;
	/** Номер 2 раньше занимала шахта (удалена); номера профессий сохранены ради старых файлов. */
	public static final int JOB_FARM = 3;
	public static final int JOB_BUILD = 4;
	public static final int JOBS = 5;
	public static final int MIN_RADIUS = 4;
	public static final int DEFAULT_RADIUS = 12;

	/** Рабочий пост: центр зоны это сам блок. */
	public static final class Zone {
		public String id = "";
		public String army = "";
		public int job;
		public boolean hasZone = true;
		public String dim = "";
		public int x;
		public int y;
		public int z;
		public int radius = DEFAULT_RADIUS;
		/** Битовая маска групп: бит (g - 1) для группы g. */
		public int groups;
		/** Пост стройки: файл схемы, поворот (0..3), смещение угла постройки от поста и признак «идёт стройка». */
		public String schem = "";
		public int rot;
		public int ox = 1;
		public int oy;
		public int oz;
		public boolean building;

		public boolean hasGroup(int group) {
			return group >= 1 && group <= NullArmy.GROUPS && (groups & (1 << (group - 1))) != 0;
		}

		public BlockPos pos() {
			return new BlockPos(x, y, z);
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, List<Zone>> posts = new HashMap<>();
	private static Path file;

	private WorkStore() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(WorkStore::load);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> save());
	}

	public static String idOf(String dim, BlockPos pos) {
		return dim + "@" + pos.getX() + "," + pos.getY() + "," + pos.getZ();
	}

	/** Все посты армии. */
	public static List<Zone> of(String armyId) {
		List<Zone> list = posts.get(armyId);
		return list == null ? List.of() : list;
	}

	/** Посты армии, на которых работает группа. */
	public static List<Zone> forGroup(String armyId, int group) {
		List<Zone> out = new ArrayList<>();
		for (Zone z : of(armyId)) {
			if (z.hasGroup(group)) {
				out.add(z);
			}
		}
		return out;
	}

	/** Пост по месту (любой армии) или null. */
	public static Zone at(String dim, BlockPos pos) {
		String id = idOf(dim, pos);
		for (List<Zone> list : posts.values()) {
			for (Zone z : list) {
				if (z.id.equals(id)) {
					return z;
				}
			}
		}
		return null;
	}

	public static Zone add(String armyId, int job, String dim, BlockPos pos) {
		Zone z = new Zone();
		z.id = idOf(dim, pos);
		z.army = armyId;
		z.job = job;
		z.dim = dim;
		z.x = pos.getX();
		z.y = pos.getY();
		z.z = pos.getZ();
		posts.computeIfAbsent(armyId, k -> new ArrayList<>()).add(z);
		save();
		return z;
	}

	public static void remove(Zone zone) {
		List<Zone> list = posts.get(zone.army);
		if (list != null && list.remove(zone)) {
			WorkManager.invalidate(zone);
			save();
		}
	}

	/** Пост ещё зарегистрирован (не снят и не заменён). */
	public static boolean exists(Zone zone) {
		List<Zone> list = posts.get(zone.army);
		return list != null && list.contains(zone);
	}

	public static void changed() {
		save();
	}

	private static void load(MinecraftServer server) {
		file = server.getWorldPath(LevelResource.ROOT).resolve("endermans-null-posts.json");
		posts = new HashMap<>();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Map<String, List<Zone>> loaded = GSON.fromJson(reader, new TypeToken<Map<String, List<Zone>>>() {}.getType());
				if (loaded != null) {
					posts = loaded;
					// Лесорубка отключена: старые зоны выкидываем
					posts.values().forEach(list -> list.removeIf(z -> z.job == JOB_WOOD));
				}
			} catch (Exception e) {
				EndermanSNull.LOGGER.error("Could not read work posts", e);
			}
		}
	}

	private static void save() {
		if (file == null) {
			return;
		}
		try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
			GSON.toJson(posts, writer);
		} catch (IOException e) {
			EndermanSNull.LOGGER.error("Could not save work posts", e);
		}
	}
}
