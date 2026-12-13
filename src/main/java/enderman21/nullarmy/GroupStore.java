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
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Названия подгрупп армии (ключ: id тотема). Пустое имя значит «по умолчанию»: клиент пишет «Группа N». */
public final class GroupStore {
	public static final int MAX_LEN = 16;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Map<String, String[]> names = new HashMap<>();
	private static Path file;

	private GroupStore() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(GroupStore::load);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> save());
	}

	/** Имена групп 0..GROUPS (нулевая не используется), пустая строка = имя по умолчанию. */
	public static List<String> names(String armyId) {
		List<String> list = new ArrayList<>();
		String[] stored = names.get(armyId);
		for (int g = 0; g <= NullArmy.GROUPS; g++) {
			list.add(stored != null && g < stored.length && stored[g] != null ? stored[g] : "");
		}
		return list;
	}

	public static void set(String armyId, int group, String name) {
		if (armyId.isEmpty() || group < 1 || group > NullArmy.GROUPS) {
			return;
		}
		StringBuilder clean = new StringBuilder();
		for (char c : name.toCharArray()) {
			if (c >= 32 && c != 127 && clean.length() < MAX_LEN) {
				clean.append(c);
			}
		}
		String[] stored = names.computeIfAbsent(armyId, k -> new String[NullArmy.GROUPS + 1]);
		if (stored.length < NullArmy.GROUPS + 1) {
			stored = java.util.Arrays.copyOf(stored, NullArmy.GROUPS + 1);
			names.put(armyId, stored);
		}
		stored[group] = clean.toString().trim();
		save();
	}

	private static void load(MinecraftServer server) {
		file = server.getWorldPath(LevelResource.ROOT).resolve("endermans-null-groups.json");
		names = new HashMap<>();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Map<String, String[]> loaded = GSON.fromJson(reader, new TypeToken<Map<String, String[]>>() {}.getType());
				if (loaded != null) {
					names = loaded;
				}
			} catch (Exception e) {
				EndermanSNull.LOGGER.error("Could not read group names", e);
			}
		}
	}

	private static void save() {
		if (file == null) {
			return;
		}
		try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
			GSON.toJson(names, writer);
		} catch (IOException e) {
			EndermanSNull.LOGGER.error("Could not save group names", e);
		}
	}
}
