package enderman21.nullarmy.world;

import enderman21.nullarmy.NullConfig;

/**
 * Где структура стоит в Нижнем мире и насколько велика зона вокруг неё. Единственный источник этих чисел: все остальные
 * размеры зоны выводятся из одного радиуса. Положение закрепляется в мире при первом включении Purgatory
 * (см. {@link PurgatoryState}); до этого показываются значения из конфига.
 */
public final class PurgatoryPlacement {
	private PurgatoryPlacement() {
	}

	/** Минимальный угол структуры (кратен 16). */
	public static int x0() {
		PurgatoryState.Rec r = PurgatoryState.placement();
		return r.placed ? r.originX : Math.floorDiv(NullConfig.purgatoryX, 16) * 16;
	}

	public static int z0() {
		PurgatoryState.Rec r = PurgatoryState.placement();
		return r.placed ? r.originZ : Math.floorDiv(NullConfig.purgatoryZ, 16) * 16;
	}

	/** Расстояние от схемы, на котором аномалия сходит на нет (блоки). */
	public static int zoneRadius() {
		PurgatoryState.Rec r = PurgatoryState.placement();
		return r.placed ? r.zoneRadius : NullConfig.purgatoryZoneRadius;
	}

	/** До какого расстояния от схемы аномалия действует на полную: шестая часть радиуса (при 1500 это 250). */
	public static int innerRadius() {
		return zoneRadius() / 6;
	}

	/** Запас вокруг схемы, в котором красится биом: около 1/16 радиуса, кратно чанку (при 1500 это 96). */
	public static int biomeMargin() {
		return Math.max(1, Math.round(zoneRadius() / 256.0F)) * 16;
	}

	/** Запас вокруг схемы, в котором убираются ванильные враждебные мобы: пятая часть радиуса (при 1500 это 300). */
	public static int mobMargin() {
		return zoneRadius() / 5;
	}
}
