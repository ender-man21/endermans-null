package enderman21.nullarmy;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * Minecart bombing (вкладка Weapons). Вокруг цели высоко в небе одно за другим, медленно, открываются порталы Нулла
 * (обсидиановая рамка 4x5 с зажжённым порталом, повёрнутая к цели); из каждого выкатываются вагонетки с TNT и падают.
 * Вагонетка падает с большой высоты и взрывается при приземлении (ванильная механика TNT-вагонетки, чем выше и быстрее, тем мощнее).
 * Порталы остаются после залпа (как у портал-зова). Работает во всех измерениях, бьёт всех и всё.
 */
public final class MinecartBombing {
	private static final RandomSource RANDOM = RandomSource.create();
	private static final int CART_MAX_AGE = 500;

	private static final class Site {
		BlockPos base;
		int ax;
		int az;
		int nx;
		int nz;
		int openAt;
		int released;
		int nextCart;
		boolean open;
		final List<BlockPos> placed = new ArrayList<>();

		double centerX() {
			return base.getX() + 0.5 + ax * 1.5;
		}

		double centerZ() {
			return base.getZ() + 0.5 + az * 1.5;
		}
	}

	private static final class Cart {
		final Entity entity;
		int age;

		Cart(Entity entity) {
			this.entity = entity;
		}
	}

	private static final class Strike {
		ServerLevel level;
		int tick;
		final List<Site> sites = new ArrayList<>();
		final List<Cart> carts = new ArrayList<>();
	}

	private static final List<Strike> ACTIVE = new ArrayList<>();

	private MinecartBombing() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MinecartBombing::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Strike strike : ACTIVE) {
				for (Cart cart : strike.carts) {
					cart.entity.discard();
				}
			}
			ACTIVE.clear();
		});
	}

	/** Запускает бомбардировку вокруг цели; false, если не нашлось ни одного места под портал. */
	public static boolean start(ServerLevel level, Vec3 target) {
		Strike strike = new Strike();
		strike.level = level;
		int portals = Math.max(1, NullConfig.bombPortals);
		for (int i = 0; i < portals; i++) {
			Site site = findSite(level, target, strike.sites);
			if (site != null) {
				site.openAt = strike.sites.size() * Math.max(2, NullConfig.bombPortalInterval) + RANDOM.nextInt(10);
				strike.sites.add(site);
			}
		}
		if (strike.sites.isEmpty()) {
			return false;
		}
		ACTIVE.add(strike);
		level.playSound(null, target.x, target.y, target.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 4.0F, 0.6F);
		return true;
	}

	private static boolean free(ServerLevel level, BlockPos p) {
		return level.isInWorldBounds(p) && level.getBlockState(p).isAir();
	}

	/** Ищет в небе над целью свободное место 4x5 в кольце от 6 блоков до bombRadius, лицом к цели, не слишком близко к другим порталам. */
	private static Site findSite(ServerLevel level, Vec3 target, List<Site> used) {
		double maxRad = Math.max(8.0, NullConfig.bombRadius);
		for (int tries = 0; tries < 60; tries++) {
			double ang = RANDOM.nextDouble() * Math.PI * 2.0;
			double rad = 6.0 + RANDOM.nextDouble() * (maxRad - 6.0);
			int x = (int) Math.floor(target.x + Math.cos(ang) * rad);
			int z = (int) Math.floor(target.z + Math.sin(ang) * rad);
			int y = (int) Math.floor(target.y) + Math.max(10, NullConfig.bombHeight) + RANDOM.nextInt(9) - 4;
			double dxp = target.x - (x + 0.5);
			double dzp = target.z - (z + 0.5);
			boolean xNormal = Math.abs(dxp) > Math.abs(dzp);
			Site s = new Site();
			s.nx = xNormal ? (dxp > 0 ? 1 : -1) : 0;
			s.nz = xNormal ? 0 : (dzp > 0 ? 1 : -1);
			s.ax = xNormal ? 0 : 1;
			s.az = xNormal ? 1 : 0;
			s.base = new BlockPos(x - 2 * s.ax, y, z - 2 * s.az);
			if (!level.hasChunkAt(s.base) || !level.hasChunkAt(s.base.offset(s.ax * 3, 0, s.az * 3))) {
				continue;
			}
			boolean ok = true;
			for (int u = 0; u < 4 && ok; u++) {
				for (int v = 0; v < 5 && ok; v++) {
					ok = free(level, s.base.offset(s.ax * u, v, s.az * u));
				}
			}
			// Перед порталом свободное место для выкатывания вагонеток
			for (int d = 1; d <= 2 && ok; d++) {
				ok = free(level, BlockPos.containing(s.centerX() + s.nx * d, y + 1, s.centerZ() + s.nz * d));
			}
			for (Site other : used) {
				double ddx = other.centerX() - s.centerX();
				double ddz = other.centerZ() - s.centerZ();
				if (ddx * ddx + ddz * ddz < 49.0 && Math.abs(other.base.getY() - y) < 8) {
					ok = false;
				}
			}
			if (ok) {
				return s;
			}
		}
		return null;
	}

	private static void open(ServerLevel level, Site s) {
		net.minecraft.core.Direction.Axis axis = s.ax == 1 ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z;
		BlockState obsidian = Blocks.OBSIDIAN.defaultBlockState();
		BlockState portal = Blocks.NETHER_PORTAL.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS, axis);
		// Сначала вся рамка, потом портал внутри (как у портал-зова): иначе соседние обновления гасят ещё не замкнутый портал
		for (int u = 0; u < 4; u++) {
			for (int v = 0; v < 5; v++) {
				if (u == 0 || u == 3 || v == 0 || v == 4) {
					BlockPos p = s.base.offset(s.ax * u, v, s.az * u);
					level.setBlock(p, obsidian, 3);
					s.placed.add(p);
				}
			}
		}
		for (int u = 1; u <= 2; u++) {
			for (int v = 1; v <= 3; v++) {
				BlockPos p = s.base.offset(s.ax * u, v, s.az * u);
				level.setBlock(p, portal, 2);
				s.placed.add(p);
			}
		}
		s.open = true;
		level.sendParticles(ParticleTypes.PORTAL, s.centerX(), s.base.getY() + 2.5, s.centerZ(), 80, 0.8, 1.2, 0.8, 0.5);
		level.playSound(null, s.centerX(), s.base.getY() + 2.0, s.centerZ(), SoundEvents.END_PORTAL_SPAWN, SoundSource.HOSTILE, 2.0F, 1.0F);
	}

	private static Entity createCart(ServerLevel level) {
		try {
			for (EntityType<?> type : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE) {
				if (EntityType.getKey(type).toString().endsWith("tnt_minecart")) {
					return type.create(level, EntitySpawnReason.COMMAND);
				}
			}
		} catch (Throwable t) {
			EndermanSNull.LOGGER.warn("[bombing] cart not created: {}", t.toString());
		}
		return null;
	}

	private static void releaseCart(Strike strike, Site s) {
		ServerLevel level = strike.level;
		Entity cart = createCart(level);
		if (cart == null) {
			s.released = Math.max(1, NullConfig.bombCartsPerPortal);
			return;
		}
		double x = s.centerX() + s.nx * 1.3;
		double z = s.centerZ() + s.nz * 1.3;
		double y = s.base.getY() + 1.1;
		cart.setPos(x, y, z);
		// Выкатывается из портала в сторону цели, с небольшим разбросом вбок
		double side = (RANDOM.nextDouble() - 0.5) * 0.15;
		cart.setDeltaMovement(s.nx * 0.35 + s.ax * side, 0.0, s.nz * 0.35 + s.az * side);
		if (level.addFreshEntity(cart)) {
			strike.carts.add(new Cart(cart));
			level.sendParticles(ParticleTypes.PORTAL, x, y + 0.3, z, 12, 0.3, 0.3, 0.3, 0.3);
		}
		s.released++;
	}

	private static void tick(MinecraftServer server) {
		Iterator<Strike> it = ACTIVE.iterator();
		while (it.hasNext()) {
			Strike strike = it.next();
			ServerLevel level = strike.level;
			strike.tick++;
			boolean pending = false;
			for (Site s : strike.sites) {
				if (s.released >= Math.max(1, NullConfig.bombCartsPerPortal)) {
					continue;
				}
				pending = true;
				if (!s.open) {
					if (strike.tick >= s.openAt) {
						open(level, s);
						s.nextCart = strike.tick + 15;
					}
				} else if (strike.tick >= s.nextCart) {
					releaseCart(strike, s);
					s.nextCart = strike.tick + Math.max(2, NullConfig.bombCartInterval);
				}
			}
			Iterator<Cart> ci = strike.carts.iterator();
			while (ci.hasNext()) {
				Cart c = ci.next();
				Entity e = c.entity;
				if (e.isRemoved()) {
					ci.remove(); // вагонетка взорвалась сама (при падении) или пропала
					continue;
				}
				c.age++;
				if (c.age > CART_MAX_AGE || (c.age > 60 && e.onGround())) {
					// Запасной взрыв, если вагонетка не взорвалась сама (упала недостаточно высоко и т.п.)
					Vec3 p = e.position();
					e.discard();
					level.explode(null, p.x, p.y + 0.5, p.z, 4.0F, Level.ExplosionInteraction.TNT);
					ci.remove();
				}
			}
			if (!pending && strike.carts.isEmpty()) {
				it.remove();
			}
		}
	}
}
