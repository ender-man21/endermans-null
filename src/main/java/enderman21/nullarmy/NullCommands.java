package enderman21.nullarmy;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import enderman21.nullarmy.entity.NullWarrior;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

public class NullCommands {
	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
				dispatcher.register(Commands.literal("null")
						// Админские: выдать тотем и призвать воина бесплатно (для тестов)
						.then(Commands.literal("totem")
								.requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
								.then(Commands.literal("give")
										.executes(ctx -> giveTotem(ctx, ctx.getSource().getPlayerOrException()))
										.then(Commands.argument("target", EntityArgument.player())
												.executes(ctx -> giveTotem(ctx, EntityArgument.getPlayer(ctx, "target"))))))
						.then(Commands.literal("summon")
								.requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
								.executes(ctx -> summon(ctx, 1, null))
								.then(Commands.argument("count", IntegerArgumentType.integer(1, 100))
										.executes(ctx -> summon(ctx, IntegerArgumentType.getInteger(ctx, "count"), null))
										.then(Commands.literal("soldier")
												.executes(ctx -> summon(ctx, IntegerArgumentType.getInteger(ctx, "count"), NullWarrior.Rank.SOLDIER)))
										.then(Commands.literal("general")
												.executes(ctx -> summon(ctx, IntegerArgumentType.getInteger(ctx, "count"), NullWarrior.Rank.GENERAL)))
										.then(Commands.literal("wraith")
												.executes(ctx -> summonWraiths(ctx, IntegerArgumentType.getInteger(ctx, "count"))))))
						// Поинты: /null points add|remove <игрок> <количество>
						.then(Commands.literal("points")
								.requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
								.then(Commands.literal("add")
										.then(Commands.argument("target", EntityArgument.player())
												.then(Commands.argument("amount", IntegerArgumentType.integer(1, 100000))
														.executes(ctx -> points(ctx, true)))))
								.then(Commands.literal("remove")
										.then(Commands.argument("target", EntityArgument.player())
												.then(Commands.argument("amount", IntegerArgumentType.integer(1, 100000))
														.executes(ctx -> points(ctx, false))))))
						// Охота: /null hunt <игрок> wraith|hunters [количество], /null hunt stop [игрок]
						.then(Commands.literal("hunt")
								.requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
								.then(Commands.literal("stop")
										.executes(ctx -> huntStop(ctx, null))
										.then(Commands.argument("target", EntityArgument.player())
												.executes(ctx -> huntStop(ctx, EntityArgument.getPlayer(ctx, "target")))))
								.then(Commands.argument("target", EntityArgument.player())
										.then(Commands.literal("wraith")
												.executes(ctx -> hunt(ctx, true, HuntManager.DEFAULT_WRAITHS))
												.then(Commands.argument("count", IntegerArgumentType.integer(1, 20))
														.executes(ctx -> hunt(ctx, true, IntegerArgumentType.getInteger(ctx, "count")))))
										.then(Commands.literal("hunters")
												.executes(ctx -> hunt(ctx, false, 5))
												.then(Commands.argument("count", IntegerArgumentType.integer(1, 50))
														.executes(ctx -> hunt(ctx, false, IntegerArgumentType.getInteger(ctx, "count")))))))
						// Диагностика и сброс (админам)
						.then(Commands.literal("debug")
								.requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
								.executes(NullDebug::report)
								.then(Commands.literal("reset").executes(NullDebug::reset)))
						// Настройки мода (админам): /null config [имя [значение]] и /null config reload
						.then(Commands.literal("config")
								.requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
								.executes(NullCommands::configList)
								.then(Commands.literal("reload").executes(NullCommands::configReload))
								.then(Commands.argument("name", StringArgumentType.word())
										.suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
												NullConfig.options().stream().map(o -> o.name).toList(), builder))
										.executes(NullCommands::configShow)
										.then(Commands.argument("value", StringArgumentType.word())
												.suggests((ctx, builder) -> {
													NullConfig.Option o = NullConfig.find(StringArgumentType.getString(ctx, "name"));
													if (o != null && o.kind.equals("boolean")) {
														return SharedSuggestionProvider.suggest(java.util.List.of("true", "false"), builder);
													}
													return builder.buildFuture();
												})
												.executes(NullCommands::configSet))))
						// Где стоит Purgatory и как до него добраться
						.then(Commands.literal("purgatory")
								.requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
								.executes(NullCommands::purgatory))
						// Босс Purgatory: статус, убить, возродить (пока без самого моба: управляет спавном стражей)
						.then(Commands.literal("jamato")
								.requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_MODERATOR))
								.then(Commands.literal("status").executes(ctx -> jamato(ctx, 0)))
								.then(Commands.literal("kill").executes(ctx -> jamato(ctx, 1)))
								.then(Commands.literal("respawn").executes(ctx -> jamato(ctx, 2))))
						));
	}

	/** /null hunt <игрок> wraith|hunters [количество]: Hunters берутся из генералов армии того, кто пишет команду. */
	private static int hunt(CommandContext<CommandSourceStack> ctx, boolean wraith, int count) throws CommandSyntaxException {
		ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
		int made;
		if (wraith) {
			made = HuntManager.startWraiths(target, count);
		} else {
			ServerPlayer owner = ctx.getSource().getPlayerOrException();
			if (!NullArmy.hasTotem(owner)) {
				ctx.getSource().sendFailure(Component.translatable("message.endermans-null.need_totem"));
				return 0;
			}
			if (owner == target) {
				ctx.getSource().sendFailure(Component.translatable("message.endermans-null.hunt_bad_target"));
				return 0;
			}
			made = HuntManager.startHunters(owner, target, count);
		}
		if (made <= 0) {
			ctx.getSource().sendFailure(Component.translatable(wraith
					? "message.endermans-null.hunt_no_space" : "message.endermans-null.hunt_no_generals"));
			return 0;
		}
		final int total = made;
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.hunt_started",
				target.getName(), total), true);
		return made;
	}

	private static int huntStop(CommandContext<CommandSourceStack> ctx, ServerPlayer target) throws CommandSyntaxException {
		boolean any;
		if (target != null) {
			any = HuntManager.stopTarget(ctx.getSource().getServer(), target.getUUID());
		} else {
			any = HuntManager.stopOwner(ctx.getSource().getPlayerOrException(), false);
		}
		ctx.getSource().sendSuccess(() -> Component.translatable(any
				? "message.endermans-null.hunt_stopped" : "message.endermans-null.hunt_none"), false);
		return any ? 1 : 0;
	}

	private static int jamato(CommandContext<CommandSourceStack> ctx, int action) {
		if (action == 1) {
			enderman21.nullarmy.world.PurgatoryState.setJamatoAlive(false);
			net.minecraft.server.level.ServerLevel nether = ctx.getSource().getServer().getLevel(net.minecraft.world.level.Level.NETHER);
			if (nether != null) {
				enderman21.nullarmy.world.JamatoFight.discardBoss(nether);
			}
		} else if (action == 2) {
			enderman21.nullarmy.world.PurgatoryState.setJamatoAlive(true);
		}
		boolean alive = enderman21.nullarmy.world.PurgatoryState.jamatoAlive();
		ctx.getSource().sendSuccess(() -> Component.translatable(
				alive ? "message.endermans-null.jamato_alive" : "message.endermans-null.jamato_dead"), false);
		return 1;
	}

	private static int purgatory(CommandContext<CommandSourceStack> ctx) {
		enderman21.nullarmy.world.PurgatoryData data = enderman21.nullarmy.world.PurgatoryData.get();
		if (data == null) {
			ctx.getSource().sendFailure(Component.translatable("message.endermans-null.purgatory_missing"));
			return 0;
		}
		int x = enderman21.nullarmy.world.PurgatoryPlacement.x0() + data.entryX;
		int y = data.entryY + 1;
		int z = enderman21.nullarmy.world.PurgatoryPlacement.z0() + data.entryZ;
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.purgatory_where",
				String.valueOf(x), String.valueOf(y), String.valueOf(z),
				String.valueOf(enderman21.nullarmy.world.PurgatoryPlacement.x0()), String.valueOf(enderman21.nullarmy.world.PurgatoryPlacement.z0()),
				String.valueOf(enderman21.nullarmy.world.PurgatoryPlacement.x0() + data.sizeX - 1),
				String.valueOf(enderman21.nullarmy.world.PurgatoryPlacement.z0() + data.sizeZ - 1)), false);
		ctx.getSource().sendSuccess(() -> Component.literal("/execute in minecraft:the_nether run tp @s " + x + " " + y + " " + z), false);
		return 1;
	}

	private static int configList(CommandContext<CommandSourceStack> ctx) {
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.config_header"), false);
		for (NullConfig.Option o : NullConfig.options()) {
			ctx.getSource().sendSuccess(() -> Component.literal(o.name + " = " + o.valueText()), false);
		}
		return NullConfig.options().size();
	}

	private static int configShow(CommandContext<CommandSourceStack> ctx) {
		String name = StringArgumentType.getString(ctx, "name");
		NullConfig.Option o = NullConfig.find(name);
		if (o == null) {
			ctx.getSource().sendFailure(Component.translatable("message.endermans-null.config_unknown", name));
			return 0;
		}
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.config_value",
				o.name, o.valueText(), o.expected()), false);
		return 1;
	}

	private static int configSet(CommandContext<CommandSourceStack> ctx) {
		String name = StringArgumentType.getString(ctx, "name");
		String value = StringArgumentType.getString(ctx, "value");
		NullConfig.Option o = NullConfig.find(name);
		if (o == null) {
			ctx.getSource().sendFailure(Component.translatable("message.endermans-null.config_unknown", name));
			return 0;
		}
		if (!o.set(value)) {
			ctx.getSource().sendFailure(Component.translatable("message.endermans-null.config_bad",
					o.name, value, o.expected()));
			return 0;
		}
		NullConfig.save();
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.config_set",
				o.name, o.valueText()), true);
		return 1;
	}

	private static int configReload(CommandContext<CommandSourceStack> ctx) {
		NullConfig.reload();
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.config_reloaded"), true);
		return 1;
	}

	private static int giveTotem(CommandContext<CommandSourceStack> ctx, ServerPlayer target) throws CommandSyntaxException {
		ItemStack stack = NullArmy.createTotem(target.level().registryAccess());
		NullArmy.ensureArmyId(stack);
		if (!target.getInventory().add(stack) && target.level() instanceof ServerLevel level) {
			// Инвентарь полон: кладём тотем на землю рядом с игроком
			level.addFreshEntity(new ItemEntity(level, target.getX(), target.getY(), target.getZ(), stack));
		}
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.totem_given", target.getDisplayName()), true);
		return 1;
	}

	/** /null points add|remove <игрок> <количество>: поинты первого Тотема Нулла игрока (потолок pointsCap). */
	private static int points(CommandContext<CommandSourceStack> ctx, boolean add) throws CommandSyntaxException {
		ServerPlayer target = EntityArgument.getPlayer(ctx, "target");
		int amount = IntegerArgumentType.getInteger(ctx, "amount");
		if (NullArmy.firstTotem(target).isEmpty()) {
			ctx.getSource().sendFailure(Component.translatable("message.endermans-null.points_no_totem", target.getDisplayName()));
			return 0;
		}
		if (add) {
			NullPoints.add(target, amount);
		} else {
			NullPoints.take(target, amount);
		}
		final int now = NullPoints.get(target);
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.points_changed",
				target.getDisplayName(), now), true);
		return now;
	}

	/** /null summon <количество> wraith: призванные Wraiths служат в армии владельца (изумрудная отделка). */
	private static int summonWraiths(CommandContext<CommandSourceStack> ctx, int count) throws CommandSyntaxException {
		ServerPlayer player = ctx.getSource().getPlayerOrException();
		ItemStack totem = NullArmy.firstTotem(player);
		if (totem.isEmpty()) {
			ctx.getSource().sendFailure(Component.translatable("message.endermans-null.need_totem"));
			return 0;
		}
		String armyId = NullArmy.ensureArmyId(totem);
		int made = 0;
		for (int i = 0; i < count; i++) {
			NullWarrior w = NullArmy.summonWraith(player, armyId, ArmyRegistry.regularCount(armyId) + i);
			if (w == null) {
				break;
			}
			w.setPos(w.getX() + (player.getRandom().nextDouble() - 0.5) * 4.0, w.getY(),
					w.getZ() + (player.getRandom().nextDouble() - 0.5) * 4.0);
			made++;
		}
		final int total = made;
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.summoned", total), false);
		return made;
	}

	/** /null summon [количество] [soldier|general]: без ранга каждый generalEvery-й воин армии становится генералом. */
	private static int summon(CommandContext<CommandSourceStack> ctx, int count, NullWarrior.Rank rank) throws CommandSyntaxException {
		ServerPlayer player = ctx.getSource().getPlayerOrException();
		ItemStack totem = NullArmy.firstTotem(player);
		if (totem.isEmpty()) {
			ctx.getSource().sendFailure(Component.translatable("message.endermans-null.need_totem"));
			return 0;
		}
		String armyId = NullArmy.ensureArmyId(totem);
		int made = 0;
		for (int i = 0; i < count; i++) {
			NullWarrior w = rank == null ? NullArmy.summon(player, armyId) : NullArmy.summon(player, armyId, rank);
			if (w == null) {
				break;
			}
			if (count > 1) {
				// Не одной кучей в одной точке
				w.setPos(w.getX() + (player.getRandom().nextDouble() - 0.5) * 4.0, w.getY(),
						w.getZ() + (player.getRandom().nextDouble() - 0.5) * 4.0);
			}
			made++;
		}
		final int total = made;
		ctx.getSource().sendSuccess(() -> Component.translatable("message.endermans-null.summoned", total), false);
		return made;
	}
}
