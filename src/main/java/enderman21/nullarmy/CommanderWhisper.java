package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;

/**
 * Командир шепчет владельцу сведения в чат: много враждебных мобов рядом, чужие игроки поблизости, армия ранена.
 * У каждого вида свой переключатель во вкладке «Командир» и своя пауза, чтобы не засорять чат.
 */
public final class CommanderWhisper {
	private static final int INTERVAL = 40;
	/** Радиусы поиска, блоков. */
	private static final double ENEMY_RANGE = 32.0;
	private static final double PLAYER_RANGE = 64.0;
	/** Паузы между шёпотами одного вида, тиков. */
	private static final long ENEMY_PAUSE = 900L;
	private static final long PLAYER_PAUSE = 1200L;
	private static final long ARMY_PAUSE = 1200L;
	private static final long SELF_PAUSE = 600L;
	private static final int ENEMY_THRESHOLD = 5;
	private static final int HURT_THRESHOLD = 3;

	private static final Map<String, Long> LAST = new HashMap<>();

	private CommanderWhisper() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CommanderWhisper::tick);
	}

	private static boolean ready(ServerPlayer owner, String category, long now, long pause) {
		String key = owner.getUUID() + "|" + category;
		Long last = LAST.get(key);
		return last == null || now - last >= pause;
	}

	private static void mark(ServerPlayer owner, String category, long now) {
		LAST.put(owner.getUUID() + "|" + category, now);
	}

	private static void say(ServerPlayer owner, NullWarrior commander, String key, Object... args) {
		CommanderLog.send(owner, key, args);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % INTERVAL != 0) {
			return;
		}
		long now = server.getTickCount();
		for (ServerPlayer owner : server.getPlayerList().getPlayers()) {
			if (!owner.isAlive() || owner.isSpectator()) {
				continue;
			}
			String armyId = NullArmy.armyIdOf(NullArmy.firstTotem(owner));
			if (armyId.isEmpty() || !CommanderStore.isActive(armyId)) {
				continue;
			}
			NullWarrior commander = NullArmy.findCommander(server, owner);
			if (commander == null || !commander.isAlive()) {
				continue;
			}
			// Чужие игроки поблизости
			if (CommanderStore.option(armyId, CommanderStore.OPT_WHISPER_PLAYERS)) {
				for (ServerPlayer other : server.getPlayerList().getPlayers()) {
					if (other == owner || other.isSpectator() || other.level() != owner.level()
							|| other.distanceToSqr(owner) > PLAYER_RANGE * PLAYER_RANGE) {
						continue;
					}
					String cat = "player|" + other.getUUID();
					if (ready(owner, cat, now, PLAYER_PAUSE)) {
						mark(owner, cat, now);
						say(owner, commander, "whisper.endermans-null.player", other.getName(),
								(int) Math.sqrt(other.distanceToSqr(owner)), (int) other.getX(), (int) other.getZ());
					}
				}
			}
			// Много врагов рядом
			if (CommanderStore.option(armyId, CommanderStore.OPT_WHISPER_ENEMIES) && ready(owner, "enemies", now, ENEMY_PAUSE)) {
				List<LivingEntity> foes = owner.level().getEntitiesOfClass(LivingEntity.class,
						owner.getBoundingBox().inflate(ENEMY_RANGE),
						e -> e instanceof Enemy && e.isAlive() && !(e instanceof NullWarrior));
				if (foes.size() >= ENEMY_THRESHOLD) {
					mark(owner, "enemies", now);
					say(owner, commander, "whisper.endermans-null.enemies", foes.size());
				}
			}
			// Армия ранена или сам командир в беде
			if (CommanderStore.option(armyId, CommanderStore.OPT_WHISPER_ARMY)) {
				if (commander.getHealth() < commander.getMaxHealth() * 0.3F && ready(owner, "self", now, SELF_PAUSE)) {
					mark(owner, "self", now);
					say(owner, commander, "whisper.endermans-null.self_hurt");
				}
				if (ready(owner, "army", now, ARMY_PAUSE)) {
					int hurt = 0;
					for (NullWarrior w : NullArmy.warriorsOf(server, owner.getUUID())) {
						if (!w.isCommander() && w.getHealth() < w.getMaxHealth() * 0.3F) {
							hurt++;
						}
					}
					if (hurt >= HURT_THRESHOLD) {
						mark(owner, "army", now);
						say(owner, commander, "whisper.endermans-null.army_hurt", hurt);
					}
				}
			}
		}
	}
}
