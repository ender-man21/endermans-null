package enderman21.nullarmy;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Настройки мода: config/endermans-null.json (создаётся при первом запуске).
 * Правятся в файле (потом /null config reload) или командой /null config <имя> <значение>;
 * изменения действуют сразу, остальной код читает поля в момент использования.
 */
public final class NullConfig {
	/** Максимум обычных воинов в одной армии (командир не считается). */
	public static int maxArmy = 20;
	/** Цена призыва одного воина (нулл-поинты). */
	public static int pointsWarrior = 3;
	public static int pointsGeneral = 10;
	/** Шанс (в процентах) выпасть каждой вещи воина при смерти; 0 ничего не выпадает. */
	public static int gearDropPercent = 0;
	/** Wraith с луком ставят TNT-вагонетки. */
	/** Дублировать сообщения командира в чат (по умолчанию только в терминал). */
	/** Воины Нулл бьют критами мечом и топором (прыжок перед ударом, +50% урона). */
	public static boolean critHits = true;
	public static boolean commanderChatWhispers = false;
	/** Воины носят дроп с земли в Сундук Нулла. */
	public static boolean lootHauling = true;
	/** Как далеко от Сундука Нулла (блоки) воины ещё носят дроп. */
	public static int haulRange = 48;
	/** Группы могут работать (рубка и шахта в рабочей зоне). */
	public static boolean groupWork = true;
	/** Максимальный радиус дополнительного хранилища вокруг Сундука Нулла. */
	public static int storageMaxRadius = 16;
	/** Как далеко от поста стройки воин может стоять и всё равно строить (блоков). */
	public static int maxUnitBuildingRange = 96;
	/** Сколько тиков воин тратит на один блок постройки. */
	public static int buildIntervalTicks = 6;
	/** Максимальный объём схемы (ширина * высота * длина). */
	public static int maxSchematicVolume = 2000000;
	/** Максимальный размер загружаемого файла схемы, КБ. */
	public static int maxSchematicKb = 4096;
	/** Максимальный радиус рабочей зоны. */
	public static int workMaxRadius = 32;
	/** Время роста посаженного воинами саженца до дерева (с небольшим случайным разбросом). */
	public static int treeGrowSeconds = 45;
	/** Откуда прилетает призванный командир (блоков), 0 = появляется рядом. */
	public static int commanderArrivalDistance = 64;
	public static boolean wraithTntCarts = true;
	/** Взрыв вагонетки ломает блоки (по умолчанию нет). */
	public static boolean wraithTntBlockDamage = false;
	/** Цена первого призыва командира (нулл-поинты); повторное включение бесплатно. */
	public static int pointsCommander = 20;
	/** Цена тотема-стазиса для воина (нулл-поинты). */
	public static int pointsStasis = 5;
	/** Максимум нулл-поинтов в одном тотеме. */
	public static int pointsCap = 100;
	/** Каждый N-й воин армии призывается генералом. */
	public static int generalEvery = 10;
	/** Максимальная дальность точки в режиме «За курсором» (блоки). */
	public static double cursorRange = 100.0;
	/** Перезарядка «Позвать Нулл» (секунды). */
	public static int callCooldownSeconds = 30;
	/** Разброс зова: радиус вокруг точки зова, в блоках, куда падают воины. */
	public static double callSpread = 10.0;
	/** В поведении «Налёт» воины нападают и на игроков (кроме владельца и своих). */
	public static boolean raidAttacksPlayers = false;
	/** Сообщение в чат о смерти воина Null (с именем и причиной, как у игроков). */
	public static boolean deathMessages = true;
	/** Звук Wither при смерти воина Null (слышно всем в измерении, как смерти игроков на Unstable SMP). */
	public static boolean deathSound = true;
	/** Восставшая армия (командир забрал тотем) нападает на игроков. */
	public static boolean rebelsAttackPlayers = true;
	/** Сколько секунд выброшенный тотем должен пролежать, прежде чем командир побежит его подбирать. */
	public static double fetchTotemDelaySeconds = 5.0;
	/** Радиус, в котором воины сами ищут цели (Агрессивное и Налёт), блоки. */
	public static double targetSearchRange = 16.0;
	/** Orbital Wither Cannon (вкладка Weapons): включена ли пушка на сервере. */
	public static boolean cannonEnabled = true;
	/** За сколько секунд пушка перезаряжается после выстрела (нужно рядом с базой). */
	public static double cannonRechargeSeconds = 180.0;
	/** Заряд пушки копится только когда игрок рядом с базой армии (поставленным Сундуком Нулла). */
	public static boolean cannonRechargeNeedsBase = true;
	/** Радиус «рядом с базой» для зарядки пушки (блоки). */
	public static double cannonBaseRadius = 64.0;
	/** Максимальное расстояние до цели в ручном режиме (координаты), блоки; 0 без ограничения. */
	public static double cannonManualRange = 0.0;
	/** Высота точки, из которой вылетают черепа, над целью (блоки). */
	public static int cannonHeight = 70;
	/** Дальность выбора цели взглядом (блоки). */
	public static double cannonRange = 256.0;
	/** Minecart bombing (вкладка Weapons): включена ли бомбардировка на сервере. */
	public static boolean bombEnabled = true;
	/** За сколько секунд бомбардировка перезаряжается после залпа (рядом с базой, как пушка). */
	public static double bombRechargeSeconds = 240.0;
	/** Сколько порталов открывается вокруг цели. */
	public static int bombPortals = 16;
	/** Сколько вагонеток с TNT выкатывается из каждого портала. */
	public static int bombCartsPerPortal = 8;
	/** Пауза между вагонетками одного портала, тики (40 = 2 секунды). */
	public static int bombCartInterval = 40;
	/** Пауза между открытиями порталов, тики. */
	public static int bombPortalInterval = 12;
	/** Радиус кольца порталов вокруг цели, блоки. */
	public static double bombRadius = 48.0;
	/** Высота порталов над целью, блоки. */
	public static int bombHeight = 45;
	/** API для других модов (пакет api): включён ли. */
	public static boolean apiEnabled = true;
	/** Сколько приказов через API в секунду разрешено на одну армию. */
	public static int apiOrdersPerSecond = 20;
	/** Радиус общего агро: в нём свободные воины армии подтягиваются на помощь соседям и владельцу, блоки. */
	public static double assistRange = 24.0;
	/** Командир в режиме Protect принимает смертельный удар за владельца, если ближе этого расстояния (блоки). */
	public static double protectRange = 32.0;
	/** Дальность подсветки врагов в режиме Survey (блоки). */
	public static double surveyRange = 48.0;
	/** Как далеко от владельца может уходить командир в режиме Survey (блоки). */
	public static double surveyRoamRadius = 40.0;
	/** Радиус круга воздушной разведки над владельцем. */
	public static double surveyAirRadius = 16.0;
	/** Дальше этого расстояния от владельца воздушный разведчик не улетает (дополнительно ограничено прорисовкой сервера). */
	public static double surveyAirLeash = 60.0;
	/** Командир в режиме Survey неуязвим (по умолчанию нет: невидимого командира можно убить). */
	public static boolean surveyInvulnerable = false;
	/** Если рядом с целью не меньше стольких врагов (цель включительно), командир в Lead бьёт булавой и подлетает непрерывно. */
	public static int comboMinFoes = 3;
	/** Перезарядка блинк-удара командира (секунды). */
	public static double smashCooldownSeconds = 8.0;
	/** Генерировать структуру Purgatory в Нижнем мире (действует только на ещё не созданные чанки). */
	public static boolean purgatoryEnabled = true;
	/** Убирать ванильных враждебных мобов в области Purgatory (до появления своего биома). */
	public static boolean purgatoryNoVanillaMobs = true;
	/** Где стоит структура Purgatory в Нижнем мире (X и Z её угла, округляются вниз до кратного 16). Закрепляется в мире при первом включении. */
	public static int purgatoryX = 9728;
	public static int purgatoryZ = 9712;
	/** Размер аномальной зоны вокруг структуры (блоки); от него считаются внутренний радиус, запас биома и зона очистки мобов. Закрепляется в мире. */
	public static int purgatoryZoneRadius = 1500;
	/** Сколько стражей приходит с каждой волной JamatoP. */
	public static int jamatoWaveSize = 4;
	/** Множитель пауз между залпами пушки JamatoP: больше 1 реже, меньше 1 чаще. */
	public static double jamatoBarrageScale = 1.0;
	/** Здоровье JamatoP. */
	public static double bossHealth = 400.0;
	/** Сколько стражей Purgatory одновременно возле одного игрока. */
	public static int guardCap = 10;
	/** Как часто (секунд) пробуем спавнить стража возле игрока. */
	public static double guardSpawnSeconds = 4.0;

	/** Одна настройка: имя, допустимый диапазон и доступ к значению (нужна для команды /null config). */
	public static final class Option {
		public final String name;
		public final String kind;
		private final double min;
		private final double max;
		private final Supplier<Object> getter;
		private final Consumer<Object> setter;

		private Option(String name, String kind, double min, double max, Supplier<Object> getter, Consumer<Object> setter) {
			this.name = name;
			this.kind = kind;
			this.min = min;
			this.max = max;
			this.getter = getter;
			this.setter = setter;
		}

		public String valueText() {
			return String.valueOf(getter.get());
		}

		/** Допустимые значения в виде текста для подсказки. */
		public String expected() {
			return kind.equals("boolean") ? "true/false" : kind + " " + trim(min) + ".." + trim(max);
		}

		/** Задаёт значение из текста: true, если принято, false, если не число или вне диапазона. */
		public boolean set(String text) {
			try {
				switch (kind) {
					case "boolean" -> {
						if (!text.equalsIgnoreCase("true") && !text.equalsIgnoreCase("false")) {
							return false;
						}
						setter.accept(Boolean.parseBoolean(text));
					}
					case "int" -> {
						int v = Integer.parseInt(text);
						if (v < min || v > max) {
							return false;
						}
						setter.accept(v);
					}
					default -> {
						double v = Double.parseDouble(text);
						if (Double.isNaN(v) || v < min || v > max) {
							return false;
						}
						setter.accept(v);
					}
				}
				return true;
			} catch (NumberFormatException e) {
				return false;
			}
		}

		private static String trim(double d) {
			return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
		}
	}

	private static final List<Option> OPTIONS = new ArrayList<>();

	static {
		opt("maxArmy", "int", 1, 200, () -> maxArmy, v -> maxArmy = (Integer) v);
		opt("pointsWarrior", "int", 0, 1000, () -> pointsWarrior, v -> pointsWarrior = (Integer) v);
		opt("pointsGeneral", "int", 0, 1000, () -> pointsGeneral, v -> pointsGeneral = (Integer) v);
		opt("gearDropPercent", "int", 0, 100, () -> gearDropPercent, v -> gearDropPercent = (Integer) v);
		opt("pointsCommander", "int", 0, 1000, () -> pointsCommander, v -> pointsCommander = (Integer) v);
		opt("pointsStasis", "int", 0, 1000, () -> pointsStasis, v -> pointsStasis = (Integer) v);
		opt("pointsCap", "int", 1, 100000, () -> pointsCap, v -> pointsCap = (Integer) v);
		opt("generalEvery", "int", 1, 1000, () -> generalEvery, v -> generalEvery = (Integer) v);
		opt("cursorRange", "double", 10, 256, () -> cursorRange, v -> cursorRange = (Double) v);
		opt("callSpread", "double", 2, 40, () -> callSpread, v -> callSpread = (Double) v);
		opt("callCooldownSeconds", "int", 0, 3600, () -> callCooldownSeconds, v -> callCooldownSeconds = (Integer) v);
		opt("raidAttacksPlayers", "boolean", 0, 0, () -> raidAttacksPlayers, v -> raidAttacksPlayers = (Boolean) v);
		opt("deathMessages", "boolean", 0, 0, () -> deathMessages, v -> deathMessages = (Boolean) v);
		opt("deathSound", "boolean", 0, 0, () -> deathSound, v -> deathSound = (Boolean) v);
		opt("commanderArrivalDistance", "int", 0, 200, () -> commanderArrivalDistance, v -> commanderArrivalDistance = (Integer) v);
		opt("critHits", "boolean", 0, 0, () -> critHits, v -> critHits = (Boolean) v);
		opt("lootHauling", "boolean", 0, 0, () -> lootHauling, v -> lootHauling = (Boolean) v);
		opt("haulRange", "int", 8, 256, () -> haulRange, v -> haulRange = (Integer) v);
		opt("groupWork", "boolean", 0, 0, () -> groupWork, v -> groupWork = (Boolean) v);
		opt("storageMaxRadius", "int", 0, 32, () -> storageMaxRadius, v -> storageMaxRadius = (Integer) v);
		opt("workMaxRadius", "int", 8, 64, () -> workMaxRadius, v -> workMaxRadius = (Integer) v);
		opt("maxUnitBuildingRange", "int", 16, 512, () -> maxUnitBuildingRange, v -> maxUnitBuildingRange = (Integer) v);
		opt("buildIntervalTicks", "int", 1, 40, () -> buildIntervalTicks, v -> buildIntervalTicks = (Integer) v);
		opt("maxSchematicVolume", "int", 1000, 20000000, () -> maxSchematicVolume, v -> maxSchematicVolume = (Integer) v);
		opt("maxSchematicKb", "int", 64, 32768, () -> maxSchematicKb, v -> maxSchematicKb = (Integer) v);
		opt("treeGrowSeconds", "int", 5, 600, () -> treeGrowSeconds, v -> treeGrowSeconds = (Integer) v);
		opt("commanderChatWhispers", "boolean", 0, 0, () -> commanderChatWhispers, v -> commanderChatWhispers = (Boolean) v);
		opt("wraithTntCarts", "boolean", 0, 0, () -> wraithTntCarts, v -> wraithTntCarts = (Boolean) v);
		opt("wraithTntBlockDamage", "boolean", 0, 0, () -> wraithTntBlockDamage, v -> wraithTntBlockDamage = (Boolean) v);
		opt("rebelsAttackPlayers", "boolean", 0, 0, () -> rebelsAttackPlayers, v -> rebelsAttackPlayers = (Boolean) v);
		opt("fetchTotemDelaySeconds", "double", 0, 600, () -> fetchTotemDelaySeconds, v -> fetchTotemDelaySeconds = (Double) v);
		opt("targetSearchRange", "double", 4, 64, () -> targetSearchRange, v -> targetSearchRange = (Double) v);
		opt("cannonEnabled", "boolean", 0, 0, () -> cannonEnabled, v -> cannonEnabled = (Boolean) v);
		opt("cannonRechargeNeedsBase", "boolean", 0, 0, () -> cannonRechargeNeedsBase, v -> cannonRechargeNeedsBase = (Boolean) v);
		opt("cannonBaseRadius", "double", 8, 512, () -> cannonBaseRadius, v -> cannonBaseRadius = (Double) v);
		opt("cannonManualRange", "double", 0, 100000, () -> cannonManualRange, v -> cannonManualRange = (Double) v);
		opt("cannonRechargeSeconds", "double", 5, 3600, () -> cannonRechargeSeconds, v -> cannonRechargeSeconds = (Double) v);
		opt("cannonHeight", "int", 20, 250, () -> cannonHeight, v -> cannonHeight = (Integer) v);
		opt("cannonRange", "double", 16, 512, () -> cannonRange, v -> cannonRange = (Double) v);
		opt("bombEnabled", "boolean", 0, 0, () -> bombEnabled, v -> bombEnabled = (Boolean) v);
		opt("bombRechargeSeconds", "double", 5, 3600, () -> bombRechargeSeconds, v -> bombRechargeSeconds = (Double) v);
		opt("bombPortals", "int", 1, 30, () -> bombPortals, v -> bombPortals = (Integer) v);
		opt("bombCartsPerPortal", "int", 1, 40, () -> bombCartsPerPortal, v -> bombCartsPerPortal = (Integer) v);
		opt("bombCartInterval", "int", 2, 100, () -> bombCartInterval, v -> bombCartInterval = (Integer) v);
		opt("bombPortalInterval", "int", 2, 200, () -> bombPortalInterval, v -> bombPortalInterval = (Integer) v);
		opt("bombRadius", "double", 8, 96, () -> bombRadius, v -> bombRadius = (Double) v);
		opt("bombHeight", "int", 15, 150, () -> bombHeight, v -> bombHeight = (Integer) v);
		opt("apiEnabled", "boolean", 0, 0, () -> apiEnabled, v -> apiEnabled = (Boolean) v);
		opt("apiOrdersPerSecond", "int", 1, 200, () -> apiOrdersPerSecond, v -> apiOrdersPerSecond = (Integer) v);
		opt("assistRange", "double", 4, 64, () -> assistRange, v -> assistRange = (Double) v);
		opt("protectRange", "double", 4, 128, () -> protectRange, v -> protectRange = (Double) v);
		opt("surveyRange", "double", 8, 128, () -> surveyRange, v -> surveyRange = (Double) v);
		opt("surveyRoamRadius", "double", 8, 128, () -> surveyRoamRadius, v -> surveyRoamRadius = (Double) v);
		opt("surveyAirRadius", "double", 6, 64, () -> surveyAirRadius, v -> surveyAirRadius = (Double) v);
		opt("surveyAirLeash", "double", 20, 200, () -> surveyAirLeash, v -> surveyAirLeash = (Double) v);
		opt("surveyInvulnerable", "boolean", 0, 0, () -> surveyInvulnerable, v -> surveyInvulnerable = (Boolean) v);
		opt("comboMinFoes", "int", 1, 20, () -> comboMinFoes, v -> comboMinFoes = (Integer) v);
		opt("smashCooldownSeconds", "double", 0.5, 300, () -> smashCooldownSeconds, v -> smashCooldownSeconds = (Double) v);
		opt("purgatoryNoVanillaMobs", "boolean", 0, 0, () -> purgatoryNoVanillaMobs, v -> purgatoryNoVanillaMobs = (Boolean) v);
		opt("bossHealth", "double", 20, 5000, () -> bossHealth, v -> bossHealth = (Double) v);
		opt("guardCap", "int", 0, 64, () -> guardCap, v -> guardCap = (Integer) v);
		opt("guardSpawnSeconds", "double", 0.5, 120, () -> guardSpawnSeconds, v -> guardSpawnSeconds = (Double) v);
		opt("purgatoryX", "int", -29000000, 29000000, () -> purgatoryX, v -> purgatoryX = (Integer) v);
		opt("purgatoryZ", "int", -29000000, 29000000, () -> purgatoryZ, v -> purgatoryZ = (Integer) v);
		opt("purgatoryZoneRadius", "int", 300, 6000, () -> purgatoryZoneRadius, v -> purgatoryZoneRadius = (Integer) v);
		opt("jamatoWaveSize", "int", 0, 16, () -> jamatoWaveSize, v -> jamatoWaveSize = (Integer) v);
		opt("jamatoBarrageScale", "double", 0.25, 4, () -> jamatoBarrageScale, v -> jamatoBarrageScale = (Double) v);
		opt("purgatoryEnabled", "boolean", 0, 0, () -> purgatoryEnabled, v -> purgatoryEnabled = (Boolean) v);
		reload();
	}

	private NullConfig() {
	}

	private static void opt(String name, String kind, double min, double max, Supplier<Object> getter, Consumer<Object> setter) {
		OPTIONS.add(new Option(name, kind, min, max, getter, setter));
	}

	public static List<Option> options() {
		return OPTIONS;
	}

	public static Option find(String name) {
		for (Option o : OPTIONS) {
			if (o.name.equalsIgnoreCase(name)) {
				return o;
			}
		}
		return null;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("endermans-null.json");
	}

	/** Читает файл (если он есть), значения вне диапазона пропускает, и перезаписывает файл полным набором настроек. */
	public static void reload() {
		Path file = file();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				JsonElement root = JsonParser.parseReader(reader);
				if (root != null && root.isJsonObject()) {
					JsonObject obj = root.getAsJsonObject();
					for (Option o : OPTIONS) {
						JsonElement el = obj.get(o.name);
						if (el != null && el.isJsonPrimitive() && !o.set(el.getAsString())) {
							EndermanSNull.LOGGER.warn("Config: bad value for {} ({}), expected {}", o.name, el, o.expected());
						}
					}
				}
			} catch (Exception e) {
				EndermanSNull.LOGGER.error("Could not read config, keeping current values", e);
			}
		}
		save();
	}

	public static void save() {
		JsonObject obj = new JsonObject();
		for (Option o : OPTIONS) {
			Object v = o.getter.get();
			if (v instanceof Boolean b) {
				obj.addProperty(o.name, b);
			} else if (v instanceof Number n) {
				obj.addProperty(o.name, n);
			}
		}
		try (Writer writer = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
			new GsonBuilder().setPrettyPrinting().create().toJson(obj, writer);
		} catch (IOException e) {
			EndermanSNull.LOGGER.error("Could not write config", e);
		}
	}
}
