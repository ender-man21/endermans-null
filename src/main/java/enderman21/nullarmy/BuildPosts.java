package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import enderman21.nullarmy.network.BuildActionPayload;
import enderman21.nullarmy.network.BuildInfoPayload;
import enderman21.nullarmy.network.SchematicChunkPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** Пост стройки (картографический стол): окно выбора схемы, поворот, смещение, контур, старт и материалы. */
public final class BuildPosts {
	private static final int OUTLINE_TICKS = 200;

	/** Активный контур постройки. */
	private static final class Outline {
		ServerLevel level;
		WorkStore.Zone zone;
		long until;
	}

	private static final List<Outline> OUTLINES = new ArrayList<>();

	private BuildPosts() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(BuildInfoPayload.TYPE, BuildInfoPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(BuildActionPayload.TYPE, BuildActionPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(SchematicChunkPayload.TYPE, SchematicChunkPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BuildActionPayload.TYPE, (payload, context) ->
				handle(context.player(), BlockPos.of(payload.pos()), payload.action(), payload.value(), payload.text()));
		ServerPlayNetworking.registerGlobalReceiver(SchematicChunkPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				return;
			}
			String saved = SchematicStore.receive(NullArmy.armyIdOf(NullArmy.firstTotem(player)), player.getUUID(), payload.name(), payload.index(), payload.total(), payload.data());
			if (!saved.isEmpty()) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.schem_saved", saved));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (OUTLINES.isEmpty() || server.getTickCount() % 8 != 0) {
				return;
			}
			OUTLINES.removeIf(o -> o.level.getGameTime() > o.until || !WorkStore.exists(o.zone));
			for (Outline o : OUTLINES) {
				draw(o.level, o.zone);
			}
		});
	}

	/** Показывает контур постройки на несколько секунд. */
	public static void outline(ServerLevel level, WorkStore.Zone zone) {
		OUTLINES.removeIf(o -> o.zone == zone);
		Outline o = new Outline();
		o.level = level;
		o.zone = zone;
		o.until = level.getGameTime() + OUTLINE_TICKS;
		OUTLINES.add(o);
		draw(level, zone);
	}

	private static void draw(ServerLevel level, WorkStore.Zone zone) {
		BuildManager.Plan plan = BuildManager.plan(zone);
		if (plan == null) {
			return;
		}
		BlockPos o = BuildManager.origin(zone);
		double x0 = o.getX();
		double y0 = o.getY();
		double z0 = o.getZ();
		double x1 = x0 + plan.built.w;
		double y1 = y0 + plan.built.h;
		double z1 = z0 + plan.built.l;
		ParticleOptions p = ParticleTypes.END_ROD;
		for (int yy = 0; yy < 2; yy++) {
			double y = yy == 0 ? y0 : y1;
			line(level, p, x0, y, z0, x1, y, z0);
			line(level, p, x0, y, z1, x1, y, z1);
			line(level, p, x0, y, z0, x0, y, z1);
			line(level, p, x1, y, z0, x1, y, z1);
		}
		line(level, p, x0, y0, z0, x0, y1, z0);
		line(level, p, x1, y0, z0, x1, y1, z0);
		line(level, p, x0, y0, z1, x0, y1, z1);
		line(level, p, x1, y0, z1, x1, y1, z1);
	}

	private static void line(ServerLevel level, ParticleOptions p, double ax, double ay, double az, double bx, double by, double bz) {
		double len = Math.max(Math.abs(bx - ax), Math.max(Math.abs(by - ay), Math.abs(bz - az)));
		int steps = Math.max(1, (int) Math.ceil(len / (len > 48 ? 3.0 : 2.0)));
		for (int i = 0; i <= steps; i++) {
			double t = (double) i / steps;
			level.sendParticles(p, ax + (bx - ax) * t, ay + (by - ay) * t, az + (bz - az) * t, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	public static void sendInfo(ServerPlayer player, WorkStore.Zone zone) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		int workers = 0;
		for (NullWarrior w : WarriorIndex.all()) {
			if (zone.army.equals(w.getArmyId()) && zone.hasGroup(w.getGroup())) {
				workers++;
			}
		}
		BuildManager.Plan plan = BuildManager.plan(zone);
		BuildManager.Stats stats = BuildManager.stats(level, zone);
		List<String> matIds = new ArrayList<>();
		List<Integer> matNums = new ArrayList<>();
		if (plan != null) {
			int shown = 0;
			for (Map.Entry<Item, Integer> e : BuildManager.sortedNeed(stats,
					item -> BaseManager.countItem(level.getServer(), zone.army, item))) {
				if (shown++ >= 40) {
					break;
				}
				matIds.add(BuiltInRegistries.ITEM.getKey(e.getKey()).toString());
				matNums.add(e.getValue());
				matNums.add(BaseManager.countItem(level.getServer(), zone.army, e.getKey()));
			}
		}
		int status;
		if (plan == null) {
			status = 1;
		} else if (zone.groups == 0) {
			status = 2;
		} else if (!BaseManager.isHq(zone.army) || !BaseManager.dimOf(zone.army).equals(zone.dim)) {
			status = 3;
		} else if (workers == 0) {
			status = 4;
		} else if (stats.total > 0 && stats.placed + stats.skipped >= stats.total) {
			status = 5;
		} else if (!zone.building) {
			status = 6;
		} else if (plan.missing != null && level.getGameTime() - plan.missingAt < 400) {
			status = 7;
		} else {
			status = 0;
		}
		List<Integer> nums = new ArrayList<>(List.of(zone.rot, zone.ox, zone.oy, zone.oz, zone.building ? 1 : 0, zone.groups, workers,
				plan == null ? 0 : plan.built.w, plan == null ? 0 : plan.built.h, plan == null ? 0 : plan.built.l,
				stats.total, stats.placed, stats.skipped, status, NullConfig.maxUnitBuildingRange));
		ServerPlayNetworking.send(player, new BuildInfoPayload(zone.pos().asLong(), zone.schem == null ? "" : zone.schem, nums,
				GroupStore.names(zone.army), SchematicStore.names(zone.army), matIds, matNums));
	}

	private static void handle(ServerPlayer player, BlockPos pos, int action, int value, String text) {
		if (!(player.level() instanceof ServerLevel level) || !NullArmy.hasTotem(player)
				|| player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 400.0) {
			return;
		}
		WorkStore.Zone zone = WorkStore.at(ArmyRegistry.dimKey(level), pos);
		if (zone == null || zone.job != WorkStore.JOB_BUILD || !zone.army.equals(NullArmy.armyIdOf(NullArmy.firstTotem(player)))) {
			return;
		}
		boolean edit = action >= 0 && action <= 4;
		if (edit && zone.building) {
			sendInfo(player, zone);
			return;
		}
		switch (action) {
			case 0 -> {
				if (!SchematicStore.exists(zone.army, text)) {
					sendInfo(player, zone);
					return;
				}
				zone.schem = SchematicStore.clean(text);
			}
			case 1 -> zone.rot = ((zone.rot + (value >= 0 ? 1 : 3)) % 4 + 4) % 4;
			case 2 -> zone.ox = Math.max(-256, Math.min(256, zone.ox + value));
			case 3 -> zone.oy = Math.max(-256, Math.min(256, zone.oy + value));
			case 4 -> zone.oz = Math.max(-256, Math.min(256, zone.oz + value));
			case 5 -> {
				if (zone.building) {
					zone.building = false;
				} else if (BuildManager.plan(zone) != null) {
					BuildManager.invalidate(zone);
					zone.building = true;
				}
			}
			case 6 -> {
				if (value >= 1 && value <= NullArmy.GROUPS) {
					zone.groups ^= 1 << (value - 1);
				}
			}
			case 7 -> outline(level, zone);
			case 8 -> {
			}
			case 9 -> {
				String name = SchematicStore.clean(text);
				if (SchematicStore.delete(zone.army, name)) {
					for (WorkStore.Zone other : WorkStore.of(zone.army)) {
						if (other.job == WorkStore.JOB_BUILD && name.equals(other.schem)) {
							other.schem = "";
							other.building = false;
							BuildManager.invalidate(other);
						}
					}
				}
			}
			default -> {
			}
		}
		if (edit) {
			BuildManager.invalidate(zone);
			outline(level, zone);
		}
		WorkStore.changed();
		sendInfo(player, zone);
	}
}
