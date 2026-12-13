package enderman21.nullarmy.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Сундук Нулла: собственный блок, внешне и по звуку бочка (ванильные модель, текстуры и звуки), инвентарь на 54 слота.
 * Клик владельца обрабатывает BaseManager (окно «Оплот»). При открытии меняется текстура крышки, как у бочки.
 */
public class NullChestBlock extends Block implements EntityBlock {
	public static final EnumProperty<Direction> FACING = BlockStateProperties.FACING;
	public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

	public NullChestBlock(Properties properties) {
		super(properties);
		this.registerDefaultState(this.stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(OPEN, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, OPEN);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return this.defaultBlockState().setValue(FACING, context.getNearestLookingDirection().getOpposite());
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new NullChestBlockEntity(pos, state);
	}

	/** Обычное открытие (Shift + клик владельца и клик любого другого игрока): окно с 54 слотами. */
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!level.isClientSide() && player instanceof ServerPlayer sp && level instanceof ServerLevel sl
				&& level.getBlockEntity(pos) instanceof MenuProvider provider) {
			sp.openMenu(provider);
			markOpened(sl, pos);
		}
		return InteractionResult.SUCCESS;
	}

	/** Открывает крышку (текстура и звук бочки) и ставит проверку закрытия. */
	public static void markOpened(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof NullChestBlock)) {
			return;
		}
		if (!state.getValue(OPEN)) {
			level.setBlock(pos, state.setValue(OPEN, true), 3);
			level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
		}
		level.scheduleTick(pos, state.getBlock(), 5);
	}

	/** Пока кто-то держит окно этого сундука открытым, крышка остаётся открытой; потом закрывается со звуком. */
	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		BlockEntity be = level.getBlockEntity(pos);
		boolean inUse = false;
		for (ServerPlayer p : level.players()) {
			if (p.containerMenu instanceof ChestMenu menu && menu.getContainer() == be) {
				inUse = true;
				break;
			}
		}
		if (inUse) {
			level.scheduleTick(pos, this, 5);
		} else if (state.getValue(OPEN)) {
			level.setBlock(pos, state.setValue(OPEN, false), 3);
			level.playSound(null, pos, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.5F, level.getRandom().nextFloat() * 0.1F + 0.9F);
		}
	}
}
