package enderman21.nullarmy;

import enderman21.nullarmy.block.NullChestBlock;
import enderman21.nullarmy.block.NullChestBlockEntity;
import enderman21.nullarmy.block.WorkPostBlock;
import java.util.Set;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** Блоки мода: Сундук Нулла (блок, предмет и блок-сущность с инвентарём). */
public final class ModBlocks {
	private static final ResourceKey<Block> NULL_CHEST_KEY = ResourceKey.create(Registries.BLOCK, EndermanSNull.id("null_chest"));
	private static final ResourceKey<Item> NULL_CHEST_ITEM_KEY = ResourceKey.create(Registries.ITEM, EndermanSNull.id("null_chest"));

	public static final Block NULL_CHEST = Registry.register(BuiltInRegistries.BLOCK, NULL_CHEST_KEY,
			new NullChestBlock(BlockBehaviour.Properties.of().setId(NULL_CHEST_KEY).strength(2.5F).sound(SoundType.WOOD)));

	public static final Item NULL_CHEST_ITEM = Registry.register(BuiltInRegistries.ITEM, NULL_CHEST_ITEM_KEY,
			new BlockItem(NULL_CHEST, new Item.Properties().setId(NULL_CHEST_ITEM_KEY).useBlockDescriptionPrefix()));

	public static final BlockEntityType<NullChestBlockEntity> NULL_CHEST_ENTITY = Registry.register(
			BuiltInRegistries.BLOCK_ENTITY_TYPE, EndermanSNull.id("null_chest"),
			new BlockEntityType<>(NullChestBlockEntity::new, Set.of(NULL_CHEST)));

	/** Рабочие посты по профессии: индекс job - 1 (дерево, шахта, ферма). */
	private static final String[] POST_NAMES = {"lumber_post", "", "farm_post", "build_post"};
	public static final Block[] POST_BLOCKS = new Block[4];
	public static final Item[] POST_ITEMS = new Item[4];

	static {
		for (int i = 0; i < 4; i++) {
			if (i == 0 || i == 1) {
				continue; // 1 лесорубка (отключена), 2 шахта (удалена)
			}
			ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, EndermanSNull.id(POST_NAMES[i]));
			ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, EndermanSNull.id(POST_NAMES[i]));
			SoundType sound = i >= 2 ? SoundType.WOOD : SoundType.STONE;
			Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey,
					new WorkPostBlock(i + 1, BlockBehaviour.Properties.of().setId(blockKey).strength(2.5F).sound(sound)));
			POST_BLOCKS[i] = block;
			POST_ITEMS[i] = Registry.register(BuiltInRegistries.ITEM, itemKey,
					new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		}
	}

	private ModBlocks() {
	}

	/** Вызов заставляет загрузить класс и зарегистрировать всё выше. */
	public static void register() {
	}
}
