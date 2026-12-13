package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/**
 * Список всех загруженных воинов, который ведётся по событиям загрузки и выгрузки сущностей.
 * Заменяет полный обход всех сущностей мира в каждом запросе (раньше такой обход делали десятки мест).
 */
public final class WarriorIndex {
	private static final Set<NullWarrior> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());

	private WarriorIndex() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof NullWarrior w) {
				LOADED.add(w);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof NullWarrior w) {
				LOADED.remove(w);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LOADED.clear());
	}

	/** Копия списка живых воинов (можно безопасно менять мир, пока идёшь по ней). */
	public static List<NullWarrior> all() {
		List<NullWarrior> out = new ArrayList<>(LOADED.size());
		for (NullWarrior w : LOADED) {
			if (w.isAlive() && !w.isRemoved()) {
				out.add(w);
			}
		}
		return out;
	}
}
