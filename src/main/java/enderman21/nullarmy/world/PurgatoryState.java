package enderman21.nullarmy.world;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import enderman21.nullarmy.EndermanSNull;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Состояние Purgatory в мире (endermans-null-purgatory.json): жив ли JamatoP (пока он жив, стражи спавнятся, возродить его
 * можно командой) и положение структуры. Положение берётся из конфига и закрепляется в мире при первом включении Purgatory,
 * чтобы позднейшая правка конфига не рассинхронизировала уже сгенерированные чанки.
 */
public final class PurgatoryState {
	public static final class Rec {
		public boolean jamatoAlive = true;
		/** Закреплено ли положение (после этого значения ниже берутся отсюда, а не из конфига). */
		public boolean placed = false;
		public int originX;
		public int originZ;
		public int zoneRadius;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Rec data = new Rec();
	private static Path file;

	private PurgatoryState() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(PurgatoryState::load);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> save());
	}

	private static void load(MinecraftServer server) {
		file = server.getWorldPath(LevelResource.ROOT).resolve("endermans-null-purgatory.json");
		data = new Rec();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Rec loaded = GSON.fromJson(reader, Rec.class);
				if (loaded != null) {
					data = loaded;
				}
			} catch (Exception e) {
				EndermanSNull.LOGGER.error("Could not read purgatory state", e);
			}
		}
	}

	private static void save() {
		if (file == null) {
			return;
		}
		try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
			GSON.toJson(data, writer);
		} catch (IOException e) {
			EndermanSNull.LOGGER.error("Could not save purgatory state", e);
		}
	}

	/** Текущее положение: закреплённое в мире или (пока Purgatory ни разу не включали) значения из конфига. */
	static synchronized Rec placement() {
		if (!data.placed && enderman21.nullarmy.NullConfig.purgatoryEnabled) {
			data.originX = Math.floorDiv(enderman21.nullarmy.NullConfig.purgatoryX, 16) * 16;
			data.originZ = Math.floorDiv(enderman21.nullarmy.NullConfig.purgatoryZ, 16) * 16;
			data.zoneRadius = enderman21.nullarmy.NullConfig.purgatoryZoneRadius;
			data.placed = true;
			save();
			EndermanSNull.LOGGER.info("Purgatory placement locked: x={} z={} zoneRadius={}", data.originX, data.originZ, data.zoneRadius);
		}
		return data;
	}

	public static boolean jamatoAlive() {
		return data.jamatoAlive;
	}

	public static void setJamatoAlive(boolean alive) {
		data.jamatoAlive = alive;
		save();
	}
}
