package enderman21.nullarmy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import enderman21.nullarmy.network.CannonStatePayload;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Orbital Wither Cannon (раздел Weapons). Один выстрел воспроизводит залп датапака wither_nuke: 1296 синих черепов Визера
 * (144 пары горизонтальной скорости × 9 вертикальных слоёв) появляются в одной точке на cannonHeight блоков над целью
 * с теми же векторами Motion, что в датапаке, и падают воронкой. Выстрел тратит весь заряд; заряд копится сам, но только
 * рядом с базой (Сундук Нулла). Работает во всех измерениях, бьёт всех и всё.
 */
public final class WitherCannon {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** {motionX, motionY слоя 0, motionZ}; слой k имеет motionY - 1.2*k (9 слоёв). Значения взяты из датапака. */
	private static final double[][] PATTERN = {
			{-1.6500, -1.7334, -1.6500},
			{-1.3500, -1.6528, -1.6500},
			{-1.0500, -1.5823, -1.6500},
			{-0.7500, -1.525, -1.6500},
			{-0.4500, -1.4841, -1.6500},
			{-0.1500, -1.4627, -1.6500},
			{0.1500, -1.4627, -1.6500},
			{0.4500, -1.4841, -1.6500},
			{0.7500, -1.525, -1.6500},
			{1.0500, -1.5823, -1.6500},
			{1.3500, -1.6528, -1.6500},
			{1.6500, -1.7334, -1.6500},
			{-1.6500, -1.6528, -1.3500},
			{-1.3500, -1.5637, -1.3500},
			{-1.0500, -1.4841, -1.3500},
			{-0.7500, -1.4177, -1.3500},
			{-0.4500, -1.3692, -1.3500},
			{-0.1500, -1.3433, -1.3500},
			{0.1500, -1.3433, -1.3500},
			{0.4500, -1.3692, -1.3500},
			{0.7500, -1.4177, -1.3500},
			{1.0500, -1.4841, -1.3500},
			{1.3500, -1.5637, -1.3500},
			{1.6500, -1.6528, -1.3500},
			{-1.6500, -1.5823, -1.0500},
			{-1.3500, -1.4841, -1.0500},
			{-1.0500, -1.394, -1.0500},
			{-0.7500, -1.3161, -1.0500},
			{-0.4500, -1.2569, -1.0500},
			{-0.1500, -1.2243, -1.0500},
			{0.1500, -1.2243, -1.0500},
			{0.4500, -1.2569, -1.0500},
			{0.7500, -1.3161, -1.0500},
			{1.0500, -1.394, -1.0500},
			{1.3500, -1.4841, -1.0500},
			{1.6500, -1.5823, -1.0500},
			{-1.6500, -1.525, -0.7500},
			{-1.3500, -1.4177, -0.7500},
			{-1.0500, -1.3161, -0.7500},
			{-0.7500, -1.2243, -0.7500},
			{-0.4500, -1.1499, -0.7500},
			{-0.1500, -1.1059, -0.7500},
			{0.1500, -1.1059, -0.7500},
			{0.4500, -1.1499, -0.7500},
			{0.7500, -1.2243, -0.7500},
			{1.0500, -1.3161, -0.7500},
			{1.3500, -1.4177, -0.7500},
			{1.6500, -1.525, -0.7500},
			{-1.6500, -1.4841, -0.4500},
			{-1.3500, -1.3692, -0.4500},
			{-1.0500, -1.2569, -0.4500},
			{-0.7500, -1.1499, -0.4500},
			{-0.4500, -1.0546, -0.4500},
			{-0.1500, -0.9897, -0.4500},
			{0.1500, -0.9897, -0.4500},
			{0.4500, -1.0546, -0.4500},
			{0.7500, -1.1499, -0.4500},
			{1.0500, -1.2569, -0.4500},
			{1.3500, -1.3692, -0.4500},
			{1.6500, -1.4841, -0.4500},
			{-1.6500, -1.4627, -0.1500},
			{-1.3500, -1.3433, -0.1500},
			{-1.0500, -1.2243, -0.1500},
			{-0.7500, -1.1059, -0.1500},
			{-0.4500, -0.9897, -0.1500},
			{-0.1500, -0.8849, -0.1500},
			{0.1500, -0.8849, -0.1500},
			{0.4500, -0.9897, -0.1500},
			{0.7500, -1.1059, -0.1500},
			{1.0500, -1.2243, -0.1500},
			{1.3500, -1.3433, -0.1500},
			{1.6500, -1.4627, -0.1500},
			{-1.6500, -1.4627, 0.1500},
			{-1.3500, -1.3433, 0.1500},
			{-1.0500, -1.2243, 0.1500},
			{-0.7500, -1.1059, 0.1500},
			{-0.4500, -0.9897, 0.1500},
			{-0.1500, -0.8849, 0.1500},
			{0.1500, -0.8849, 0.1500},
			{0.4500, -0.9897, 0.1500},
			{0.7500, -1.1059, 0.1500},
			{1.0500, -1.2243, 0.1500},
			{1.3500, -1.3433, 0.1500},
			{1.6500, -1.4627, 0.1500},
			{-1.6500, -1.4841, 0.4500},
			{-1.3500, -1.3692, 0.4500},
			{-1.0500, -1.2569, 0.4500},
			{-0.7500, -1.1499, 0.4500},
			{-0.4500, -1.0546, 0.4500},
			{-0.1500, -0.9897, 0.4500},
			{0.1500, -0.9897, 0.4500},
			{0.4500, -1.0546, 0.4500},
			{0.7500, -1.1499, 0.4500},
			{1.0500, -1.2569, 0.4500},
			{1.3500, -1.3692, 0.4500},
			{1.6500, -1.4841, 0.4500},
			{-1.6500, -1.525, 0.7500},
			{-1.3500, -1.4177, 0.7500},
			{-1.0500, -1.3161, 0.7500},
			{-0.7500, -1.2243, 0.7500},
			{-0.4500, -1.1499, 0.7500},
			{-0.1500, -1.1059, 0.7500},
			{0.1500, -1.1059, 0.7500},
			{0.4500, -1.1499, 0.7500},
			{0.7500, -1.2243, 0.7500},
			{1.0500, -1.3161, 0.7500},
			{1.3500, -1.4177, 0.7500},
			{1.6500, -1.525, 0.7500},
			{-1.6500, -1.5823, 1.0500},
			{-1.3500, -1.4841, 1.0500},
			{-1.0500, -1.394, 1.0500},
			{-0.7500, -1.3161, 1.0500},
			{-0.4500, -1.2569, 1.0500},
			{-0.1500, -1.2243, 1.0500},
			{0.1500, -1.2243, 1.0500},
			{0.4500, -1.2569, 1.0500},
			{0.7500, -1.3161, 1.0500},
			{1.0500, -1.394, 1.0500},
			{1.3500, -1.4841, 1.0500},
			{1.6500, -1.5823, 1.0500},
			{-1.6500, -1.6528, 1.3500},
			{-1.3500, -1.5637, 1.3500},
			{-1.0500, -1.4841, 1.3500},
			{-0.7500, -1.4177, 1.3500},
			{-0.4500, -1.3692, 1.3500},
			{-0.1500, -1.3433, 1.3500},
			{0.1500, -1.3433, 1.3500},
			{0.4500, -1.3692, 1.3500},
			{0.7500, -1.4177, 1.3500},
			{1.0500, -1.4841, 1.3500},
			{1.3500, -1.5637, 1.3500},
			{1.6500, -1.6528, 1.3500},
			{-1.6500, -1.7334, 1.6500},
			{-1.3500, -1.6528, 1.6500},
			{-1.0500, -1.5823, 1.6500},
			{-0.7500, -1.525, 1.6500},
			{-0.4500, -1.4841, 1.6500},
			{-0.1500, -1.4627, 1.6500},
			{0.1500, -1.4627, 1.6500},
			{0.4500, -1.4841, 1.6500},
			{0.7500, -1.525, 1.6500},
			{1.0500, -1.5823, 1.6500},
			{1.3500, -1.6528, 1.6500},
			{1.6500, -1.7334, 1.6500}
	};
	private static final int LAYERS = 9;
	private static final double LAYER_STEP = 1.2;

	private static final class State {
		double charge = 1.0;
		double bombCharge = 1.0;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static Map<String, Double> saved = new HashMap<>();
	private static Path file;

	private WitherCannon() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(WitherCannon::load);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Map.Entry<UUID, State> e : STATES.entrySet()) {
				saved.put(e.getKey().toString(), e.getValue().charge);
				saved.put(e.getKey() + "#bomb", e.getValue().bombCharge);
			}
			save();
			STATES.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(WitherCannon::tick);
	}

	private static State state(UUID id) {
		return STATES.computeIfAbsent(id, k -> {
			State s = new State();
			s.charge = Math.max(0.0, Math.min(1.0, saved.getOrDefault(k.toString(), 1.0)));
			s.bombCharge = Math.max(0.0, Math.min(1.0, saved.getOrDefault(k + "#bomb", 1.0)));
			return s;
		});
	}

	/** Обработчик пакета клиента: 0 запрос состояния; 1/3 пушка по взгляду/координатам; 4/5 бомбардировка вагонетками по взгляду/координатам. */
	public static void handle(ServerPlayer player, int action, int x, int y, int z) {
		State s = state(player.getUUID());
		if (action == 0 || action == 2) {
			sendState(player, s);
			return;
		}
		boolean bomb = action == 4 || action == 5;
		if (!bomb && action != 1 && action != 3) {
			return;
		}
		boolean enabled = bomb ? NullConfig.bombEnabled : NullConfig.cannonEnabled;
		if (!enabled) {
			player.sendSystemMessage(Component.translatable(bomb ? "message.endermans-null.bomb_disabled" : "message.endermans-null.cannon_disabled"), true);
			sendState(player, s);
			return;
		}
		if (!NullArmy.hasTotem(player)) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
			return;
		}
		if ((bomb ? s.bombCharge : s.charge) < 0.999) {
			player.sendSystemMessage(Component.translatable(bomb ? "message.endermans-null.bomb_empty" : "message.endermans-null.cannon_empty"), true);
			sendState(player, s);
			return;
		}
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 target;
		if (action == 3 || action == 5) {
			BlockPos pos = new BlockPos(x, y, z);
			if (!level.isInWorldBounds(pos)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.cannon_bad_target"), true);
				return;
			}
			if (!level.hasChunkAt(pos)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.cannon_unloaded"), true);
				return;
			}
			target = new Vec3(x + 0.5, y, z + 0.5);
			if (NullConfig.cannonManualRange > 0.0 && player.position().distanceTo(target) > NullConfig.cannonManualRange) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.cannon_too_far", (int) NullConfig.cannonManualRange), true);
				return;
			}
		} else {
			Vec3 eye = player.getEyePosition();
			Vec3 end = eye.add(player.getLookAngle().scale(NullConfig.cannonRange));
			BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			if (hit.getType() == HitResult.Type.MISS) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.cannon_no_target"), true);
				return;
			}
			target = hit.getLocation();
		}
		if (bomb) {
			if (!MinecartBombing.start(level, target)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.bomb_no_room"), true);
				return;
			}
			s.bombCharge = 0.0;
			saved.put(player.getUUID() + "#bomb", 0.0);
		} else {
			s.charge = 0.0;
			saved.put(player.getUUID().toString(), s.charge);
			fire(level, player, target);
		}
		save();
		sendState(player, s);
	}

	/** Полный залп датапака: 144 × 9 черепов из одной точки над целью. */
	private static void fire(ServerLevel level, ServerPlayer player, Vec3 target) {
		Vec3 origin = target.add(0.0, NullConfig.cannonHeight, 0.0);
		for (double[] p : PATTERN) {
			for (int k = 0; k < LAYERS; k++) {
				// Нулевой вектор в конструкторе = нулевая «сила разгона» (power:[0,0,0] в датапаке); скорость задаётся как Motion
				WitherSkull skull = new WitherSkull(level, player, Vec3.ZERO);
				skull.setPos(origin.x, origin.y, origin.z);
				skull.setDangerous(true);
				skull.setDeltaMovement(p[0], p[1] - LAYER_STEP * k, p[2]);
				level.addFreshEntity(skull);
			}
		}
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.SHIELD_BREAK, SoundSource.HOSTILE, 16.0F, 1.0F);
		level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 16.0F, 0.5F);
	}

	private static void sendState(ServerPlayer player, State s) {
		ServerPlayNetworking.send(player, new CannonStatePayload((int) Math.round(s.charge * 1000.0), false, NullConfig.cannonEnabled,
				canRecharge(player), (int) Math.round(s.bombCharge * 1000.0)));
	}

	/** Идёт ли зарядка: нужна база армии (поставленный Сундук Нулла) в этом же измерении, и игрок в радиусе от неё. */
	private static boolean canRecharge(ServerPlayer player) {
		if (!NullConfig.cannonRechargeNeedsBase) {
			return true;
		}
		net.minecraft.world.item.ItemStack totem = NullArmy.firstTotem(player);
		if (totem.isEmpty()) {
			return false;
		}
		String armyId = NullArmy.armyIdOf(totem);
		if (!BaseManager.hasBase(armyId) || !BaseManager.dimOf(armyId).equals(player.level().dimension().toString())) {
			return false;
		}
		BlockPos center = BaseManager.center(armyId);
		if (center == null) {
			return false;
		}
		double r = NullConfig.cannonBaseRadius;
		return player.distanceToSqr(center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5) <= r * r;
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, State>> it = STATES.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, State> entry = it.next();
			State s = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				saved.put(entry.getKey().toString(), s.charge);
				saved.put(entry.getKey() + "#bomb", s.bombCharge);
				it.remove();
				continue;
			}
			if ((s.charge < 1.0 || s.bombCharge < 1.0) && canRecharge(player)) {
				s.charge = Math.min(1.0, s.charge + 1.0 / (Math.max(1.0, NullConfig.cannonRechargeSeconds) * 20.0));
				s.bombCharge = Math.min(1.0, s.bombCharge + 1.0 / (Math.max(1.0, NullConfig.bombRechargeSeconds) * 20.0));
				if ((s.charge >= 1.0 && s.bombCharge >= 1.0) || server.getTickCount() % 40 == 0) {
					sendState(player, s);
				}
			}
		}
	}

	private static void load(MinecraftServer server) {
		file = server.getWorldPath(LevelResource.ROOT).resolve("endermans-null-weapons.json");
		saved = new HashMap<>();
		STATES.clear();
		if (Files.exists(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				Map<String, Double> loaded = GSON.fromJson(reader, new TypeToken<Map<String, Double>>() {}.getType());
				if (loaded != null) {
					saved = loaded;
				}
			} catch (Exception e) {
				EndermanSNull.LOGGER.error("Could not read cannon charge", e);
			}
		}
	}

	private static void save() {
		if (file == null) {
			return;
		}
		try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
			GSON.toJson(saved, writer);
		} catch (IOException e) {
			EndermanSNull.LOGGER.error("Could not save cannon charge", e);
		}
	}
}
