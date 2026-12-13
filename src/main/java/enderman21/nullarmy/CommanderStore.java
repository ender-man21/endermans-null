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
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Командир как отдельная от армии сущность: хранится по id тотема (армии).
 * paid: первый призыв оплачен (15 уровней), дальше включение и выключение бесплатны; со смертью оплата сгорает.
 * active: UUID включённого командира; командир, чей UUID не совпал (отозванный в незагруженном чанке), исчезает при загрузке.
 */
public final class CommanderStore {
	public static final class Rec {
		public boolean paid;
		public String active;
		public int mode;
		/** Армия восстала: командир забрал тотем, воины никому не подчиняются. */
		public boolean rebel;
		/** Настройки вкладки «Командир»: сопровождение в полёте и три вида шёпота. По умолчанию всё включено. */
		public boolean escort = true;
		public boolean whisperEnemies = true;
		public boolean whisperPlayers = true;
		public boolean whisperArmy = true;
		/** Дублировать шёпот командира в чат как ванильный whisper (по умолчанию выключено). */
		public boolean whisperChat = false;
		/** Последнее известное здоровье командира (-1 нет): при новом призыве он возвращается с ним, а не с полным. */
		public float health = -1.0F;
		/** Поведение командира: индекс в NullWarrior.COMMANDER_BEHAVIORS (по умолчанию 2 = aggressive). */
		public int behavior = 2;
		/** Генералы стреляют чёрными фейерверками из арбалетов (переключатель в Misc). */
		public boolean generalCrossbow = false;
	}

	public static final int OPT_ESCORT = 0;
	public static final int OPT_WHISPER_ENEMIES = 1;
	public static final int OPT_WHISPER_PLAYERS = 2;
	public static final int OPT_WHISPER_ARMY = 3;
	public static final int OPT_WHISPER_CHAT = 4;
	public static final int OPTION_COUNT = 5;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final java.lang.reflect.Type TYPE = new TypeToken<Map<String, Rec>>() {
	}.getType();

	private static Map<String, Rec> data = new HashMap<>();
	private static Path file;

	private CommanderStore() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(CommanderStore::load);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> save());
	}

	private static void load(MinecraftServer server) {
		file = server.getWorldPath(LevelResource.ROOT).resolve("endermans-null-commanders.json");
		data = new HashMap<>();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Map<String, Rec> loaded = GSON.fromJson(reader, TYPE);
				if (loaded != null) {
					data = loaded;
				}
			} catch (Exception e) {
				EndermanSNull.LOGGER.error("Could not read commander store", e);
			}
		}
	}

	private static void save() {
		if (file == null) {
			return;
		}
		try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
			GSON.toJson(data, TYPE, writer);
		} catch (IOException e) {
			EndermanSNull.LOGGER.error("Could not save commander store", e);
		}
	}

	public static Rec get(String armyId) {
		return data.get(armyId);
	}

	private static Rec rec(String armyId) {
		return data.computeIfAbsent(armyId, k -> new Rec());
	}

	/** Первый призыв уже оплачен? Для старых миров (записи нет, командир уже был) считаем оплаченным. */
	public static boolean isPaid(String armyId) {
		Rec r = data.get(armyId);
		return r != null ? r.paid : ArmyRegistry.commanderCount(armyId) > 0;
	}

	/** Командир включён (в мире или в незагруженном чанке). */
	public static boolean isActive(String armyId) {
		Rec r = data.get(armyId);
		return r != null ? r.active != null : ArmyRegistry.commanderCount(armyId) > 0;
	}

	/** Этому ли командиру разрешено существовать (старые миры без записи разрешают). */
	public static boolean allowed(String armyId, UUID uuid) {
		Rec r = data.get(armyId);
		return r == null || uuid.toString().equals(r.active);
	}

	public static boolean isRebel(String armyId) {
		Rec r = data.get(armyId);
		return r != null && r.rebel;
	}

	public static void setRebel(String armyId, boolean rebel) {
		rec(armyId).rebel = rebel;
		save();
	}

	public static int mode(String armyId) {
		Rec r = data.get(armyId);
		return r == null ? 0 : r.mode;
	}

	public static void activate(String armyId, UUID uuid) {
		Rec r = rec(armyId);
		r.paid = true;
		r.active = uuid.toString();
		save();
	}

	public static void deactivate(String armyId) {
		Rec r = rec(armyId);
		r.active = null;
		save();
	}

	public static boolean option(String armyId, int option) {
		Rec r = data.get(armyId);
		if (r == null) {
			return option != OPT_WHISPER_CHAT;
		}
		return switch (option) {
			case OPT_ESCORT -> r.escort;
			case OPT_WHISPER_ENEMIES -> r.whisperEnemies;
			case OPT_WHISPER_PLAYERS -> r.whisperPlayers;
			case OPT_WHISPER_ARMY -> r.whisperArmy;
			case OPT_WHISPER_CHAT -> r.whisperChat;
			default -> false;
		};
	}

	public static void setOption(String armyId, int option, boolean value) {
		Rec r = rec(armyId);
		switch (option) {
			case OPT_ESCORT -> r.escort = value;
			case OPT_WHISPER_ENEMIES -> r.whisperEnemies = value;
			case OPT_WHISPER_PLAYERS -> r.whisperPlayers = value;
			case OPT_WHISPER_ARMY -> r.whisperArmy = value;
			case OPT_WHISPER_CHAT -> r.whisperChat = value;
			default -> {
				return;
			}
		}
		save();
	}

	/** Все настройки битовой маской (бит i = опция i). */
	public static int optionMask(String armyId) {
		int mask = 0;
		for (int i = 0; i < OPTION_COUNT; i++) {
			if (option(armyId, i)) {
				// «шёпот в чат» живёт в бите 7: биты 4-5 заняты поведением, бит 6 арбалетами
				mask |= 1 << (i == OPT_WHISPER_CHAT ? 7 : i);
			}
		}
		return mask | (behaviorIndex(armyId) << 4) | (generalCrossbow(armyId) ? 64 : 0);
	}

	public static boolean generalCrossbow(String armyId) {
		Rec r = data.get(armyId);
		return r != null && r.generalCrossbow;
	}

	public static void setGeneralCrossbow(String armyId, boolean on) {
		rec(armyId).generalCrossbow = on;
		save();
	}

	public static int behaviorIndex(String armyId) {
		Rec r = data.get(armyId);
		return r == null ? 2 : Math.max(0, Math.min(3, r.behavior));
	}

	public static void setBehaviorIndex(String armyId, int index) {
		rec(armyId).behavior = Math.max(0, Math.min(3, index));
		save();
	}

	public static void rememberHealth(String armyId, float health) {
		Rec r = data.get(armyId);
		if (r != null && r.active != null) {
			r.health = health;
		}
	}

	public static float savedHealth(String armyId) {
		Rec r = data.get(armyId);
		return r == null ? -1.0F : r.health;
	}

	public static void setMode(String armyId, int mode) {
		rec(armyId).mode = mode;
		save();
	}

	/** Командир погиб: оплата сгорает, следующий призыв снова стоит уровни. */
	public static void onDeath(String armyId, UUID uuid) {
		Rec r = data.get(armyId);
		if (r != null && uuid.toString().equals(r.active)) {
			r.active = null;
			r.paid = false;
			r.health = -1.0F;
			save();
		}
	}
}
