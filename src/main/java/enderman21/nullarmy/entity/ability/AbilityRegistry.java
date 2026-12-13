package enderman21.nullarmy.entity.ability;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Реестр способностей: единое место, где перечислены все. Чтобы добавить новую, достаточно написать класс Ability
 * и одну строку register(...) ниже; воины (солдаты, генералы, командир, стражи, Jamato) сами выберут её, если usable().
 */
public final class AbilityRegistry {
	private static final Map<String, Function<NullWarrior, Ability>> FACTORIES = new LinkedHashMap<>();

	static {
		register("commander_blink_smash", CommanderBlinkSmash::new);
		register("boss_wind_combo", BossWindCombo::new);
		register("commander_elytra_mace", CommanderElytraMace::new);
		register("buff_splash", BuffSplash::new);
		register("pearl_dash", PearlDash::new);
		register("riptide_lunge", RiptideLunge::new);
		register("water_escape", WaterEscape::new);
		register("riptide_mace_dive", RiptideMaceDive::new);
		register("tnt_cart_strike", TntCartStrike::new);
		register("firework_crossbow", FireworkCrossbow::new);
		register("shield_guard", ShieldGuard::new);
		register("shield_break_axe", ShieldBreakAxe::new);
	}

	private AbilityRegistry() {
	}

	public static void register(String id, Function<NullWarrior, Ability> factory) {
		FACTORIES.put(id, factory);
	}

	/** Свежий набор способностей для воина (по экземпляру каждой зарегистрированной). */
	public static List<Ability> create(NullWarrior warrior) {
		List<Ability> list = new ArrayList<>();
		for (Function<NullWarrior, Ability> factory : FACTORIES.values()) {
			list.add(factory.apply(warrior));
		}
		return list;
	}
}
