package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Зов Нулла: с неба падают эндер-жемчуги, и воины телепортируются туда, где жемчуг упал.
 * Воины в незагруженных чанках находятся по реестру: чанк временно подгружается.
 * Работает и между измерениями.
 */
public final class ArmyCall {
	public static int cooldownTicks() {
		return NullConfig.callCooldownSeconds * 20;
	}
	/** Сколько тиков ждём, пока подгрузятся чанки и сущности воина (15 секунд). */
	private static final int LOAD_TIMEOUT = 300;
	private static final double RANGE = 64.0;

	private static final Map<UUID, Long> LAST = new HashMap<>();
	private static final List<Task> TASKS = new ArrayList<>();
	private static final Random RANDOM = new Random();
	/**
	 * Счётчик принудительной загрузки чанков: ключ "измерение|x|z" -> сколько задач держат чанк.
	 * Чанк отпускаем только когда его больше никто не ждёт (раньше первый приземлившийся воин
	 * отпускал чанк, и остальные воины из того же чанка пропадали из зова).
	 */
	private static final Map<String, Integer> FORCED = new HashMap<>();

	/** Итоги одного зова: сколько воинов позвано, прибыло и почему не прибыли остальные. */
	private static final class Stats {
		UUID caller;
		int total;
		int finished;
		int arrived;
		int notFound;
		int vanished;
	}

	private static final class Task {
		Stats stats;
		UUID warrior;
		ServerLevel src;
		int cx;
		int cz;
		ServerLevel dest;
		Vec3 target;
		String armyId;
		int delay;
		int age;
		int waited;
		boolean forced;
		int fallLeft = -1;
		Vec3 landing;
		Entity pearl;
		/** Горизонтальное направление «вперёд» (куда смотрел звавший): жемчуги летят по нему. */
		Vec3 fwd = new Vec3(0.0, 0.0, 1.0);
		/** Портал-страйк: портал, из которого выходит воин (null: жемчуг), и его место (0-2) в портале. */
		Site site;
		int slot;
	}

	/** Зажжённый незер-портал 4x5 (с рамкой): base это нижний угол рамки, (ax, az) идёт вдоль ширины, (nx, nz) лицом к звавшему. */
	private static final class Site {
		BlockPos base;
		int ax;
		int az;
		int nx;
		int nz;
		/** Портал висит в воздухе (воины выходят с медленным падением). */
		boolean air;
		boolean built;

		double centerX() {
			return base.getX() + 0.5 + ax * 1.5;
		}

		double centerZ() {
			return base.getZ() + 0.5 + az * 1.5;
		}

		Vec3 landing(int slot) {
			double lat = (slot - 1) * 0.9;
			return new Vec3(centerX() + nx * 2.2 + ax * lat, base.getY(), centerZ() + nz * 2.2 + az * lat);
		}
	}

	private ArmyCall() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ArmyCall::tick);
	}

	/** Кандидат на зов: запись реестра и расстояние от звавшего (в другом измерении считается очень далёким). */
	private record Cand(String armyId, String warriorId, ArmyRegistry.Entry entry, double dist) {
	}

	/** Зов: count воинов (самые дальние первыми), 0 или меньше это все; group > 0 зовёт только эту подгруппу. */
	public static void request(ServerPlayer player, int count, int group) {
		request(player, count, group, false);
	}

	/** portals = true: портал-страйк, воины выходят из зажжённых порталов вокруг звавшего (порталы остаются). */
	public static void request(ServerPlayer player, int count, int group, boolean portals) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < cooldownTicks()) {
			long left = (cooldownTicks() - (now - last) + 19) / 20;
			player.sendSystemMessage(Component.translatable("message.endermans-null.call_cooldown", left), true);
			return;
		}

		Set<String> ids = new HashSet<>();
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (NullArmy.isNullTotem(stack) && !NullArmy.armyIdOf(stack).isEmpty()) {
				ids.add(NullArmy.armyIdOf(stack));
			}
		}

		Vec3 target = aim(level, player);
		Vec3 look = player.getLookAngle();
		Vec3 fwd = new Vec3(look.x, 0.0, look.z);
		if (fwd.lengthSqr() < 1.0e-4) {
			fwd = new Vec3(target.x - player.getX(), 0.0, target.z - player.getZ());
		}
		fwd = fwd.lengthSqr() < 1.0e-4 ? new Vec3(0.0, 0.0, 1.0) : fwd.normalize();
		int index = 0;
		List<Task> batch = new ArrayList<>();
		Stats stats = new Stats();
		stats.caller = player.getUUID();
		List<Cand> cands = new ArrayList<>();
		String here = ArmyRegistry.dimKey(level);
		for (String id : ids) {
			for (Map.Entry<String, ArmyRegistry.Entry> e : ArmyRegistry.entries(id).entrySet()) {
				ArmyRegistry.Entry en = e.getValue();
				if (group > 0 && en.group != group) {
					continue;
				}
				double d = en.dim.equals(here) ? Math.sqrt(player.distanceToSqr(en.x, en.y, en.z)) : 1.0e9;
				cands.add(new Cand(id, e.getKey(), en, d));
			}
		}
		// Самых дальних зовём первыми: так подтягиваются отставшие
		cands.sort((x, y) -> Double.compare(y.dist(), x.dist()));
		if (count > 0 && cands.size() > count) {
			cands = new ArrayList<>(cands.subList(0, count));
		}
		for (Cand c : cands) {
			ServerLevel src = levelByKey(server, c.entry().dim);
			if (src == null) {
				continue;
			}
			Task t = new Task();
			try {
				t.warrior = UUID.fromString(c.warriorId());
			} catch (IllegalArgumentException ex) {
				continue;
			}
			t.src = src;
			t.cx = ((int) Math.floor(c.entry().x)) >> 4;
			t.cz = ((int) Math.floor(c.entry().z)) >> 4;
			t.dest = level;
			t.target = target;
			t.armyId = c.armyId();
			t.stats = stats;
			t.fwd = fwd;
			// по три жемчуга за тик: армия приходит почти залпом
			t.delay = index / 3;
			TASKS.add(t);
			batch.add(t);
			index++;
		}
		if (portals && !batch.isEmpty()) {
			assignSites(level, player, batch);
		}
		if (index == 0) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.call_nobody"), true);
			return;
		}
		stats.total = index;
		LAST.put(player.getUUID(), now);
		player.sendSystemMessage(Component.translatable("message.endermans-null.army_called", index), true);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.ENDERMAN_STARE, SoundSource.PLAYERS, 0.8F, 0.7F);
	}

	/** Раскладывает воинов по новым порталам (по 1-3 на портал); где не нашлось места, остаётся зов жемчугом. */
	private static void assignSites(ServerLevel level, ServerPlayer player, List<Task> batch) {
		List<Site> used = new ArrayList<>();
		int i = 0;
		int siteIndex = 0;
		while (i < batch.size()) {
			int size = Math.min(batch.size() - i, 1 + RANDOM.nextInt(3));
			Site site = findSite(level, player, used);
			if (site != null) {
				used.add(site);
				// Каждый портал открывается со своей случайной задержкой до 2 секунд
				int delay = RANDOM.nextInt(41);
				for (int k = 0; k < size; k++) {
					Task t = batch.get(i + k);
					t.site = site;
					t.slot = k;
					t.delay = delay;
				}
				siteIndex++;
			}
			i += size;
		}
	}

	private static boolean free(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).isAir();
	}

	private static boolean solidTop(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).isFaceSturdy(level, pos, net.minecraft.core.Direction.UP);
	}

	/** Ищет ровное место 4x5 в радиусе 6-14 блоков вокруг игрока, лицом к нему, не ближе 7 блоков к другим порталам. */
	private static Site findSite(ServerLevel level, ServerPlayer player, List<Site> used) {
		for (int tries = 0; tries < 250; tries++) {
			double ang = RANDOM.nextDouble() * Math.PI * 2.0;
			double rad = 7.0 + RANDOM.nextDouble() * 15.0;
			int x = (int) Math.floor(player.getX() + Math.cos(ang) * rad);
			int z = (int) Math.floor(player.getZ() + Math.sin(ang) * rad);
			int py = (int) Math.floor(player.getY());
			int y = Integer.MIN_VALUE;
			boolean air = RANDOM.nextInt(100) < 35;
			if (!air) {
				for (int dy = 4; dy >= -6; dy--) {
					BlockPos p = new BlockPos(x, py + dy, z);
					if (solidTop(level, p.below()) && free(level, p)) {
						y = py + dy;
						break;
					}
				}
			}
			if (y == Integer.MIN_VALUE) {
				// Нет земли (или выпал воздух): портал висит в воздухе на случайной высоте
				air = true;
				y = py + RANDOM.nextInt(10) - 1;
			}
			double dxp = player.getX() - (x + 0.5);
			double dzp = player.getZ() - (z + 0.5);
			boolean xNormal = Math.abs(dxp) > Math.abs(dzp);
			Site s = new Site();
			s.air = air;
			s.nx = xNormal ? (dxp > 0 ? 1 : -1) : 0;
			s.nz = xNormal ? 0 : (dzp > 0 ? 1 : -1);
			s.ax = xNormal ? 0 : 1;
			s.az = xNormal ? 1 : 0;
			s.base = new BlockPos(x - 2 * s.ax, y, z - 2 * s.az);
			boolean ok = true;
			for (int u = 0; u < 4 && ok; u++) {
				for (int v = 0; v < 5 && ok; v++) {
					BlockPos p = s.base.offset(s.ax * u, v, s.az * u);
					if (!free(level, p)) {
						ok = false;
					}
				}
				if (!air && !solidTop(level, s.base.offset(s.ax * u, -1, s.az * u))) {
					ok = false;
				}
			}
			// Перед порталом тоже должно быть свободно (там выходят воины)
			for (int l = -1; l <= 1 && ok; l++) {
				for (int d = 1; d <= 3 && ok; d++) {
					BlockPos p = BlockPos.containing(s.centerX() + s.nx * d + s.ax * l, y, s.centerZ() + s.nz * d + s.az * l);
					if (!free(level, p) || !free(level, p.above())) {
						ok = false;
					}
				}
			}
			for (Site other : used) {
				double ddx = other.centerX() - s.centerX();
				double ddz = other.centerZ() - s.centerZ();
				if (ddx * ddx + ddz * ddz + 0.0 < 36.0 && Math.abs(other.base.getY() - s.base.getY()) < 6) {
					ok = false;
				}
			}
			if (ok) {
				return s;
			}
		}
		return null;
	}

	/** Обсидиановая рамка 4x5 и зажжённый портал внутри (остаётся навсегда). */
	private static void build(ServerLevel level, Site s) {
		net.minecraft.core.Direction.Axis axis = s.ax == 1
				? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z;
		for (int u = 0; u < 4; u++) {
			for (int v = 0; v < 5; v++) {
				BlockPos p = s.base.offset(s.ax * u, v, s.az * u);
				if (u == 0 || u == 3 || v == 0 || v == 4) {
					level.setBlock(p, net.minecraft.world.level.block.Blocks.OBSIDIAN.defaultBlockState(), 3);
				}
			}
		}
		for (int u = 1; u <= 2; u++) {
			for (int v = 1; v <= 3; v++) {
				BlockPos p = s.base.offset(s.ax * u, v, s.az * u);
				level.setBlock(p, net.minecraft.world.level.block.Blocks.NETHER_PORTAL.defaultBlockState()
						.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS, axis), 2);
			}
		}
		level.sendParticles(ParticleTypes.PORTAL, s.centerX(), s.base.getY() + 2.5, s.centerZ(), 60, 0.8, 1.2, 0.8, 0.5);
		level.playSound(null, s.centerX(), s.base.getY() + 2.0, s.centerZ(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 0.4F, 1.2F);
	}

	/** Куда смотрит игрок; в небо или в пустоту: вокруг самого игрока. */
	static Vec3 aim(ServerLevel level, ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(RANGE)),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (hit.getType() == HitResult.Type.MISS) {
			return player.position();
		}
		return hit.getLocation().subtract(look.scale(0.6));
	}

	private static ServerLevel levelByKey(MinecraftServer server, String key) {
		for (ServerLevel level : server.getAllLevels()) {
			if (ArmyRegistry.dimKey(level).equals(key)) {
				return level;
			}
		}
		return null;
	}

	/** Сброс: отменяет все зовы в процессе (снимая принудительную загрузку чанков) и кулдауны. */
	public static void clearAll() {
		for (Task t : TASKS) {
			if (t.pearl != null && !t.pearl.isRemoved()) {
				t.pearl.discard();
			}
			release(t);
		}
		TASKS.clear();
		FORCED.clear();
		LAST.clear();
	}

	private static void tick(MinecraftServer server) {
		if (TASKS.isEmpty()) {
			return;
		}
		Iterator<Task> it = TASKS.iterator();
		while (it.hasNext()) {
			if (step(it.next())) {
				it.remove();
			}
		}
	}

	/** true когда задача закончена. */
	private static boolean step(Task t) {
		t.age++;
		if (t.age <= t.delay) {
			return false;
		}
		if (t.site != null && !t.site.built) {
			t.site.built = true;
			build(t.dest, t.site);
		}
		if (t.fallLeft < 0) {
			Entity e = t.src.getEntity(t.warrior);
			if (!(e instanceof NullWarrior warrior)) {
				if (!t.forced) {
					force(t);
				}
				if (++t.waited > LOAD_TIMEOUT) {
					// Воина нет и в полностью загруженной области: его правда там нет
					if (areaLoaded(t.src, t.cx, t.cz)) {
						ArmyRegistry.remove(t.armyId, t.warrior);
					}
					EndermanSNull.LOGGER.warn("Call: warrior {} not found near {}, {} ({}) after {} ticks",
							t.warrior, t.cx, t.cz, ArmyRegistry.dimKey(t.src), t.waited);
					t.stats.notFound++;
					release(t);
					finish(t);
					return true;
				}
				return false;
			}
			if (!t.forced) {
				// Воин уже загружен (чанк ещё не успел выгрузиться после телепорта игрока): держим его чанки
				// на время падения жемчуга, иначе чанк выгрузится и воин пропадёт до приземления
				t.cx = ((int) Math.floor(warrior.getX())) >> 4;
				t.cz = ((int) Math.floor(warrior.getZ())) >> 4;
				force(t);
			}
			launch(t, warrior);
			return false;
		}
		if (--t.fallLeft > 0) {
			return false;
		}
		boolean ok = land(t);
		if (ok) {
			t.stats.arrived++;
		} else {
			t.stats.vanished++;
		}
		release(t);
		finish(t);
		return true;
	}

	private static void launch(Task t, NullWarrior warrior) {
		if (t.site != null) {
			// Портал-страйк: без жемчуга, воин выходит из портала
			t.landing = findSafe(t.dest, warrior, t.site.landing(t.slot));
			t.fallLeft = 6 + t.slot * 8;
			t.dest.sendParticles(ParticleTypes.PORTAL, t.site.centerX(), t.site.base.getY() + 2.0, t.site.centerZ(), 20, 0.5, 1.0, 0.5, 0.3);
			warrior.getNavigation().stop();
			return;
		}
		double angle = RANDOM.nextDouble() * Math.PI * 2.0;
		// равномерно по площади, радиус из конфига (callSpread)
		double radius = 1.5 + Math.sqrt(RANDOM.nextDouble()) * Math.max(0.0, NullConfig.callSpread - 1.5);
		Vec3 spot = new Vec3(t.target.x + Math.cos(angle) * radius, t.target.y, t.target.z + Math.sin(angle) * radius);
		t.landing = findSafe(t.dest, warrior, spot);

		int free = 0;
		BlockPos base = BlockPos.containing(t.landing);
		while (free < 24 && t.dest.getBlockState(base.above(free + 2)).isAir()) {
			free++;
		}
		double height = Math.max(8, free);

		// Жемчуг падает быстро и летит вперёд: стартовая скорость вниз и по курсу, дальше гравитация 0.03 и сопротивление 0.99
		final double forward = 0.55;
		final double down = -0.7;
		int ticks = 0;
		double fallen = 0;
		double horizontal = 0;
		double hv = forward;
		double vy = down;
		while (fallen < height && ticks < 200) {
			fallen += -vy;
			horizontal += hv;
			hv *= 0.99;
			vy = vy * 0.99 - 0.03;
			ticks++;
		}
		t.fallLeft = Math.max(ticks, 4);

		EntityType<?> pearlType = BuiltInRegistries.ENTITY_TYPE.getValue(
				Identifier.fromNamespaceAndPath("minecraft", "ender_pearl"));
		Entity pearl = pearlType == null ? null : pearlType.create(t.dest, EntitySpawnReason.TRIGGERED);
		if (pearl != null) {
			// стартуем позади точки посадки, чтобы к концу падения жемчуг оказался над ней
			Vec3 start = new Vec3(t.landing.x - t.fwd.x * horizontal, t.landing.y + height, t.landing.z - t.fwd.z * horizontal);
			if (!t.dest.getBlockState(BlockPos.containing(start)).isAir()) {
				start = new Vec3(t.landing.x, t.landing.y + height, t.landing.z);
			}
			pearl.setPos(start.x, start.y, start.z);
			pearl.setDeltaMovement(t.fwd.x * forward, down, t.fwd.z * forward);
			t.dest.addFreshEntity(pearl);
			t.pearl = pearl;
		}
		warrior.getNavigation().stop();
	}

	/** Когда все задачи зова закончены, владелец видит итог: прибыло X из Y. */
	private static void finish(Task t) {
		Stats s = t.stats;
		if (++s.finished < s.total) {
			return;
		}
		EndermanSNull.LOGGER.info("Call finished: {} of {} arrived (not found {}, lost on landing {})",
				s.arrived, s.total, s.notFound, s.vanished);
		ServerPlayer player = t.dest.getServer().getPlayerList().getPlayer(s.caller);
		if (player != null) {
			player.sendSystemMessage(Component.translatable("message.endermans-null.call_result",
					s.arrived, s.total), true);
		}
	}

	private static boolean land(Task t) {
		if (t.pearl != null && !t.pearl.isRemoved()) {
			t.pearl.discard();
		}
		Entity e = t.src.getEntity(t.warrior);
		if (!(e instanceof NullWarrior warrior)) {
			EndermanSNull.LOGGER.warn("Call: warrior {} vanished before landing", t.warrior);
			return false;
		}
		puff(t.src, warrior.position());
		Entity result = warrior;
		if (t.src == t.dest) {
			warrior.setPos(t.landing.x, t.landing.y, t.landing.z);
		} else {
			Entity moved = warrior.teleport(new TeleportTransition(t.dest, t.landing, Vec3.ZERO,
					warrior.getYRot(), warrior.getXRot(), TeleportTransition.DO_NOTHING));
			if (moved != null) {
				result = moved;
			}
		}
		if (result instanceof NullWarrior w) {
			if (t.site != null && t.site.air) {
				w.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 200, 0));
				w.fallDistance = 0.0F;
			}
			w.getNavigation().stop();
			// Позванный со склада остаётся с игроком, а не возвращается на склад
			if (w.getMode() == NullWarrior.Mode.REST && w.obeysArmy()) {
				w.setMode(NullWarrior.Mode.FOLLOW);
			}
			ArmyRegistry.update(w);
		}
		puff(t.dest, t.landing);
		return true;
	}

	private static void puff(ServerLevel level, Vec3 pos) {
		level.sendParticles(ParticleTypes.PORTAL, pos.x, pos.y + 1.0, pos.z, 50, 0.4, 0.9, 0.4, 0.5);
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, pos.x, pos.y + 1.0, pos.z, 20, 0.3, 0.9, 0.3, 0.1);
		level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 0.8F);
	}

	/** Грузим область 3x3 чанка вокруг записанной позиции: воин мог отойти от неё до выгрузки. */
	private static void force(Task t) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				String key = ArmyRegistry.dimKey(t.src) + "|" + (t.cx + dx) + "|" + (t.cz + dz);
				if (FORCED.merge(key, 1, Integer::sum) == 1) {
					t.src.setChunkForced(t.cx + dx, t.cz + dz, true);
				}
			}
		}
		t.forced = true;
	}

	private static void release(Task t) {
		if (!t.forced) {
			return;
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				String key = ArmyRegistry.dimKey(t.src) + "|" + (t.cx + dx) + "|" + (t.cz + dz);
				Integer n = FORCED.get(key);
				if (n == null) {
					continue;
				}
				if (n <= 1) {
					FORCED.remove(key);
					t.src.setChunkForced(t.cx + dx, t.cz + dz, false);
				} else {
					FORCED.put(key, n - 1);
				}
			}
		}
		t.forced = false;
	}

	private static boolean areaLoaded(ServerLevel level, int cx, int cz) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (!level.hasChunk(cx + dx, cz + dz)) {
					return false;
				}
			}
		}
		return true;
	}

	/** Ближайшая свободная точка с опорой под ногами (ищем по вертикали вокруг заданной). */
	private static Vec3 findSafe(ServerLevel level, NullWarrior warrior, Vec3 p) {
		for (int k = 0; k < 10; k++) {
			int dy = (k % 2 == 0) ? k / 2 : -((k + 1) / 2);
			double y = Math.floor(p.y) + dy;
			AABB here = warrior.getBoundingBox().move(p.x - warrior.getX(), y - warrior.getY(), p.z - warrior.getZ());
			AABB below = here.move(0.0, -0.5, 0.0);
			if (level.noCollision(warrior, here) && !level.noCollision(warrior, below)) {
				return new Vec3(p.x, y, p.z);
			}
		}
		return p;
	}
}
