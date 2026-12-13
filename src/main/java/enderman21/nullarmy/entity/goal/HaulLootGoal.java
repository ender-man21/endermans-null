package enderman21.nullarmy.entity.goal;

import enderman21.nullarmy.BaseManager;
import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.entity.NullWarrior;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Воин армии, у которой есть Сундук Нулла рядом, подбирает дроп (вещи на земле поблизости) и относит в сундук.
 * Работает, пока воин не в бою и режим FOLLOW или REST; сундук должен быть в том же измерении не дальше haulRange блоков.
 * Если сундук полон или воина оторвали (бой), остаток выпадает на землю там, где он стоит.
 */
public class HaulLootGoal extends Goal {
	private static final double PICK_RANGE = 12.0;
	/** Сколько грузчиков одновременно у одной армии: остальные не бегают за добычей. */
	private static final int MAX_HAULERS = 3;
	/** Армия -> {id воина -> uuid предмета, который он несёт}: один предмет несёт один воин. */
	private static final java.util.Map<String, java.util.Map<Integer, java.util.UUID>> ACTIVE = new java.util.HashMap<>();

	private final NullWarrior warrior;
	private ItemEntity item;
	private ItemStack carried = ItemStack.EMPTY;
	private BlockPos chest;
	private int repath;
	private int cooldown;
	private boolean finished;

	public HaulLootGoal(NullWarrior warrior) {
		this.warrior = warrior;
		this.setFlags(EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (!NullConfig.lootHauling || !(warrior.level() instanceof ServerLevel level)) {
			return false;
		}
		if (cooldown > 0) {
			cooldown--;
			return false;
		}
		if (warrior.getTarget() != null || warrior.isCommander() || warrior.isWraith() || warrior.isBoss()
				|| warrior.isSurveying() || warrior.getStealth() == 3) {
			return false;
		}
		NullWarrior.Mode mode = warrior.getMode();
		if (mode != NullWarrior.Mode.FOLLOW && mode != NullWarrior.Mode.REST) {
			return false;
		}
		if (warrior.tickCount % 20 != warrior.getId() % 20) {
			return false;
		}
		String armyId = warrior.getArmyId();
		if (armyId.isEmpty() || !BaseManager.isHq(armyId)
				|| !BaseManager.dimOf(armyId).equals(enderman21.nullarmy.ArmyRegistry.dimKey(level))) {
			return false;
		}
		BlockPos c = BaseManager.center(armyId);
		if (c == null || warrior.distanceToSqr(Vec3.atCenterOf(c)) > NullConfig.haulRange * NullConfig.haulRange
				|| !BaseManager.isHqBlock(level.getBlockState(c))) {
			return false;
		}
		java.util.Map<Integer, java.util.UUID> active = ACTIVE.computeIfAbsent(armyId, k -> new java.util.HashMap<>());
		active.keySet().removeIf(id -> !(level.getEntity(id) instanceof NullWarrior w) || !w.isAlive());
		if (active.size() >= MAX_HAULERS) {
			return false;
		}
		ItemEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class,
				warrior.getBoundingBox().inflate(PICK_RANGE, 4.0, PICK_RANGE),
				i -> canHaul(i, armyId) && !active.containsValue(i.getUUID()))) {
			double d = warrior.distanceToSqr(e);
			if (d < best && e.blockPosition().distSqr(c) > 4.0) {
				best = d;
				nearest = e;
			}
		}
		if (nearest == null) {
			return false;
		}
		this.item = nearest;
		this.chest = c;
		active.put(warrior.getId(), nearest.getUUID());
		return true;
	}

	/**
	 * Что можно нести на склад: обычный дроп, а тотем своей армии только после задержки (fetchTotemDelaySeconds):
	 * так армия «отдаёт» тотем на базу, а командир его там забирает.
	 */
	private static boolean canHaul(ItemEntity e, String armyId) {
		if (!e.isAlive() || e.getItem().isEmpty()) {
			return false;
		}
		if (enderman21.nullarmy.NullArmy.isNullTotem(e.getItem())) {
			return armyId.equals(enderman21.nullarmy.NullArmy.armyIdOf(e.getItem()))
					&& e.getAge() >= (int) (NullConfig.fetchTotemDelaySeconds * 20.0) && e.getAge() < 5800;
		}
		return e.getAge() < 2400;
	}

	@Override
	public boolean canContinueToUse() {
		return !finished && warrior.getTarget() == null && chest != null && (!carried.isEmpty() || (item != null && item.isAlive()));
	}

	@Override
	public void start() {
		finished = false;
		repath = 0;
	}

	@Override
	public void tick() {
		if (carried.isEmpty()) {
			if (item == null || !item.isAlive()) {
				finished = true;
				return;
			}
			if (--repath <= 0) {
				repath = 10;
				warrior.getNavigation().moveTo(item, 1.1D);
			}
			if (warrior.distanceToSqr(item) < 2.5) {
				carried = item.getItem().copy();
				item.discard();
				warrior.level().playSound(null, warrior.getX(), warrior.getY(), warrior.getZ(),
						SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4F, 1.2F);
				repath = 0;
			}
			return;
		}
		Vec3 c = Vec3.atBottomCenterOf(chest);
		if (--repath <= 0) {
			repath = 10;
			warrior.getNavigation().moveTo(c.x, c.y, c.z, 1.1D);
		}
		if (warrior.distanceToSqr(c) < 6.0) {
			deposit();
		}
	}

	/** Кладёт то, что несёт воин, в склад армии: Сундук Нулла и все подключённые сундуки и бочки в радиусе хранилища. */
	private void deposit() {
		if (warrior.level() instanceof ServerLevel level) {
			carried = BaseManager.depositToChest(level.getServer(), warrior.getArmyId(), carried);
		}
		if (carried.isEmpty()) {
			warrior.level().playSound(null, chest, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, 1.1F);
		} else {
			// Сундук полон: остаток выпадет, а грузчики на время отдыхают
			cooldown = 600;
		}
		finished = true;
	}

	private void addContainer(List<Container> list, BlockPos pos) {
		BlockEntity be = warrior.level().getBlockEntity(pos);
		if (be instanceof Container container) {
			list.add(container);
		}
	}

	private static void insert(Container cont, ItemStack stack) {
		for (int i = 0; i < cont.getContainerSize() && !stack.isEmpty(); i++) {
			ItemStack s = cont.getItem(i);
			if (!s.isEmpty() && ItemStack.isSameItemSameComponents(s, stack) && s.getCount() < s.getMaxStackSize()) {
				int move = Math.min(stack.getCount(), s.getMaxStackSize() - s.getCount());
				s.grow(move);
				stack.shrink(move);
			}
		}
		for (int i = 0; i < cont.getContainerSize() && !stack.isEmpty(); i++) {
			if (cont.getItem(i).isEmpty() && cont.canPlaceItem(i, stack)) {
				cont.setItem(i, stack.split(Math.min(stack.getCount(), stack.getMaxStackSize())));
			}
		}
	}

	@Override
	public void stop() {
		warrior.getNavigation().stop();
		if (!carried.isEmpty()) {
			Containers.dropItemStack(warrior.level(), warrior.getX(), warrior.getY(), warrior.getZ(), carried);
			carried = ItemStack.EMPTY;
		}
		item = null;
		finished = false;
		java.util.Map<Integer, java.util.UUID> active = ACTIVE.get(warrior.getArmyId());
		if (active != null) {
			active.remove(warrior.getId());
		}
	}
}
