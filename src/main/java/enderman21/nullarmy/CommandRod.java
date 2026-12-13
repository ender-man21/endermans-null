package enderman21.nullarmy;

import enderman21.nullarmy.entity.NullWarrior;
import enderman21.nullarmy.network.GiveRodPayload;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/**
 * Удочка-команда: выдаётся удержанием ЛКМ на команде в меню, при использовании один раз выполняет команду и ломается.
 * Одноразовость не держится на прочности: удочка забирается сразу после выполнения, поэтому починить её нельзя.
 */
public final class CommandRod {
	public static final int CALL = 1;
	public static final int BEHAVIOR = 2;
	public static final int COMMANDER_SUMMON = 3;
	public static final int COMMANDER_MODE = 4;
	public static final int FORMATION = 5;

	private static final String TAG = "NullCommand";

	private CommandRod() {
	}

	public static void register() {
		ServerPlayNetworking.registerGlobalReceiver(GiveRodPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (!NullArmy.hasTotem(player)) {
				player.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
				return;
			}
			ItemStack rod = create(player, payload.kind(), payload.arg(), payload.group(), payload.portals());
			if (rod.isEmpty()) {
				return;
			}
			if (!player.getInventory().add(rod)) {
				player.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(player.level(), player.getX(), player.getY() + 0.5, player.getZ(), rod));
			}
		});

		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			CompoundTag tag = tagOf(stack);
			if (tag == null) {
				return InteractionResult.PASS;
			}
			if (!(player instanceof ServerPlayer sp)) {
				// На клиенте просто гасим обычный заброс удочки
				return InteractionResult.SUCCESS;
			}
			if (!tag.getStringOr("Owner", "").equals(sp.getUUID().toString())) {
				sp.sendSystemMessage(Component.translatable("message.endermans-null.rod_not_yours"), true);
				return InteractionResult.FAIL;
			}
			if (!NullArmy.hasTotem(sp)) {
				sp.sendSystemMessage(Component.translatable("message.endermans-null.need_totem"), true);
				return InteractionResult.FAIL;
			}
			run(sp, tag.getIntOr("Kind", 0), tag.getIntOr("Arg", 0), tag.getIntOr("Group", 0), tag.getBooleanOr("Portals", false));
			stack.shrink(1);
			sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.8F, 0.8F + sp.getRandom().nextFloat() * 0.4F);
			return InteractionResult.SUCCESS;
		});
	}

	private static CompoundTag tagOf(ItemStack stack) {
		if (stack.isEmpty() || !stack.is(Items.FISHING_ROD)) {
			return null;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return null;
		}
		CompoundTag tag = data.copyTag();
		return tag.getIntOr(TAG, 0) == 1 ? tag : null;
	}

	private static Component nameOf(int kind, int arg) {
		return switch (kind) {
			case CALL -> arg <= 0 ? Component.translatable("rod.endermans-null.call_all")
					: Component.translatable("rod.endermans-null.call_n", arg);
			case BEHAVIOR -> Component.translatable("rod.endermans-null.behavior",
					Component.translatable(NullWarrior.Behavior.byId(arg).translationKey()));
			case FORMATION -> Component.translatable("rod.endermans-null.formation",
					Component.translatable(NullWarrior.Formation.byId(arg).translationKey()));
			case COMMANDER_SUMMON -> Component.translatable("rod.endermans-null.commander_summon");
			case COMMANDER_MODE -> Component.translatable("rod.endermans-null.commander_mode",
					Component.translatable(NullWarrior.CommanderMode.byId(arg).translationKey()));
			default -> null;
		};
	}

	private static ItemStack create(ServerPlayer player, int kind, int arg, int group, boolean portals) {
		Component name = nameOf(kind, arg);
		if (name == null) {
			return ItemStack.EMPTY;
		}
		ItemStack rod = new ItemStack(Items.FISHING_ROD);
		CompoundTag tag = new CompoundTag();
		tag.putInt(TAG, 1);
		tag.putInt("Kind", kind);
		tag.putInt("Arg", arg);
		tag.putInt("Group", Math.max(0, Math.min(NullArmy.GROUPS, group)));
		tag.putBoolean("Portals", portals);
		tag.putString("Owner", player.getUUID().toString());
		rod.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		rod.set(DataComponents.CUSTOM_NAME, name.copy().withStyle(style -> style.withItalic(false).withColor(0xB45CFF)));
		rod.set(DataComponents.LORE, new ItemLore(List.of(
				Component.translatable("rod.endermans-null.lore").withStyle(style -> style.withItalic(false).withColor(0xAAAAAA)))));
		rod.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		// Для вида: остаётся 1 единица прочности из ванильного максимума
		rod.set(DataComponents.DAMAGE, Math.max(0, rod.getMaxDamage() - 1));
		return rod;
	}

	private static void run(ServerPlayer player, int kind, int arg, int group, boolean portals) {
		switch (kind) {
			case CALL -> ArmyCall.request(player, arg, group, portals);
			case BEHAVIOR -> {
				NullWarrior.Behavior behavior = NullWarrior.Behavior.byId(arg);
				NullArmy.setBehavior(player, behavior, group);
				player.sendSystemMessage(Component.translatable("message.endermans-null.behavior",
						Component.translatable(behavior.translationKey())), true);
			}
			case FORMATION -> {
				NullWarrior.Formation formation = NullWarrior.Formation.byId(arg);
				NullArmy.setFormation(player, formation, group);
				player.sendSystemMessage(Component.translatable("message.endermans-null.formation",
						Component.translatable(formation.translationKey())), true);
			}
			case COMMANDER_SUMMON -> NullArmy.summonCommander(player);
			case COMMANDER_MODE -> NullArmy.setCommanderMode(player, arg);
			default -> {
			}
		}
	}
}
