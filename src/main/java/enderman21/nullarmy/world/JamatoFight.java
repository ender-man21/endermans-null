package enderman21.nullarmy.world;

import enderman21.nullarmy.ModEntities;
import enderman21.nullarmy.NullArmy;
import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Босс-файт JamatoP. Он ждёт в кабинете неуязвимым. Игрок жмёт ПКМ: все рядом оказываются в комнате со стеклянным
 * полом под кабинетом, пол ломается (как в лоре), игроки падают на арену (с медленным падением), а Jamato спускается
 * на арену. Фазы по здоровью: 75% волна стражей; 50% тотем-«поп», командиры X и Y, иссушающая пушка (без разрушения
 * блоков); 25% ещё одна волна и пушка чаще. После победы падает Тотем Нулла, стеклянный пол возвращается на место.
 */
public final class JamatoFight {
	private enum State { IDLE, STARTING, ACTIVE }

	private static final class Strike {
		final Vec3 pos;
		int ticks;

		Strike(Vec3 pos, int ticks) {
			this.pos = pos;
			this.ticks = ticks;
		}
	}

	/** Всё, что относится к одному бою: сбрасывается целиком созданием нового объекта. */
	private static final class Fight {
		State state = State.IDLE;
		ServerBossEvent bar;
		final Set<UUID> barPlayers = new HashSet<>();
		final List<Strike> strikes = new ArrayList<>();
		final List<UUID> fighters = new ArrayList<>();
		int startTicks;
		int phase;
		int emptyTicks;
		int barrageCooldown;
		int popTicks;
	}

	private static Fight fight = new Fight();
	/** Босс живёт дольше одного боя, поэтому его id хранится отдельно. */
	private static UUID bossId;
	/** Игроки после падения с комнаты на арену не получают урона от падения (без замедляющего эффекта). */
	private static final java.util.Map<UUID, Integer> noFall = new java.util.HashMap<>();

	private JamatoFight() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(JamatoFight::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			fight = new Fight();
			bossId = null;
			noFall.clear();
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			if (entity instanceof NullWarrior boss && boss.isBoss() && player instanceof ServerPlayer sp
					&& world instanceof ServerLevel level) {
				start(level, boss, sp);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	// ---- координаты ----

	private static PurgatoryData.Layout layout() {
		return PurgatoryData.get().layout;
	}

	private static double wx(double lx) {
		return PurgatoryPlacement.x0() + lx;
	}

	private static double wz(double lz) {
		return PurgatoryPlacement.z0() + lz;
	}

	private static double wy(ServerLevel level, double ly) {
		return level.getMinY() + ly;
	}

	private static Vec3 point(ServerLevel level, int[] p) {
		return new Vec3(wx(p[0] + 0.5), wy(level, p[1]), wz(p[2] + 0.5));
	}

	private static Vec3 office(ServerLevel level) {
		return point(level, layout().office);
	}

	private static Vec3 arena(ServerLevel level) {
		return point(level, layout().arena);
	}

	private static Vec3 cell(ServerLevel level) {
		return point(level, layout().cell);
	}

	// ---- поиск и появление босса ----

	private static NullWarrior findBoss(ServerLevel level) {
		if (bossId != null && level.getEntity(bossId) instanceof NullWarrior w && w.isBoss() && w.isAlive()) {
			return w;
		}
		Vec3 o = office(level);
		List<NullWarrior> found = level.getEntitiesOfClass(NullWarrior.class,
				new AABB(o, o).inflate(JamatoParams.BOSS_SEARCH_RADIUS), w -> w.isBoss() && w.isAlive());
		if (found.isEmpty()) {
			return null;
		}
		bossId = found.get(0).getUUID();
		return found.get(0);
	}

	private static boolean playerNearOffice(ServerLevel level) {
		Vec3 o = office(level);
		for (ServerPlayer p : level.players()) {
			double dx = p.getX() - o.x;
			double dz = p.getZ() - o.z;
			if (!p.isSpectator() && dx * dx + dz * dz < JamatoParams.WATCH_RADIUS * JamatoParams.WATCH_RADIUS) {
				return true;
			}
		}
		return false;
	}

	/** Держит босса в кабинете, пока Purgatory жив и рядом есть игрок: создаёт его, если его нет. */
	private static void ensureBoss(ServerLevel level) {
		if (!PurgatoryState.jamatoAlive() || !playerNearOffice(level)) {
			return;
		}
		Vec3 o = office(level);
		if (!level.hasChunkAt(BlockPos.containing(o))) {
			return;
		}
		NullWarrior boss = findBoss(level);
		if (boss == null) {
			boss = ModEntities.NULL_BOSS.create(level, EntitySpawnReason.MOB_SUMMONED);
			if (boss == null) {
				return;
			}
			NullGear.equipBoss(boss, NullConfig.bossHealth);
			boss.setPersistenceRequired();
			boss.setMaceDrawn(false);
			boss.setPos(o.x, o.y, o.z);
			boss.setYRot(0.0F);
			boss.setNoAi(true);
			boss.setShielded(true);
			level.addFreshEntity(boss);
			bossId = boss.getUUID();
			return;
		}
		// Босс не в кабинете, а боя нет (после рестарта посреди боя): возвращаем на место
		double dx = boss.getX() - o.x;
		double dz = boss.getZ() - o.z;
		if (dx * dx + dz * dz > JamatoParams.OFFICE_TOLERANCE_XZ * JamatoParams.OFFICE_TOLERANCE_XZ
				|| Math.abs(boss.getY() - o.y) > JamatoParams.OFFICE_TOLERANCE_Y || !boss.isNoAi() || !boss.isShielded()) {
			resetBoss(level, boss);
		}
	}

	/** Убирает босса из мира (команда kill). */
	public static void discardBoss(ServerLevel level) {
		if (PurgatoryData.get() == null) {
			return;
		}
		NullWarrior boss = findBoss(level);
		if (boss != null) {
			boss.discard();
		}
		bossId = null;
		cleanupFight(level);
		restoreGlass(level);
	}

	// ---- тик ----

	private static void tick(ServerLevel level) {
		if (level.dimension() != Level.NETHER || !NullConfig.purgatoryEnabled) {
			return;
		}
		PurgatoryData data = PurgatoryData.get();
		if (data == null) {
			return;
		}
		if (fight.state == State.IDLE) {
			if (level.getGameTime() % JamatoParams.ENSURE_INTERVAL == 0) {
				ensureBoss(level);
			}
			return;
		}
		NullWarrior boss = findBoss(level);
		if (boss == null) {
			// Босс пропал посреди боя (удалён вручную): сворачиваем бой
			cleanupFight(level);
			restoreGlass(level);
			return;
		}
		protectFall(level);
		if (fight.state == State.STARTING) {
			tickStarting(level, boss);
		} else {
			tickActive(level, data, boss);
		}
	}

	private static void protectFall(ServerLevel level) {
		java.util.Iterator<java.util.Map.Entry<UUID, Integer>> it = noFall.entrySet().iterator();
		while (it.hasNext()) {
			java.util.Map.Entry<UUID, Integer> e = it.next();
			int t = e.getValue() + 1;
			if (!(level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p) || t > JamatoParams.NOFALL_MAX_TICKS || (t > JamatoParams.NOFALL_GROUND_CHECK_TICKS && p.onGround())) {
				it.remove();
				continue;
			}
			p.fallDistance = 0.0F;
			e.setValue(t);
		}
	}

	private static void tickStarting(ServerLevel level, NullWarrior boss) {
		if (fight.startTicks == 0) {
			// Игроки рядом оказываются в комнате над стеклянным полом
			Vec3 cell = cell(level);
			for (UUID id : fight.fighters) {
				if (level.getPlayerByUUID(id) instanceof ServerPlayer p) {
					p.connection.teleport(cell.x, cell.y, cell.z, p.getYRot(), 0.0F);
					// Оглушение до разрушения пола: не двигается и не прыгает
					p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, JamatoParams.STUN_TICKS, JamatoParams.STUN_SLOWNESS, false, false));
					p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, JamatoParams.STUN_TICKS, JamatoParams.STUN_JUMP, false, false));
				}
			}
			say(level, "message.endermans-null.jamato_intro1");
			level.playSound(null, cell.x, cell.y, cell.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 0.6F);
		}
		fight.startTicks++;
		if (fight.startTicks == JamatoParams.INTRO_LINE2_TICK) {
			say(level, "message.endermans-null.jamato_intro2");
		}
		if (fight.startTicks == JamatoParams.INTRO_BREAK_TICK) {
			// Пол ломается
			breakGlass(level);
			for (UUID id : fight.fighters) {
				if (level.getPlayerByUUID(id) instanceof ServerPlayer p) {
					p.removeEffect(MobEffects.SLOWNESS);
					p.removeEffect(MobEffects.JUMP_BOOST);
					noFall.put(id, 0);
				}
			}
			Vec3 a = arena(level);
			boss.setPos(a.x, a.y, a.z);
			boss.setNoAi(false);
			boss.setShielded(false);
			boss.setDeltaMovement(Vec3.ZERO);
			level.playSound(null, a.x, a.y, a.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 2.0F, 0.5F);
			fight.state = State.ACTIVE;
			fight.phase = 0;
			fight.emptyTicks = 0;
			fight.barrageCooldown = JamatoParams.BARRAGE_FIRST_DELAY;
			fight.popTicks = 0;
			fight.bar = new ServerBossEvent(UUID.randomUUID(), Component.literal("JamatoP"), BossEvent.BossBarColor.PURPLE,
					BossEvent.BossBarOverlay.NOTCHED_10);
			fight.barPlayers.clear();
		}
	}

	private static void tickActive(ServerLevel level, PurgatoryData data, NullWarrior boss) {
		Vec3 a = arena(level);
		float max = boss.getMaxHealth();
		float fraction = max <= 0 ? 0 : boss.getHealth() / max;
		if (fight.bar != null) {
			fight.bar.setProgress(Math.max(0.0F, Math.min(1.0F, fraction)));
		}
		// Бойцы: игроки рядом с центром арены
		boolean anyone = false;
		for (ServerPlayer p : level.players()) {
			double dx = p.getX() - a.x;
			double dz = p.getZ() - a.z;
			boolean in = !p.isSpectator() && p.isAlive() && dx * dx + dz * dz < JamatoParams.FIGHT_RADIUS * JamatoParams.FIGHT_RADIUS
					&& Math.abs(p.getY() - a.y) < JamatoParams.FIGHT_HEIGHT;
			anyone |= in;
			if (fight.bar != null) {
				if (in && fight.barPlayers.add(p.getUUID())) {
					fight.bar.addPlayer(p);
				} else if (!in && fight.barPlayers.remove(p.getUUID())) {
					fight.bar.removePlayer(p);
				}
			}
		}
		fight.emptyTicks = anyone ? 0 : fight.emptyTicks + 1;
		if (fight.emptyTicks >= JamatoParams.EMPTY_TICKS_RESET) {
			resetBoss(level, boss);
			return;
		}
		if (fight.popTicks > 0 && --fight.popTicks == 0) {
			boss.setShielded(false);
		}
		if (fraction <= JamatoParams.PHASE_WAVE_1 && fight.phase < 1) {
			fight.phase = 1;
			say(level, "message.endermans-null.jamato_wave");
			wave(level, data, boss, NullConfig.jamatoWaveSize);
		}
		if (fraction <= JamatoParams.PHASE_COMMANDERS && fight.phase < 2) {
			fight.phase = 2;
			pop(level, boss);
			say(level, "message.endermans-null.jamato_commanders");
			commanders(level, data, boss);
		}
		if (fraction <= JamatoParams.PHASE_WAVE_2 && fight.phase < 3) {
			fight.phase = 3;
			say(level, "message.endermans-null.jamato_wave");
			wave(level, data, boss, NullConfig.jamatoWaveSize);
		}
		if (--fight.barrageCooldown <= 0) {
			int base = JamatoParams.BARRAGE_COOLDOWN[Math.min(fight.phase, 3)];
			fight.barrageCooldown = Math.max(1, Math.round(base * (float) NullConfig.jamatoBarrageScale));
			barrage(level, boss);
		}
		tickStrikes(level);
	}

	// ---- запуск боя ----

	private static void start(ServerLevel level, NullWarrior boss, ServerPlayer starter) {
		if (fight.state != State.IDLE || !PurgatoryState.jamatoAlive() || PurgatoryData.get() == null) {
			return;
		}
		fight.fighters.clear();
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.isAlive() && p.distanceToSqr(boss) < JamatoParams.JOIN_RADIUS * JamatoParams.JOIN_RADIUS) {
				fight.fighters.add(p.getUUID());
			}
		}
		if (!fight.fighters.contains(starter.getUUID())) {
			fight.fighters.add(starter.getUUID());
		}
		bossId = boss.getUUID();
		fight.startTicks = 0;
		fight.state = State.STARTING;
	}

	private static void say(ServerLevel level, String key) {
		Vec3 a = arena(level);
		for (ServerPlayer p : level.players()) {
			double dx = p.getX() - a.x;
			double dz = p.getZ() - a.z;
			if (dx * dx + dz * dz < JamatoParams.SAY_RADIUS * JamatoParams.SAY_RADIUS) {
				p.sendSystemMessage(Component.translatable(key));
			}
		}
	}

	// ---- фазы ----

	private static void pop(ServerLevel level, NullWarrior boss) {
		boss.setHealth(boss.getMaxHealth() * JamatoParams.POP_HEALTH);
		boss.setShielded(true);
		fight.popTicks = JamatoParams.POP_TICKS;
		level.broadcastEntityEvent(boss, (byte) 35);
		level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.TOTEM_USE, SoundSource.HOSTILE, 1.5F, 1.0F);
		say(level, "message.endermans-null.jamato_pop");
	}

	private static int guardsNear(ServerLevel level, Vec3 a) {
		return level.getEntitiesOfClass(NullWarrior.class, new AABB(a, a).inflate(JamatoParams.FIGHT_RADIUS, JamatoParams.FIGHT_HEIGHT, JamatoParams.FIGHT_RADIUS),
				w -> w.isGuard() && w.isAlive() && !w.isCommander()).size();
	}

	private static void wave(ServerLevel level, PurgatoryData data, NullWarrior boss, int count) {
		Vec3 a = arena(level);
		for (int i = 0; i < count && guardsNear(level, a) < JamatoParams.GUARD_LIMIT; i++) {
			Vec3 p = arenaPoint(level, data, boss, JamatoParams.WAVE_MIN_DIST, JamatoParams.WAVE_MAX_DIST);
			if (p != null) {
				portalAt(level, p);
				enderman21.nullarmy.world.GuardSpawner.spawnGuard(level, p.x, p.y, p.z);
			}
		}
	}

	private static void commanders(ServerLevel level, PurgatoryData data, NullWarrior boss) {
		for (String name : JamatoParams.COMMANDER_NAMES) {
			Vec3 p = arenaPoint(level, data, boss, JamatoParams.WAVE_MIN_DIST, JamatoParams.WAVE_MAX_DIST);
			if (p == null) {
				continue;
			}
			portalAt(level, p);
			NullWarrior g = enderman21.nullarmy.world.GuardSpawner.spawnGuard(level, p.x, p.y, p.z);
			if (g != null) {
				NullGear.equip(g, NullWarrior.Rank.COMMANDER);
				g.setCustomName(Component.literal(name));
				g.setCustomNameVisible(true);
			}
		}
	}

	private static Vec3 arenaPoint(ServerLevel level, PurgatoryData data, NullWarrior boss, double min, double max) {
		int[] pts = data.arena;
		int n = pts.length / 3;
		if (n == 0) {
			return null;
		}
		for (int attempt = 0; attempt < JamatoParams.SPAWN_ATTEMPTS; attempt++) {
			int i = level.getRandom().nextInt(n) * 3;
			double x = wx(pts[i] + 0.5);
			double y = wy(level, pts[i + 1]);
			double z = wz(pts[i + 2] + 0.5);
			double d = Math.sqrt(boss.distanceToSqr(x, y, z));
			if (d >= min && d <= max) {
				return new Vec3(x, y, z);
			}
		}
		return null;
	}

	private static void portalAt(ServerLevel level, Vec3 p) {
		level.sendParticles(ParticleTypes.PORTAL, p.x, p.y + 1.0, p.z, 40, 0.4, 1.0, 0.4, 0.3);
		level.playSound(null, p.x, p.y, p.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 1.0F);
	}

	// ---- иссушающая пушка: падает на игроков, урон и эффект, блоки не страдают ----

	private static void barrage(ServerLevel level, NullWarrior boss) {
		List<ServerPlayer> targets = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			if (!p.isSpectator() && p.isAlive() && p.distanceToSqr(boss) < JamatoParams.BARRAGE_RANGE * JamatoParams.BARRAGE_RANGE) {
				targets.add(p);
			}
		}
		targets.sort((x, y) -> Double.compare(x.distanceToSqr(boss), y.distanceToSqr(boss)));
		level.playSound(null, boss.getX(), boss.getY(), boss.getZ(), SoundEvents.WITHER_SHOOT, SoundSource.HOSTILE, 3.0F, 0.6F);
		for (int i = 0; i < Math.min(JamatoParams.BARRAGE_TARGETS[Math.min(fight.phase, 3)], targets.size()); i++) {
			ServerPlayer p = targets.get(i);
			fight.strikes.add(new Strike(new Vec3(p.getX(), p.getY(), p.getZ()), JamatoParams.STRIKE_TICKS));
		}
	}

	private static void tickStrikes(ServerLevel level) {
		Iterator<Strike> it = fight.strikes.iterator();
		while (it.hasNext()) {
			Strike s = it.next();
			s.ticks--;
			if (s.ticks % 2 == 0) {
				for (double h = 0.0; h < 14.0; h += 1.4) {
					level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, s.pos.x, s.pos.y + h, s.pos.z, 1, 0.15, 0.0, 0.15, 0.0);
				}
			}
			if (s.ticks % 3 == 0) {
				for (int k = 0; k < 12; k++) {
					double ang = k * Math.PI / 6.0;
					level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, s.pos.x + Math.cos(ang) * 3.0, s.pos.y + 0.1,
							s.pos.z + Math.sin(ang) * 3.0, 1, 0.0, 0.0, 0.0, 0.0);
				}
			}
			if (s.ticks <= 0) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, s.pos.x, s.pos.y + 1.0, s.pos.z, 60, 1.5, 1.0, 1.5, 0.05);
				level.sendParticles(ParticleTypes.SOUL, s.pos.x, s.pos.y + 0.5, s.pos.z, 40, 1.5, 0.5, 1.5, 0.1);
				level.playSound(null, s.pos.x, s.pos.y, s.pos.z, SoundEvents.WITHER_BREAK_BLOCK, SoundSource.HOSTILE, 2.0F, 0.8F);
				for (ServerPlayer p : level.players()) {
					double dx = p.getX() - s.pos.x;
					double dz = p.getZ() - s.pos.z;
					if (!p.isSpectator() && p.isAlive() && dx * dx + dz * dz <= JamatoParams.STRIKE_RADIUS * JamatoParams.STRIKE_RADIUS && Math.abs(p.getY() - s.pos.y) < 4.0) {
						p.hurtServer(level, level.damageSources().magic(), JamatoParams.STRIKE_DAMAGE);
						p.addEffect(new MobEffectInstance(MobEffects.WITHER, JamatoParams.STRIKE_WITHER_TICKS, 1));
					}
				}
				it.remove();
			}
		}
	}

	// ---- стеклянный пол ----

	private static void breakGlass(ServerLevel level) {
		PurgatoryData.Layout.Glass g = layout().glass;
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = g.x0; x <= g.x1; x++) {
			for (int z = g.z0; z <= g.z1; z++) {
				pos.set(wx(x), wy(level, g.y), wz(z));
				level.setBlock(pos, air, 3);
			}
		}
		level.playSound(null, wx((g.x0 + g.x1) / 2.0 + 0.5), wy(level, g.y), wz((g.z0 + g.z1) / 2.0 + 0.5),
				SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 3.0F, 0.7F);
	}

	/** Возвращает пол комнаты (все блоки области glass из раскладки) таким, каким он в схеме. */
	private static void restoreGlass(ServerLevel level) {
		PurgatoryData data = PurgatoryData.get();
		if (data == null) {
			return;
		}
		PurgatoryData.Layout.Glass g = data.layout.glass;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = g.x0; x <= g.x1; x++) {
			for (int z = g.z0; z <= g.z1; z++) {
				pos.set(wx(x), wy(level, g.y), wz(z));
				if (!level.hasChunkAt(pos)) {
					continue;
				}
				level.setBlock(pos, data.stateAt(x, g.y, z), 3);
			}
		}
	}

	// ---- сброс и победа ----

	private static void cleanupFight(ServerLevel level) {
		if (fight.bar != null) {
			fight.bar.removeAllPlayers();
		}
		fight = new Fight();
		Vec3 a = arena(level);
		for (NullWarrior w : level.getEntitiesOfClass(NullWarrior.class,
				new AABB(a, a).inflate(JamatoParams.CLEANUP_RADIUS, JamatoParams.FIGHT_HEIGHT, JamatoParams.CLEANUP_RADIUS),
				w -> w.isGuard())) {
			w.discard();
		}
	}

	/** Бой проигран (все ушли или погибли): босс возвращается в кабинет с полным здоровьем, пол восстановлен. */
	private static void resetBoss(ServerLevel level, NullWarrior boss) {
		cleanupFight(level);
		restoreGlass(level);
		Vec3 o = office(level);
		boss.setHealth(boss.getMaxHealth());
		boss.setTarget(null);
		boss.setPos(o.x, o.y, o.z);
		boss.setDeltaMovement(Vec3.ZERO);
		boss.setNoAi(true);
		boss.setShielded(true);
	}

	public static void onBossDeath(ServerLevel level, NullWarrior boss) {
		// Тотем Нулла выпадает всегда (где бы ни был Jamato), остальное только в Purgatory
		ItemEntity drop = new ItemEntity(level, boss.getX(), boss.getY() + 0.5, boss.getZ(),
				NullArmy.createTotem(level.registryAccess()));
		level.addFreshEntity(drop);
		if (level.dimension() != Level.NETHER || PurgatoryData.get() == null) {
			return;
		}
		say(level, "message.endermans-null.jamato_death");
		PurgatoryState.setJamatoAlive(false);
		bossId = null;
		cleanupFight(level);
		restoreGlass(level);
	}
}
