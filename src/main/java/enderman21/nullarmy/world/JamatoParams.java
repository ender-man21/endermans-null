package enderman21.nullarmy.world;

/**
 * Все числа боя с JamatoP в одном месте (кроме тех, что вынесены в конфиг: здоровье, число стражей в волне, множитель
 * пауз пушки). Координаты кабинета, арены и стеклянного пола здесь не нужны: они берутся из раскладки схемы
 * ({@link PurgatoryData.Layout}).
 */
final class JamatoParams {
	private JamatoParams() {
	}

	// ---- фазы (доля здоровья босса) ----
	static final float PHASE_WAVE_1 = 0.75F;
	static final float PHASE_COMMANDERS = 0.5F;
	static final float PHASE_WAVE_2 = 0.25F;
	/** Имена командиров, приходящих на второй фазе. */
	static final String[] COMMANDER_NAMES = {"____X____", "____Y____"};

	// ---- «поп» тотема на второй фазе ----
	/** Здоровье босса после попа (доля максимума) и сколько тиков он неуязвим. */
	static final float POP_HEALTH = 0.6F;
	static final int POP_TICKS = 40;

	// ---- волны стражей ----
	/** Волна не добавляет стражей, если на арене их уже столько. */
	static final int GUARD_LIMIT = 8;
	/** Расстояние от босса до точки появления стража. */
	static final double WAVE_MIN_DIST = 8.0;
	static final double WAVE_MAX_DIST = 30.0;
	static final int SPAWN_ATTEMPTS = 100;

	// ---- иссушающая пушка ----
	/** Пауза между залпами по фазам (тики) и число целей: фоновая, но заметная угроза. */
	static final int[] BARRAGE_COOLDOWN = {160, 110, 70, 45};
	static final int[] BARRAGE_TARGETS = {1, 2, 2, 3};
	/** Пауза до первого залпа после начала боя. */
	static final int BARRAGE_FIRST_DELAY = 120;
	/** Игроки дальше этого расстояния от босса под залп не попадают. */
	static final double BARRAGE_RANGE = 45.0;
	/** Через сколько тиков после отметки падает удар, радиус урона, урон и длительность иссушения. */
	static final int STRIKE_TICKS = 30;
	static final double STRIKE_RADIUS = 3.5;
	static final float STRIKE_DAMAGE = 9.0F;
	static final int STRIKE_WITHER_TICKS = 100;

	// ---- вступление и падение на арену ----
	/** Игроки в этом радиусе от босса попадают в бой. */
	static final double JOIN_RADIUS = 14.0;
	/** Тики вступления: реплика, ломка пола. */
	static final int INTRO_LINE2_TICK = 60;
	static final int INTRO_BREAK_TICK = 110;
	/** Оглушение до ломки пола (тики, уровни замедления и прыжка). */
	static final int STUN_TICKS = 120;
	static final int STUN_SLOWNESS = 9;
	static final int STUN_JUMP = 128;
	/** Защита от урона падением на арену: максимум тиков и «минимум» до проверки земли. */
	static final int NOFALL_MAX_TICKS = 400;
	static final int NOFALL_GROUND_CHECK_TICKS = 10;

	// ---- области ----
	/** Бойцами считаются игроки в этом радиусе от центра арены и ближе этой высоты. */
	static final double FIGHT_RADIUS = 90.0;
	static final double FIGHT_HEIGHT = 140.0;
	/** Реплики босса слышны в этом радиусе. */
	static final double SAY_RADIUS = 120.0;
	/** Босс ищется в этом радиусе от кабинета; ensureBoss срабатывает, когда игрок ближе WATCH_RADIUS. */
	static final double BOSS_SEARCH_RADIUS = 160.0;
	static final double WATCH_RADIUS = 100.0;
	/** Допуск положения босса в кабинете: по горизонтали (радиус) и по вертикали. */
	static final double OFFICE_TOLERANCE_XZ = 6.0;
	static final double OFFICE_TOLERANCE_Y = 4.0;
	/** Стражи в этой области убираются при сбросе боя. */
	static final double CLEANUP_RADIUS = 100.0;
	/** Через сколько тиков без бойцов босс сбрасывается. */
	static final int EMPTY_TICKS_RESET = 200;
	/** Как часто (тики) проверяем, что босс в кабинете. */
	static final int ENSURE_INTERVAL = 40;
}
