package enderman21.nullarmy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Схемы построек на сервере: папка endermans-null-schematics в мире. Файлы приходят от клиентов кусками. */
public final class SchematicStore {
	public static final int CHUNK = 28000;

	private static Path dir;
	private static final Map<String, Schematic> CACHE = new HashMap<>();
	private static final Map<String, Long> STAMPS = new HashMap<>();

	/** Незавершённая загрузка игрока. */
	private static final class Upload {
		String name;
		byte[][] parts;
		int received;
		int bytes;
	}

	private static final Map<UUID, Upload> UPLOADS = new HashMap<>();

	private SchematicStore() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(SchematicStore::init);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			CACHE.clear();
			STAMPS.clear();
			UPLOADS.clear();
		});
	}

	private static void init(MinecraftServer server) {
		dir = server.getWorldPath(LevelResource.ROOT).resolve("endermans-null-schematics");
		CACHE.clear();
		STAMPS.clear();
		UPLOADS.clear();
		try {
			Files.createDirectories(dir);
		} catch (IOException e) {
			EndermanSNull.LOGGER.error("Could not create schematics folder", e);
		}
	}

	/** Допустимое имя файла: без путей и странных символов, расширение .nbt или .schem. Иначе пустая строка. */
	public static String clean(String name) {
		if (name == null) {
			return "";
		}
		String n = name.replace('\\', '/');
		n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[^\\p{L}\\p{N}._ -]", "_").trim();
		String lower = n.toLowerCase(java.util.Locale.ROOT);
		if (n.length() < 5 || n.length() > 80 || !(lower.endsWith(".nbt") || lower.endsWith(".schem"))) {
			return "";
		}
		return n;
	}

	/** Папка схем армии (создаётся при записи). */
	private static Path armyDir(String armyId) {
		String safe = armyId == null ? "" : armyId.replaceAll("[^A-Za-z0-9_-]", "_");
		return dir == null || safe.isEmpty() ? null : dir.resolve(safe);
	}

	private static String key(String armyId, String name) {
		return armyId + "/" + name;
	}

	public static List<String> names(String armyId) {
		List<String> out = new ArrayList<>();
		Path ad = armyDir(armyId);
		if (ad == null || !Files.isDirectory(ad)) {
			return out;
		}
		try (Stream<Path> files = Files.list(ad)) {
			files.forEach(p -> {
				String n = p.getFileName().toString();
				if (!clean(n).isEmpty()) {
					out.add(n);
				}
			});
		} catch (IOException e) {
			EndermanSNull.LOGGER.warn("Could not list schematics", e);
		}
		java.util.Collections.sort(out);
		return out;
	}

	public static boolean exists(String armyId, String name) {
		String n = clean(name);
		Path ad = armyDir(armyId);
		return ad != null && !n.isEmpty() && Files.isRegularFile(ad.resolve(n));
	}

	/** Удаляет схему армии. */
	public static synchronized boolean delete(String armyId, String name) {
		String n = clean(name);
		Path ad = armyDir(armyId);
		if (ad == null || n.isEmpty()) {
			return false;
		}
		CACHE.remove(key(armyId, n));
		STAMPS.remove(key(armyId, n));
		try {
			return Files.deleteIfExists(ad.resolve(n));
		} catch (IOException e) {
			EndermanSNull.LOGGER.warn("Could not delete schematic {}", n, e);
			return false;
		}
	}

	/** Разобранная схема или null, если файла нет или он не читается. Кэшируется до изменения файла. */
	public static synchronized Schematic get(String armyId, String name) {
		String n = clean(name);
		Path ad = armyDir(armyId);
		if (ad == null || n.isEmpty()) {
			return null;
		}
		String k = key(armyId, n);
		Path file = ad.resolve(n);
		try {
			if (!Files.isRegularFile(file)) {
				return null;
			}
			long stamp = Files.getLastModifiedTime(file).toMillis();
			Schematic cached = CACHE.get(k);
			if (cached != null && STAMPS.getOrDefault(k, -1L) == stamp) {
				return cached;
			}
			Schematic parsed = Schematic.parse(Files.readAllBytes(file));
			CACHE.put(k, parsed);
			STAMPS.put(k, stamp);
			return parsed;
		} catch (Exception e) {
			EndermanSNull.LOGGER.warn("Could not read schematic {}: {}", n, e.toString());
			return null;
		}
	}

	/** Метка версии файла: меняется, когда файл перезаписан. */
	public static synchronized long stamp(String armyId, String name) {
		get(armyId, name);
		return STAMPS.getOrDefault(key(armyId, clean(name)), -1L);
	}

	/** Принимает кусок файла от игрока. Возвращает имя сохранённого файла, когда пришли все куски, иначе пустую строку. */
	public static synchronized String receive(String armyId, UUID player, String rawName, int index, int total, byte[] data) {
		String name = clean(rawName);
		long maxBytes = NullConfig.maxSchematicKb * 1024L;
		if (armyDir(armyId) == null || name.isEmpty() || total < 1 || index < 0 || index >= total || data.length > CHUNK
				|| (long) total * CHUNK > maxBytes + CHUNK) {
			UPLOADS.remove(player);
			return "";
		}
		Upload up = UPLOADS.get(player);
		if (index == 0 || up == null || !up.name.equals(name) || up.parts.length != total) {
			if (index != 0) {
				return "";
			}
			up = new Upload();
			up.name = name;
			up.parts = new byte[total][];
			UPLOADS.put(player, up);
		}
		if (up.parts[index] == null) {
			up.parts[index] = data;
			up.received++;
			up.bytes += data.length;
		}
		if (up.bytes > maxBytes) {
			UPLOADS.remove(player);
			return "";
		}
		if (up.received < total) {
			return "";
		}
		UPLOADS.remove(player);
		byte[] all = new byte[up.bytes];
		int pos = 0;
		for (byte[] part : up.parts) {
			System.arraycopy(part, 0, all, pos, part.length);
			pos += part.length;
		}
		try {
			Schematic.parse(all);
			Files.createDirectories(armyDir(armyId));
			Files.write(armyDir(armyId).resolve(name), all);
			CACHE.remove(key(armyId, name));
			STAMPS.remove(key(armyId, name));
			return name;
		} catch (Exception e) {
			EndermanSNull.LOGGER.warn("Rejected schematic {}: {}", name, e.toString());
			return "";
		}
	}
}
