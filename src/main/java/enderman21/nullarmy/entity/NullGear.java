package enderman21.nullarmy.entity;

import java.util.List;
import java.util.Random;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterial;
import net.minecraft.world.item.equipment.trim.TrimMaterials;
import net.minecraft.world.item.equipment.trim.TrimPattern;
import net.minecraft.world.item.equipment.trim.TrimPatterns;

/** Экипировка и имя воина. Здесь же собраны все обращения к реестрам (чары, отделка). */
public final class NullGear {
	private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
	private static final Random RANDOM = new Random();
	/** Имя командира из лора: девять подчёркиваний. */
	public static final String COMMANDER_NAME = "_________";
	/** Прежнее имя (восемь), которое заменяется у уже созданных командиров. */
	public static final String OLD_COMMANDER_NAME = "________";

	private NullGear() {
	}

	/** Версия экипировки: 5 это trim шлема, штанов и ботинок Netherite у всех, цвет ранга только у нагрудника; 2 это ранги (цвет отделки) и Прочность 3 + Починка на всём, включая щит. */
	public static final int VERSION = 5;

	/** Полная выдача: ранг, экипировка и имя по рангу. */
	public static void equip(NullWarrior warrior, NullWarrior.Rank rank) {
		warrior.setRank(rank);
		if (rank == NullWarrior.Rank.COMMANDER) {
			// Командир втрое крепче рядового
			warrior.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(60.0);
			warrior.setHealth(60.0F);
		}
		refresh(warrior);
		warrior.setCustomName(Component.literal(nameFor(rank)));
		warrior.setCustomNameVisible(true);
	}

	/** JamatoP: ранг командира (булава и блинк-удар), отделка изумруд, здоровье из конфига, имя. */
	public static void equipBoss(NullWarrior boss, double health) {
		equip(boss, NullWarrior.Rank.COMMANDER);
		boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(health);
		boss.setHealth((float) health);
		// По лору он абьюзер багов: на броне сразу три несовместимых защиты
		RegistryAccess registries = boss.level().registryAccess();
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack piece = boss.getItemBySlot(slot);
			enchant(registries, piece, Enchantments.BLAST_PROTECTION, 4);
			enchant(registries, piece, Enchantments.PROJECTILE_PROTECTION, 4);
		}
		boss.setCustomName(Component.literal("JamatoP"));
		boss.setCustomNameVisible(true);
	}

	/** Обновляет экипировку по текущему рангу, не трогая имя (для воинов старых версий мода). */
	public static void refresh(NullWarrior warrior) {
		RegistryAccess registries = warrior.level().registryAccess();
		if (warrior.isSurveying() && !warrior.isAirSurvey()) {
			// Разведчик невидим: снимаем всё, иначе броня и оружие висели бы в воздухе
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
					EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				warrior.setItemSlot(slot, ItemStack.EMPTY);
			}
			warrior.setGearVersion(VERSION);
			return;
		}
		if (warrior.isArmorStripped()) {
			// Полная скрытность: ни брони, ни оружия, пока воин не раскроется
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
					EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				warrior.setItemSlot(slot, ItemStack.EMPTY);
			}
			warrior.setGearVersion(VERSION);
			return;
		}
		if (warrior.isWraith()) {
			// Wraith: незеритовая броня с отделкой Rib на всех частях: алмазной у охотников, изумрудной у призванных
			ResourceKey<TrimMaterial> wraithTrim = warrior.isSummonedWraith() ? TrimMaterials.EMERALD : TrimMaterials.DIAMOND;
			warrior.setItemSlot(EquipmentSlot.HEAD, armor(registries, Items.NETHERITE_HELMET, wraithTrim, TrimPatterns.RIB));
			warrior.setItemSlot(EquipmentSlot.CHEST, armor(registries, Items.NETHERITE_CHESTPLATE, wraithTrim, TrimPatterns.RIB));
			warrior.setItemSlot(EquipmentSlot.LEGS, armor(registries, Items.NETHERITE_LEGGINGS, wraithTrim, TrimPatterns.RIB));
			warrior.setItemSlot(EquipmentSlot.FEET, armor(registries, Items.NETHERITE_BOOTS, wraithTrim, TrimPatterns.RIB));
			giveWeapon(warrior);
			// Трезубец Riptide III в левой руке (у варианта с булавой и элитрами трезубца нет, там щит)
			if (warrior.getWraithLoadout() == NullWarrior.WRAITH_TNT_BOW) {
				giveShield(warrior);
			} else if (warrior.getWraithLoadout() == NullWarrior.WRAITH_MACE_ELYTRA) {
				// Чистый щит без знамени NULL, но зачарованный
				ItemStack plain = new ItemStack(Items.SHIELD);
				enchant(registries, plain, Enchantments.UNBREAKING, 3);
				enchant(registries, plain, Enchantments.MENDING, 1);
				warrior.setItemSlot(EquipmentSlot.OFFHAND, plain);
			} else {
				warrior.setItemSlot(EquipmentSlot.OFFHAND, wraithTrident(registries));
			}
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				warrior.setDropChance(slot, dropChance(warrior));
			}
			warrior.setGearVersion(VERSION);
			return;
		}
		// Цвет ранга только на нагруднике, остальное с отделкой Netherite (босс весь изумрудный)
		ResourceKey<TrimMaterial> chestTrim = warrior.isBoss() ? TrimMaterials.EMERALD : switch (warrior.getRank()) {
			case SOLDIER -> TrimMaterials.NETHERITE;
			case GENERAL -> TrimMaterials.REDSTONE;
			case COMMANDER -> TrimMaterials.QUARTZ;
		};
		ResourceKey<TrimMaterial> trim = warrior.isBoss() ? TrimMaterials.EMERALD : TrimMaterials.NETHERITE;

		warrior.setItemSlot(EquipmentSlot.HEAD, armor(registries, Items.NETHERITE_HELMET, trim));
		warrior.setItemSlot(EquipmentSlot.CHEST, armor(registries, Items.NETHERITE_CHESTPLATE, chestTrim));
		warrior.setItemSlot(EquipmentSlot.LEGS, armor(registries, Items.NETHERITE_LEGGINGS, trim));
		warrior.setItemSlot(EquipmentSlot.FEET, armor(registries, Items.NETHERITE_BOOTS, trim));

		giveWeapon(warrior);
		if (warrior.hasStasis()) {
			warrior.setItemSlot(EquipmentSlot.OFFHAND, stasisTotem());
		} else {
			giveShield(warrior);
		}
		// В полёте (сопровождение, воздушная разведка) элитры остаются на месте нагрудника
		if (warrior.isAirSurvey()) {
			warrior.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
		}

		// Ничего не выпадает при смерти
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			warrior.setDropChance(slot, dropChance(warrior));
		}
		warrior.setGearVersion(VERSION);
	}

	/** Шанс выпадения вещи: из конфига (по умолчанию 0), у босса всегда 0. */
	private static float dropChance(NullWarrior warrior) {
		return warrior.isBoss() ? 0.0F : Math.max(0, Math.min(100, enderman21.nullarmy.NullConfig.gearDropPercent)) / 100.0F;
	}

	/** Лук Wraith: Power V, Flame, Unbreaking III, Mending. */
	public static ItemStack wraithBow(NullWarrior warrior) {
		RegistryAccess registries = warrior.level().registryAccess();
		ItemStack bow = new ItemStack(Items.BOW);
		enchant(registries, bow, Enchantments.POWER, 5);
		enchant(registries, bow, Enchantments.FLAME, 1);
		enchant(registries, bow, Enchantments.UNBREAKING, 3);
		enchant(registries, bow, Enchantments.MENDING, 1);
		return bow;
	}

	/** Трезубец Wraith: Riptide III, Impaling V, Прочность III, Починка. */
	private static ItemStack wraithTrident(RegistryAccess registries) {
		ItemStack trident = new ItemStack(Items.TRIDENT);
		enchant(registries, trident, Enchantments.RIPTIDE, 3);
		enchant(registries, trident, Enchantments.IMPALING, 5);
		enchant(registries, trident, Enchantments.UNBREAKING, 3);
		enchant(registries, trident, Enchantments.MENDING, 1);
		return trident;
	}

	/** Щит NULL в левую руку. */
	public static void giveShield(NullWarrior warrior) {
		if (warrior.isArmorStripped()) {
			return;
		}
		RegistryAccess registries = warrior.level().registryAccess();
		ItemStack shield = nullShield(registries);
		enchant(registries, shield, Enchantments.UNBREAKING, 3);
		enchant(registries, shield, Enchantments.MENDING, 1);
		warrior.setItemSlot(EquipmentSlot.OFFHAND, shield);
	}

	/** Тотем для вида в руке воина: без компонента защиты от смерти, чтобы ваниль его не расходовала (стазис обрабатывает сам воин). */
	public static ItemStack stasisTotem() {
		ItemStack totem = new ItemStack(Items.TOTEM_OF_UNDYING);
		totem.remove(DataComponents.DEATH_PROTECTION);
		return totem;
	}

	/**
	 * Оружие в основной руке: булава с Wind Burst только у командира в режиме Lead и пока она «достана»,
	 * иначе меч (после удара булавой по одиночной цели командир берёт меч).
	 */
	public static void giveWeapon(NullWarrior warrior) {
		if (warrior.isArmorStripped()) {
			return;
		}
		RegistryAccess registries = warrior.level().registryAccess();
		ItemStack weapon;
		if ((warrior.usesMace() && warrior.isMaceDrawn())
				|| (warrior.isWraith() && warrior.isMaceDrawn() && warrior.getWraithLoadout() != NullWarrior.WRAITH_TNT_BOW)) {
			weapon = new ItemStack(Items.MACE);
			enchant(registries, weapon, Enchantments.WIND_BURST, 1);
		} else {
			weapon = new ItemStack(Items.NETHERITE_SWORD);
			enchant(registries, weapon, Enchantments.SHARPNESS, 5);
		}
		enchant(registries, weapon, Enchantments.UNBREAKING, 3);
		enchant(registries, weapon, Enchantments.MENDING, 1);
		warrior.setItemSlot(EquipmentSlot.MAINHAND, weapon);
	}

	/** Оружие босса: 0 меч, 1 топор (ломает щит), 2 булава с Breach (после ветрового заряда). */
	public static void giveBossWeapon(NullWarrior boss, int kind) {
		RegistryAccess registries = boss.level().registryAccess();
		ItemStack weapon;
		if (kind == 1) {
			weapon = new ItemStack(Items.NETHERITE_AXE);
			enchant(registries, weapon, Enchantments.SHARPNESS, 5);
		} else if (kind == 2) {
			weapon = new ItemStack(Items.MACE);
			enchant(registries, weapon, Enchantments.BREACH, 4);
		} else {
			weapon = new ItemStack(Items.NETHERITE_SWORD);
			enchant(registries, weapon, Enchantments.SHARPNESS, 5);
		}
		enchant(registries, weapon, Enchantments.UNBREAKING, 3);
		enchant(registries, weapon, Enchantments.MENDING, 1);
		boss.setItemSlot(EquipmentSlot.MAINHAND, weapon);
	}

	/** Знамя NULL с лора: белое знамя и 11 слоёв узора (по порядку нанесения). */
	private static ItemStack nullShield(RegistryAccess registries) {
		ItemStack shield = new ItemStack(Items.SHIELD);
		HolderLookup.RegistryLookup<BannerPattern> patterns = registries.lookupOrThrow(Registries.BANNER_PATTERN);
		List<BannerPatternLayers.Layer> layers = List.of(
				layer(patterns, BannerPatterns.STRIPE_SMALL, DyeColor.BLACK),
				layer(patterns, BannerPatterns.BRICKS, DyeColor.LIGHT_GRAY),
				layer(patterns, BannerPatterns.STRIPE_DOWNRIGHT, DyeColor.BLACK),
				layer(patterns, BannerPatterns.GRADIENT, DyeColor.BLACK),
				layer(patterns, BannerPatterns.GRADIENT_UP, DyeColor.BLACK),
				layer(patterns, BannerPatterns.RHOMBUS_MIDDLE, DyeColor.BLACK),
				layer(patterns, BannerPatterns.SQUARE_BOTTOM_RIGHT, DyeColor.BLACK),
				layer(patterns, BannerPatterns.SQUARE_TOP_LEFT, DyeColor.BLACK),
				layer(patterns, BannerPatterns.CURLY_BORDER, DyeColor.BLACK),
				layer(patterns, BannerPatterns.BORDER, DyeColor.BLACK),
				layer(patterns, BannerPatterns.CIRCLE_MIDDLE, DyeColor.WHITE));
		shield.set(DataComponents.BASE_COLOR, DyeColor.WHITE);
		shield.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers(layers));
		return shield;
	}

	private static BannerPatternLayers.Layer layer(HolderLookup.RegistryLookup<BannerPattern> patterns,
			ResourceKey<BannerPattern> key, DyeColor color) {
		return new BannerPatternLayers.Layer(patterns.getOrThrow(key), color);
	}

	/** Имя по рангу: у солдата случайное, у генерала _случайное_ (11 знаков), у командира восемь подчёркиваний. */
	public static String nameFor(NullWarrior.Rank rank) {
		return switch (rank) {
			case SOLDIER -> randomName();
			case GENERAL -> "_" + randomString(11) + "_";
			case COMMANDER -> COMMANDER_NAME;
		};
	}

	private static ItemStack armor(RegistryAccess registries, Item item, ResourceKey<TrimMaterial> trimMaterial) {
		return armor(registries, item, trimMaterial, TrimPatterns.FLOW);
	}

	private static ItemStack armor(RegistryAccess registries, Item item, ResourceKey<TrimMaterial> trimMaterial,
			ResourceKey<TrimPattern> patternKey) {
		ItemStack stack = new ItemStack(item);
		enchant(registries, stack, Enchantments.PROTECTION, 4);
		enchant(registries, stack, Enchantments.UNBREAKING, 3);
		enchant(registries, stack, Enchantments.MENDING, 1);

		Holder<TrimMaterial> material = registries.lookupOrThrow(Registries.TRIM_MATERIAL).getOrThrow(trimMaterial);
		Holder<TrimPattern> pattern = registries.lookupOrThrow(Registries.TRIM_PATTERN).getOrThrow(patternKey);
		stack.set(DataComponents.TRIM, new ArmorTrim(material, pattern));
		return stack;
	}

	private static void enchant(RegistryAccess registries, ItemStack stack, ResourceKey<Enchantment> key, int level) {
		HolderLookup.RegistryLookup<Enchantment> lookup = registries.lookupOrThrow(Registries.ENCHANTMENT);
		stack.enchant(lookup.getOrThrow(key), level);
	}

	private static final String[] NAME_WORDS = {"Glowstone", "Jobapple", "Robert", "Cobalt", "Pixel", "Shadow", "Cactus",
			"Netherite", "Zombie", "Creeper", "Wolf", "Frost", "Blaze", "Ender", "Lava", "Mango", "Turtle", "Ghost", "Ninja",
			"Panda", "Redstone", "Ice", "Storm", "Dragon", "Night", "Sky", "Rocket", "Hunter", "Silver", "Iron", "Tiger",
			"Mine", "Craft", "Block", "Diamond", "Echo", "Toast", "Pickle", "Fox", "Bee"};

	/** Ник Wraith как у настоящего игрока: слово или пара слов, цифры, иногда в нижнем регистре или с подчёркиванием. */
	public static String wraithName() {
		String a = NAME_WORDS[RANDOM.nextInt(NAME_WORDS.length)];
		String b = NAME_WORDS[RANDOM.nextInt(NAME_WORDS.length)];
		int roll = RANDOM.nextInt(6);
		return switch (roll) {
			case 0 -> a + (10 + RANDOM.nextInt(990));
			case 1 -> a + b;
			case 2 -> (a + b).toLowerCase() + RANDOM.nextInt(100);
			case 3 -> a + "_" + b;
			case 4 -> a.toLowerCase() + (RANDOM.nextInt(9000) + 100);
			default -> a + b + RANDOM.nextInt(10);
		};
	}

	/** Имя-мешанина из букв и цифр, как у Null'ов из лора. */
	public static String randomName() {
		return randomString(8 + RANDOM.nextInt(9));
	}

	private static String randomString(int length) {
		StringBuilder sb = new StringBuilder(length);
		for (int i = 0; i < length; i++) {
			sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
		}
		return sb.toString();
	}
}
