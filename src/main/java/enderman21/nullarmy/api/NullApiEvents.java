package enderman21.nullarmy.api;

import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;

/**
 * События Enderman's Null для других модов (сервер, основной поток). EXPERIMENTAL.
 * Подписка: {@code NullApiEvents.WARRIOR_DIED.register((armyId, id) -> ...)}.
 */
public final class NullApiEvents {
	/** Воин армии погиб (стазис, спасающий воина, смертью не считается). */
	public static final Event<WarriorDied> WARRIOR_DIED = EventFactory.createArrayBacked(WarriorDied.class,
			listeners -> (armyId, warrior) -> {
				for (WarriorDied l : listeners) {
					l.onDied(armyId, warrior);
				}
			});
	/** Армия восстала (Командир забрал Тотем или Тотем потерян). */
	public static final Event<ArmyRebelled> ARMY_REBELLED = EventFactory.createArrayBacked(ArmyRebelled.class,
			listeners -> armyId -> {
				for (ArmyRebelled l : listeners) {
					l.onRebelled(armyId);
				}
			});

	private NullApiEvents() {
	}

	@FunctionalInterface
	public interface WarriorDied {
		void onDied(String armyId, UUID warrior);
	}

	@FunctionalInterface
	public interface ArmyRebelled {
		void onRebelled(String armyId);
	}
}
