package enderman21.nullarmy.client;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;

/** Состояние командира для меню знамени и подсветка врагов, которую включает разведка командира. */
public final class ClientCommanderState {
	public static boolean exists = false;
	public static int mode = 0;
	/** Первый призыв оплачен: дальше призыв бесплатный. */
	public static boolean paid = false;
	/** Настройки командира битовой маской (0 сопровождение, 1-3 шёпот про врагов, чужаков, армию). */
	public static int options = 0b1111;
	/** 0 нет командира, 1 рядом, 2 в незагруженном чанке. */
	public static int status = 0;
	public static int health = -1;
	public static int distance = -1;
	/** Строки терминала командира (последние 40). */
	public static final java.util.List<String> log = new java.util.ArrayList<>();

	public static void addLog(String line) {
		log.add(line);
		while (log.size() > 40) {
			log.remove(0);
		}
	}

	/** Индекс поведения командира (0 pacifist, 1 passive, 2 aggressive, 3 raid) из маски настроек. */
	public static int behavior() {
		return (options >> 4) & 3;
	}

	/** Бит настройки в маске: опции 0-3 в битах 0-3 (4-5 поведение, 6 арбалеты), «шёпот в чат» (4) в бите 7. */
	public static int optionBit(int i) {
		return i == 4 ? 7 : i;
	}

	public static boolean option(int i) {
		return (options & (1 << optionBit(i))) != 0;
	}

	/** Сущности, подсвеченные разведкой (id на клиенте); список приходит только владельцу. */
	private static volatile Set<Integer> glowing = new HashSet<>();

	private ClientCommanderState() {
	}

	public static void setSurvey(List<Integer> ids) {
		glowing = new HashSet<>(ids);
	}

	public static boolean hasGlowing() {
		return !glowing.isEmpty();
	}

	public static boolean isGlowing(int id) {
		return glowing.contains(id);
	}

	/** Каждый тик: при выходе из мира сбрасываем подсветку (саму подсветку рисует EntityGlowMixin). */
	public static void tickGlow(Minecraft mc) {
		if (mc.level == null && !glowing.isEmpty()) {
			glowing = new HashSet<>();
		}
	}
}
