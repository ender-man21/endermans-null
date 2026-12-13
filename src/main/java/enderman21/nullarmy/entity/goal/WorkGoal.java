package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.ArmyRegistry;
import enderman21.nullarmy.BaseManager;
import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.WorkManager;
import enderman21.nullarmy.WorkPosts;
import enderman21.nullarmy.WorkStore;
import enderman21.nullarmy.entity.NullGear;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Работа воина группы. Дерево: воины сами сажают саженцы на сетке (берут из сундука базы), ждут, пока те вырастут
 * (фиксированное время с разбросом), и рубят все брёвна по очереди снизу вверх. Шахта: карьер слоями сверху вниз.
 * Инструмент выдаётся на время работы, добыча идёт прямо в Сундук Нулла, бой прерывает работу.
 */
public class WorkGoal extends Goal {
	private final NullWarrior warrior;
	private WorkStore.Zone zone;
	private String armyId = "";
	private int group;
	private WorkManager.Task task;
	private int progress;
	private int breakTicks;
	private int stuck;
	private int stuckTimer;
	private double lastDist;
	private boolean equipped;
	private int cooldown;

	public WorkGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	private boolean allowed() {
		if (!NullConfig.groupWork || !(warrior.level() instanceof ServerLevel)) {
			return false;
		}
		if (warrior.getTarget() != null || warrior.isCommander() || warrior.isWraith() || warrior.isBoss()
				|| warrior.isSurveying() || warrior.hasStasis() || warrior.getStealth() == 3 || warrior.getGroup() < 1) {
			return false;
		}
		NullWarrior.Mode mode = warrior.getMode();
		return mode == NullWarrior.Mode.FOLLOW || mode == NullWarrior.Mode.REST;
	}

	/** Пост всё ещё действует для этого воина: зарегистрирован, на нём работает его группа, тот же мир, склад в том же измерении. */
	private boolean zoneValid(ServerLevel level) {
		armyId = warrior.getArmyId();
		group = warrior.getGroup();
		return zone != null && !armyId.isEmpty() && WorkStore.exists(zone) && zone.army.equals(armyId) && zone.hasGroup(group)
				&& zone.dim.equals(ArmyRegistry.dimKey(level)) && BaseManager.isHq(armyId) && BaseManager.dimOf(armyId).equals(zone.dim);
	}

	private WorkManager.Task pick(ServerLevel level) {
		if (zone.job == WorkStore.JOB_WOOD) {
			return WorkManager.nextFarmTask(level, armyId, zone, warrior);
		}
		BlockPos next = WorkManager.nextTarget(level, armyId, zone, warrior);
		if (next == null) {
			return null;
		}
		return new WorkManager.Task(next, WorkManager.T_HARVEST, null);
	}

	/** Ищет среди постов группы ближайший, где есть работа. */
	private boolean findPost(ServerLevel level) {
		armyId = warrior.getArmyId();
		group = warrior.getGroup();
		if (armyId.isEmpty() || !BaseManager.isHq(armyId) || !BaseManager.dimOf(armyId).equals(ArmyRegistry.dimKey(level))) {
			return false;
		}
		List<WorkStore.Zone> posts = new java.util.ArrayList<>(WorkStore.forGroup(armyId, group));
		posts.sort((p, q) -> Double.compare(warrior.distanceToSqr(p.x, p.y, p.z), warrior.distanceToSqr(q.x, q.y, q.z)));
		String dim = ArmyRegistry.dimKey(level);
		for (WorkStore.Zone candidate : posts) {
			if (candidate.job == WorkStore.JOB_BUILD || !candidate.dim.equals(dim) || !level.hasChunkAt(candidate.pos())) {
				continue;
			}
			if (!WorkPosts.blockPresent(level, candidate)) {
				// Блок поста сломан: снимаем его с учёта
				WorkStore.remove(candidate);
				continue;
			}
			zone = candidate;
			task = pick(level);
			if (task != null) {
				return true;
			}
		}
		zone = null;
		return false;
	}

	@Override
	public boolean canUse() {
		if (cooldown > 0) {
			cooldown--;
			return false;
		}
		if (!allowed() || warrior.tickCount % 20 != warrior.getId() % 20) {
			return false;
		}
		if (!findPost((ServerLevel) warrior.level())) {
			cooldown = 60;
			return false;
		}
		return true;
	}

	@Override
	public boolean canContinueToUse() {
		return task != null && allowed() && warrior.level() instanceof ServerLevel level && zoneValid(level);
	}

	@Override
	public void start() {
		resetProgress();
		ItemStack tool = new ItemStack(zone.job == WorkStore.JOB_WOOD ? Items.IRON_AXE : Items.IRON_HOE);
		warrior.setItemSlot(EquipmentSlot.MAINHAND, tool);
		equipped = true;
	}

	private void resetProgress() {
		progress = 0;
		stuck = 0;
		stuckTimer = 0;
		lastDist = Double.MAX_VALUE;
	}

	private boolean valid(ServerLevel level) {
		BlockPos pos = task.pos;
		if (!WorkManager.inZone(zone, pos)) {
			return false;
		}
		BlockState st = level.getBlockState(pos);
		return switch (task.kind) {
			case WorkManager.T_PLANT -> WorkManager.plantSpot(st) && WorkManager.canPlantOn(level, pos);
			case WorkManager.T_GROW -> st.is(BlockTags.SAPLINGS);
			case WorkManager.T_CHOP -> st.is(BlockTags.LOGS);
			case WorkManager.T_HARVEST -> st.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(st);
			default -> false;
		};
	}

	@Override
	public void tick() {
		ServerLevel level = (ServerLevel) warrior.level();
		if (task == null) {
			return;
		}
		if (!valid(level)) {
			next(level);
			return;
		}
		BlockPos target = task.pos;
		double cx = target.getX() + 0.5;
		double cy = target.getY() + 0.5;
		double cz = target.getZ() + 0.5;
		double dist = warrior.distanceToSqr(cx, cy, cz);
		// Брёвна достают дальше (до ~7 блоков), всё остальное с вытянутой руки
		double reach = task.kind == WorkManager.T_CHOP ? 144.0 : 12.0;
		if (dist > reach) {
			progress = 0;
			if (warrior.tickCount % 10 == 0) {
				BlockPos goTo = task.anchor != null ? task.anchor : target;
				warrior.getNavigation().moveTo(goTo.getX() + 0.5, goTo.getY(), goTo.getZ() + 0.5, 1.0D);
			}
			if (++stuckTimer >= 20) {
				stuckTimer = 0;
				stuck = dist > lastDist - 0.5 ? stuck + 1 : 0;
				lastDist = dist;
				if (stuck >= 3) {
					handleStuck(level);
				}
			}
			return;
		}
		warrior.getNavigation().stop();
		warrior.getLookControl().setLookAt(cx, cy, cz);
		if (progress == 0) {
			breakTicks = switch (task.kind) {
				case WorkManager.T_PLANT -> 12;
				case WorkManager.T_GROW -> 16;
				default -> Math.max(3, Math.min(100, (int) (Math.max(0.0F, level.getBlockState(target).getDestroySpeed(level, target)) * 8.0F) + 3));
			};
		}
		if (progress % 5 == 0) {
			warrior.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
		}
		if (++progress >= breakTicks) {
			progress = 0;
			finish(level);
		}
	}

	/** Не удалось дойти: пропускаем цель на время и берём другую. */
	private void handleStuck(ServerLevel level) {
		if (stuck >= 6) {
			WorkManager.skip(task.pos, level.getGameTime());
			next(level);
		}
	}

	private void next(ServerLevel level) {
		task = pick(level);
		resetProgress();
	}

	/** Завершение действия над целью. */
	private void finish(ServerLevel level) {
		BlockPos pos = task.pos;
		long now = level.getGameTime();
		switch (task.kind) {
			case WorkManager.T_PLANT -> {
				ItemStack seed = BaseManager.takeFarmSapling(level.getServer(), armyId);
				if (!seed.isEmpty() && seed.getItem() instanceof BlockItem bi) {
					BlockState sapling = bi.getBlock().defaultBlockState();
					if (sapling.canSurvive(level, pos)) {
						level.setBlock(pos, sapling, 3);
						WorkManager.setReady(pos, now);
						level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.0);
					} else {
						deposit(level, pos, List.of(seed));
					}
				}
				WorkManager.invalidate(zone);
			}
			case WorkManager.T_GROW -> {
				// Ускоренные случайные тики саженца (как природный рост): стадия, затем дерево
				for (int i = 0; i < 200 && level.getBlockState(pos).is(BlockTags.SAPLINGS); i++) {
					level.getBlockState(pos).randomTick(level, pos, level.getRandom());
				}
				WorkManager.clearReady(pos);
				BlockState after = level.getBlockState(pos);
				if (after.is(BlockTags.SAPLINGS) && level.getMaxLocalRawBrightness(pos.above()) < 9) {
					// Слишком темно (ночь): саженец не растёт, пробуем позже и не трогаем его
					WorkManager.setReady(pos, now);
				} else if (after.is(BlockTags.SAPLINGS)) {
					// Не выросло (нет места или нужен 2x2): убираем саженец и пробуем это место позже
					List<ItemStack> drops = Block.getDrops(after, level, pos, null, warrior, warrior.getItemBySlot(EquipmentSlot.MAINHAND));
					level.destroyBlock(pos, false, warrior);
					deposit(level, pos, drops);
					WorkManager.block(pos, now + 6000);
				}
				WorkManager.invalidate(zone);
			}
			case WorkManager.T_HARVEST -> {
				BlockState state = level.getBlockState(pos);
				if (state.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(state)) {
					List<ItemStack> drops = new java.util.ArrayList<>(Block.getDrops(state, level, pos, null, warrior, warrior.getItemBySlot(EquipmentSlot.MAINHAND)));
					// Один посевной предмет уходит на пересадку: посев возвращается на ту же клетку
					boolean replanted = false;
					for (ItemStack drop : drops) {
						if (!drop.isEmpty() && drop.getItem() instanceof BlockItem bi && bi.getBlock() == state.getBlock()) {
							drop.shrink(1);
							replanted = true;
							break;
						}
					}
					level.destroyBlock(pos, false, warrior);
					if (replanted) {
						level.setBlock(pos, crop.getStateForAge(0), 3);
					}
					deposit(level, pos, drops);
				}
			}
			default -> {
				BlockState state = level.getBlockState(pos);
				List<ItemStack> drops = Block.getDrops(state, level, pos, level.getBlockEntity(pos), warrior, warrior.getItemBySlot(EquipmentSlot.MAINHAND));
				level.destroyBlock(pos, false, warrior);
				deposit(level, pos, drops);
			}
		}
		next(level);
	}

	private void deposit(ServerLevel level, BlockPos pos, List<ItemStack> drops) {
		for (ItemStack drop : drops) {
			ItemStack rest = BaseManager.depositToChest(level.getServer(), armyId, drop);
			if (!rest.isEmpty()) {
				Block.popResource(level, pos, rest);
			}
		}
	}

	@Override
	public void stop() {
		warrior.getNavigation().stop();
		task = null;
		if (equipped) {
			equipped = false;
			NullGear.giveWeapon(warrior);
		}
		cooldown = 20;
	}
}
