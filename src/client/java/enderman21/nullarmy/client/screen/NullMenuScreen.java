package enderman21.nullarmy.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import enderman21.nullarmy.NullArmy;
import enderman21.nullarmy.NullConfig;
import enderman21.nullarmy.client.ClientCommanderState;
import enderman21.nullarmy.entity.NullWarrior;
import enderman21.nullarmy.network.CallArmyPayload;
import enderman21.nullarmy.network.CannonPayload;
import enderman21.nullarmy.network.GiveRodPayload;
import enderman21.nullarmy.network.HuntStartPayload;
import enderman21.nullarmy.network.HuntStatePayload;
import enderman21.nullarmy.network.CommanderRequestPayload;
import enderman21.nullarmy.network.DismissCommanderPayload;
import enderman21.nullarmy.network.SetCommanderModePayload;
import enderman21.nullarmy.network.SetCommanderOptionPayload;
import enderman21.nullarmy.network.StealthPayload;
import enderman21.nullarmy.network.SetModePayload;
import enderman21.nullarmy.network.SummonCommanderPayload;
import enderman21.nullarmy.network.SummonPayload;
import enderman21.nullarmy.network.ArmyListPayload;
import enderman21.nullarmy.network.BaseActionPayload;
import enderman21.nullarmy.network.RenameGroupPayload;
import enderman21.nullarmy.network.SetGroupPayload;
import enderman21.nullarmy.network.SetSelectionPayload;
import enderman21.nullarmy.network.SetStasisPayload;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Меню армии (открывается кейбиндом, обычный экран со свободным курсором, всё кликается; Esc или ПКМ закрывают).
 * Три раздела справа сверху:
 * Атака: поведение и командир.
 * Перемещение: радиальный выбор расположения (следовать, за курсором, держать), формация, дистанция (колёсико),
 * «Позвать Нулл» (все или 1 / 5 / 10 воинов) и «Rest» (отправить армию на склад; Shift+клик строит склад заново).
 * Разное: пока пусто (база, подгруппы).
 */
public class NullMenuScreen extends Screen {
	private enum Section {
		COMMANDER("screen.endermans-null.tab.commander", Items.NETHERITE_HELMET),
		ATTACK("screen.endermans-null.tab.attack", Items.NETHERITE_SWORD),
		MOVE("screen.endermans-null.tab.move", Items.ENDER_EYE),
		WEAPONS("screen.endermans-null.tab.weapons", Items.WITHER_SKELETON_SKULL),
		MISC("screen.endermans-null.tab.misc", Items.GOAT_HORN);

		final String key;
		final Item icon;

		Section(String key, Item icon) {
			this.key = key;
			this.icon = icon;
		}
	}

	private static final int DEAD_ZONE = 18;
	private static final int RING_RADIUS = 118;
	private static final int RADIUS = 56;
	private static final int COLUMN_EDGE = 150;
	private static final int ROW_HEIGHT = 16;
	private static final int TAB_W = 84;
	private static final int TAB_H = 22;
	private static final int TAB_GAP = 4;
	private static final int PANEL_HALF = 74;
	/** Пресеты зова: сколько воинов позвать (самых дальних). */
	private static final int[] CALL_PRESETS = {1, 5, 10};
	/** Переключатель зова: false жемчуги, true портал-страйк (запоминается на сессию). */
	private static boolean portalMode;
	private boolean hoverPortalToggle;
	private boolean hoverGenCrossbow;
	/** Пресеты призыва: сколько воинов призвать. */
	private static final int[] SUMMON_PRESETS = {1, 5, 10};

	// Охота Hunters (состояние приходит с сервера)
	private static List<String> huntNames = List.of();
	private static String huntTargetName = "";
	private static int huntCount = 5;
	private static boolean huntActive;
	private static String huntActiveTarget = "";
	private static int huntAlive;
	private static int huntDistance = -1;

	public static void applyHunt(HuntStatePayload payload) {
		huntNames = payload.names();
		huntActive = payload.active();
		huntActiveTarget = payload.target();
		huntAlive = payload.alive();
		huntDistance = payload.distance();
		if (huntActive && !huntActiveTarget.isEmpty()) {
			huntTargetName = huntActiveTarget;
		} else if (!huntNames.contains(huntTargetName)) {
			huntTargetName = huntNames.isEmpty() ? "" : huntNames.get(0);
		}
	}

	/** Что под курсором в панели Hunt: 0 ник цели, 1 минус, 2 плюс, 3 старт/стоп, -1 ничего. */
	private int hoverHunt = -1;
	/** Настройка командира под курсором (0..3), -1 ничего. */
	private int hoverOption = -1;
	private int refreshTicks;

	@Override
	public void tick() {
		super.tick();
		// Расстояние до цели обновляется раз в секунду, пока открыт раздел Attack
		if (section == Section.ATTACK && ++refreshTicks >= 20) {
			refreshTicks = 0;
			ClientPlayNetworking.send(new HuntStartPayload("", -1));
		} else if (section == Section.COMMANDER && ++refreshTicks >= 20) {
			// Состояние командира (здоровье, расстояние) обновляется раз в секунду
			refreshTicks = 0;
			ClientPlayNetworking.send(new CommanderRequestPayload());
		}
		// Weapons: пока зажата кнопка огня, подтверждаем серверу каждые 4 тика; иначе раз в секунду узнаём заряд
		if (section == Section.WEAPONS) {
			if (cannonHeld) {
				if (++cannonBeat >= 4) {
					cannonBeat = 0;
					sendFire();
				}
			} else if (++cannonRefresh >= 20) {
				cannonRefresh = 0;
				ClientPlayNetworking.send(new CannonPayload(0));
			}
		}
	}

	/** Состояние пушки (заряд в тысячных, идёт ли огонь, разрешена ли на сервере). */
	private static int cannonCharge = 1000;
	private static boolean cannonFiring;
	private static boolean cannonEnabled = true;
	private boolean cannonHeld;
	private boolean hoverCannon;
	private int cannonBeat;
	private int cannonRefresh;

	private static int bombCharge = 1000;
	private boolean hoverSwitch;
	/** Выбранное оружие: 0 Orbital Wither Cannon, 1 Minecart bombing. */
	private static int weapon;

	public static void applyCannon(int charge, boolean firing, boolean enabled, boolean atBase, int bomb) {
		bombCharge = Math.max(0, Math.min(1000, bomb));
		cannonCharge = Math.max(0, Math.min(1000, charge));
		cannonFiring = firing;
		cannonEnabled = enabled;
		cannonAtBase = atBase;
	}

	private static boolean cannonAtBase = true;
	/** Ручной режим: цель задаётся координатами, а не взглядом. */
	private static boolean cannonManual;
	private static final String[] CANNON_COORDS = {"", "", ""};
	/** Какое поле координат сейчас вводится (0 X, 1 Y, 2 Z), -1 никакое. */
	private int cannonField = -1;
	private int hoverCannonMode = -1;
	private int hoverCannonField = -1;
	private boolean hoverCannonHere;

	private static Integer parseCoord(String text) {
		try {
			int v = Integer.parseInt(text.trim());
			return Math.abs(v) <= 30_000_000 ? v : null;
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static boolean coordsReady() {
		return parseCoord(CANNON_COORDS[0]) != null && parseCoord(CANNON_COORDS[1]) != null && parseCoord(CANNON_COORDS[2]) != null;
	}

	private void fillHere() {
		if (this.minecraft != null && this.minecraft.player != null) {
			net.minecraft.core.BlockPos p = this.minecraft.player.blockPosition();
			CANNON_COORDS[0] = String.valueOf(p.getX());
			CANNON_COORDS[1] = String.valueOf(p.getY());
			CANNON_COORDS[2] = String.valueOf(p.getZ());
		}
	}

	/** Отправляет «огонь»: по координатам в ручном режиме, иначе по взгляду. */
	private void sendFire() {
		sendFire(false);
	}

	private void sendFire(boolean bomb) {
		if (cannonManual) {
			if (coordsReady()) {
				ClientPlayNetworking.send(new CannonPayload(bomb ? 5 : 3, parseCoord(CANNON_COORDS[0]), parseCoord(CANNON_COORDS[1]), parseCoord(CANNON_COORDS[2])));
			}
		} else {
			ClientPlayNetworking.send(new CannonPayload(bomb ? 4 : 1));
		}
	}

	private void clickWeapons() {
		if (hoverSwitch) {
			weapon = 1 - weapon;
			cannonField = -1;
			return;
		}
		if (hoverCannonMode >= 0) {
			cannonManual = hoverCannonMode == 1;
			cannonField = -1;
			if (cannonManual && CANNON_COORDS[0].isEmpty() && CANNON_COORDS[1].isEmpty() && CANNON_COORDS[2].isEmpty()) {
				fillHere();
			}
			return;
		}
		if (hoverCannonHere) {
			fillHere();
			return;
		}
		if (hoverCannonField >= 0) {
			cannonField = hoverCannonField;
			return;
		}
		cannonField = -1;
		if (hoverCannon && cannonEnabled && (weapon == 0 ? cannonCharge : bombCharge) >= 1000 && (!cannonManual || coordsReady())) {
			sendFire(weapon == 1);
		}
	}

	// Память клиента между открытиями (сервер хранит настоящие значения)
	private static Section section = Section.MOVE;
	private static int currentFormation = 0;
	private static int currentBehavior = 1;
	private static NullWarrior.Mode currentMode = NullWarrior.Mode.FOLLOW;
	private static int distance = NullArmy.DEFAULT_DISTANCE;

	/** Кому адресованы приказы: 0 вся армия, 1..3 подгруппа. */
	private static int targetGroup = 0;
	private static List<ArmyListPayload.WarriorInfo> roster = List.of();
	private static boolean baseExists;
	private static boolean baseHere;
	private static int points;
	private static int stasisCost;
	private static int baseX;
	private static int baseY;
	private static int baseZ;

	/** Горячая клавиша «Позвать Нулл»: count воинов (0 это все), группа и жемчуг/порталы как выбрано в меню. */
	public static void hotkeyCall(int count) {
		ClientPlayNetworking.send(new CallArmyPayload(count, targetGroup, portalMode));
	}

	/** Горячая клавиша: следующее поведение армии по кругу. Возвращает его название для подсказки. */
	public static Component hotkeyNextBehavior() {
		NullWarrior.Behavior[] all = NullWarrior.Behavior.values();
		currentBehavior = (currentBehavior + 1) % all.length;
		ClientPlayNetworking.send(new SetModePayload(-1, -1, -1, currentBehavior, flags(false)));
		return Component.translatable(all[currentBehavior].translationKey());
	}

	private static int flags(boolean relocate) {
		return (relocate ? 1 : 0) | (targetGroup << 1);
	}

	/** Список воинов и склад с сервера. */
	private static List<Integer> armyStats = List.of();

	private static int stat(int i) {
		return i < armyStats.size() ? armyStats.get(i) : 0;
	}

	private static List<String> groupNames = List.of();
	/** Цвета подгрупп: 0 (без группы) и 1..8. */
	private static final int[] GROUP_COLORS = {0xFF8A8A99, 0xFFC27A7A, 0xFFC29A6A, 0xFFBFB06A, 0xFF8FB8A0, 0xFF6AB4B4, 0xFF7A9AD0, 0xFFA07AD0, 0xFFB88AA8};

	public static void applyGroupNames(List<String> names) {
		groupNames = names;
	}

	/** Имя подгруппы: заданное игроком или «Группа N». */
	private static String groupName(int g) {
		String custom = g >= 0 && g < groupNames.size() ? groupNames.get(g) : "";
		if (g == 0) {
			return Component.translatable("screen.endermans-null.orders.all").getString();
		}
		return custom == null || custom.isEmpty() ? Component.translatable("screen.endermans-null.group_default", g).getString() : custom;
	}

	/** Сколько воинов в подгруппе (по статистике армии, 0 это без группы). */
	private static int groupCount(int g) {
		return g == 0 ? stat(7) : (g <= 3 ? stat(3 + g) : stat(8 + g));
	}

	/** Переименование подгруппы: ввод с клавиатуры в самом меню. */
	private static boolean renaming;
	private static String renameBuffer = "";
	private static int renameGroup;
	private boolean hoverRename;
	private boolean hoverAssignFree;

	public static void applyList(ArmyListPayload payload) {
		armyStats = payload.stats();
		roster = payload.warriors();
		baseExists = payload.baseExists();
		baseHere = payload.baseHere();
		baseX = payload.bx();
		baseY = payload.by();
		baseZ = payload.bz();
		points = payload.points();
		stasisCost = payload.stasisCost();
		java.util.Set<Integer> alive = new java.util.HashSet<>();
		for (ArmyListPayload.WarriorInfo w : roster) {
			alive.add(w.id());
		}
		rosterSel.retainAll(alive);
	}

	/** Выбранные в списке воины (id сущностей). */
	private static final java.util.Set<Integer> rosterSel = new java.util.LinkedHashSet<>();

	// Наведение (считается при отрисовке, применяется по клику)
	private int hoverTarget = -1;
	private int hoverRow = -1;
	private int hoverRowGroup;
	private boolean hoverStasisBtn;
	private boolean hoverUnits;
	private boolean hoverSelGroup;
	private boolean hoverClearGroups;
	/** Призыв: ранг карточки (0 солдат, 1 генерал) и номер пресета под курсором, -1 ничего. */
	private int hoverSummonRank = -1;
	private int hoverSummonPreset = -1;
	private boolean hoverBaseRemove;
	private boolean hoverHqGive;
	private int listScroll;
	private int hoverTab = -1;
	/** Радиальный выбор: 0 вверх (следовать), 1 вправо (держать), 4 диагональ (за курсором), 6 влево (преследовать), 7 вниз (разбегаться), -1 ничего. */
	private int selected = -1;
	private int hoverFormation = -1;
	/** Кнопки скрытности: 0 красться, 1 засада, 2 полная, 3 раскрыться, -1 ничего. */
	private int hoverStealth = -1;
	/** Включённая скрытность (0 нет, 1..3). */
	private static int currentStealth = 0;
	private int hoverBehavior = -1;
	/** -2 переключатель командира, 0..2 режим командира, -1 ничего. */
	private int hoverCommander = -1;
	private int hoverCmdBehavior = -1;
	/** -1 ничего, 0 кнопка «позвать всех», 1..3 пресеты. */
	private int hoverCall = -1;
	private boolean hoverRest;
	private boolean distanceChanged;

	/** Настоящие настройки армии с сервера (приходят после открытия меню). */
	public static void applyState(int mode, int formation, int behavior, int dist) {
		NullWarrior.Mode m = NullWarrior.Mode.byId(mode);
		currentMode = (m == NullWarrior.Mode.GUARD || m == NullWarrior.Mode.ATTACK) ? NullWarrior.Mode.FOLLOW : m;
		currentFormation = Math.max(0, Math.min(NullWarrior.Formation.values().length - 1, formation));
		currentBehavior = Math.max(0, Math.min(NullWarrior.Behavior.values().length - 1, behavior));
		distance = Math.max(NullArmy.MIN_DISTANCE, Math.min(NullArmy.MAX_DISTANCE, dist));
	}

	/** Иконка предмета 16x16 (единственное место, где меню рисует предметы). */
	private void drawIcon(GuiGraphicsExtractor graphics, Item item, int x, int y) {
		graphics.item(new ItemStack(item), x, y);
	}

	public NullMenuScreen() {
		super(Component.empty());
		// Узнаём у сервера, есть ли командир и в каком он режиме
		ClientPlayNetworking.send(new CommanderRequestPayload());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---- геометрия ----

	private int tabX(int index) {
		int n = Section.values().length;
		return this.width - 28 - n * TAB_W - (n - 1) * TAB_GAP + index * (TAB_W + TAB_GAP);
	}

	private int tabY() {
		return 10;
	}

	/** Центр правой колонки блоков «Позвать Нулл» и «Rest» в разделе перемещения. */
	private int rightCenterX() {
		return this.width / 2 + COLUMN_EDGE + 70;
	}

	private int leftCenterX() {
		return this.width / 2 - COLUMN_EDGE - 70;
	}

	private int blockTop() {
		return this.height / 2 - 40;
	}

	// кнопки правой колонки: большая «Позвать Нулл», ряд пресетов, «Rest»
	private int callY1() {
		return blockTop();
	}

	private int presetY1() {
		return callY1() + 26;
	}

	private int restY1() {
		return presetY1() + 18 + 14;
	}

	// ---- ввод ----

	// Удержание ЛКМ на команде выдаёт удочку-команду; короткий клик выполняет команду как раньше (на отпускании)
	private static final long ROD_HOLD_MS = 600;
	private int[] holdRod;
	private long holdStart;
	private boolean holdShift;
	private boolean holdFired;

	/** Команда под курсором, которую можно получить удочкой: {kind, arg}, иначе null. */
	private int[] rodUnderCursor() {
		switch (section) {
			case MOVE -> {
				if (hoverStealth >= 0 || hoverRest || hoverPortalToggle) {
					return null;
				}
				if (hoverCall == 0) {
					return new int[] {1, 0};
				}
				if (hoverCall >= 1 && hoverCall <= CALL_PRESETS.length) {
					return new int[] {1, CALL_PRESETS[hoverCall - 1]};
				}
				if (hoverFormation >= 0) {
					return new int[] {5, hoverFormation};
				}
			}
			case ATTACK -> {
				if (hoverHunt < 0 && hoverBehavior >= 0) {
					return new int[] {2, hoverBehavior};
				}
			}
			case COMMANDER -> {
				if (hoverCommander == -2) {
					return new int[] {3, 0};
				}
				if (hoverCommander >= 0 && ClientCommanderState.exists) {
					return new int[] {4, hoverCommander};
				}
			}
			default -> {
			}
		}
		return null;
	}

	/** Следит за удержанием ЛКМ: рисует полоску у курсора и по истечении времени просит у сервера удочку. */
	private void tickHold(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		if (holdRod == null || holdFired) {
			return;
		}
		if (!java.util.Arrays.equals(holdRod, rodUnderCursor())) {
			holdRod = null;
			return;
		}
		long elapsed = System.currentTimeMillis() - holdStart;
		if (elapsed >= ROD_HOLD_MS) {
			holdFired = true;
			ClientPlayNetworking.send(new GiveRodPayload(holdRod[0], holdRod[1], targetGroup, portalMode));
			return;
		}
		if (elapsed > 250) {
			int w = (int) (28 * (elapsed - 250) / (double) (ROD_HOLD_MS - 250));
			graphics.fill(mouseX + 8, mouseY + 12, mouseX + 36, mouseY + 15, 0xAA201030);
			graphics.fill(mouseX + 8, mouseY + 12, mouseX + 8 + w, mouseY + 15, 0xFFA07AD0);
		}
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && cannonHeld) {
			cannonHeld = false;
			ClientPlayNetworking.send(new CannonPayload(2));
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && holdRod != null) {
			int[] started = holdRod;
			boolean fired = holdFired;
			holdRod = null;
			if (!fired && java.util.Arrays.equals(started, rodUnderCursor())) {
				switch (section) {
					case MOVE -> clickMove(holdShift);
					case COMMANDER -> clickCommander();
					case ATTACK -> clickAttack(holdShift);
					default -> {
					}
				}
			}
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (renaming) {
			return true;
		}
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			this.onClose();
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return super.mouseClicked(event, doubleClick);
		}
		if (hoverTarget >= 0) {
			targetGroup = hoverTarget;
			return true;
		}
		if (hoverRename && targetGroup > 0) {
			renaming = true;
			renameGroup = targetGroup;
			String custom = targetGroup < groupNames.size() ? groupNames.get(targetGroup) : "";
			renameBuffer = custom == null ? "" : custom;
			return true;
		}
		if (hoverTab >= 0) {
			section = Section.values()[hoverTab];
			if (section == Section.MISC || section == Section.ATTACK || section == Section.COMMANDER) {
				ClientPlayNetworking.send(new CommanderRequestPayload());
			}
			if (section == Section.WEAPONS) {
				cannonRefresh = 0;
				ClientPlayNetworking.send(new CannonPayload(0));
			}
			return true;
		}
		int[] rod = rodUnderCursor();
		if (rod != null) {
			// Решаем на отпускании: клик это команда, удержание это удочка
			holdRod = rod;
			holdStart = System.currentTimeMillis();
			holdShift = event.hasShiftDown();
			holdFired = false;
			return true;
		}
		switch (section) {
			case MOVE -> clickMove(event.hasShiftDown());
			case COMMANDER -> clickCommander();
			case ATTACK -> clickAttack(event.hasShiftDown());
			case MISC -> clickMisc(event.hasShiftDown());
			case WEAPONS -> clickWeapons();
		}
		return true;
	}

	private void clickMove(boolean shift) {
		if (hoverStealth >= 0) {
			int level = hoverStealth < 3 ? hoverStealth + 1 : 0;
			currentStealth = level;
			ClientPlayNetworking.send(new StealthPayload(level, targetGroup));
			return;
		}
		if (hoverRest) {
			currentMode = NullWarrior.Mode.REST;
			ClientPlayNetworking.send(new SetModePayload(NullWarrior.Mode.REST.ordinal(), -1, -1, -1, flags(shift)));
			return;
		}
		if (hoverPortalToggle) {
			portalMode = !portalMode;
			return;
		}
		if (hoverCall == 0) {
			ClientPlayNetworking.send(new CallArmyPayload(0, targetGroup, portalMode));
			return;
		}
		if (hoverCall >= 1 && hoverCall <= CALL_PRESETS.length) {
			ClientPlayNetworking.send(new CallArmyPayload(CALL_PRESETS[hoverCall - 1], targetGroup, portalMode));
			return;
		}
		if (hoverFormation >= 0) {
			currentFormation = hoverFormation;
			ClientPlayNetworking.send(new SetModePayload(-1, -1, hoverFormation, -1, flags(false)));
			return;
		}
		NullWarrior.Mode mode = switch (selected) {
			case 0 -> NullWarrior.Mode.FOLLOW;
			case 1 -> NullWarrior.Mode.HOLD;
			case 4 -> NullWarrior.Mode.CURSOR;
			case 6 -> NullWarrior.Mode.CHASE;
			case 7 -> NullWarrior.Mode.SCATTER;
			default -> null;
		};
		if (mode != null) {
			currentMode = mode;
			ClientPlayNetworking.send(new SetModePayload(mode.ordinal(), -1, -1, -1, flags(false)));
		}
	}

	private void clickMisc(boolean shift) {
		if (hoverGenCrossbow) {
			boolean on = (ClientCommanderState.options & 64) == 0;
			ClientCommanderState.options = on ? (ClientCommanderState.options | 64) : (ClientCommanderState.options & ~64);
			ClientPlayNetworking.send(new SetCommanderOptionPayload(20, on));
			return;
		}
		if (hoverSummonRank >= 0 && hoverSummonPreset >= 0) {
			ClientPlayNetworking.send(new SummonPayload(hoverSummonRank, SUMMON_PRESETS[hoverSummonPreset]));
			return;
		}
		if (hoverStasisBtn && !rosterSel.isEmpty()) {
			boolean anyOff = false;
			for (ArmyListPayload.WarriorInfo w : roster) {
				if (rosterSel.contains(w.id()) && !w.stasis()) {
					anyOff = true;
				}
			}
			ClientPlayNetworking.send(new SetSelectionPayload(new java.util.ArrayList<>(rosterSel), 1, anyOff ? 1 : 0));
		} else if (hoverSelGroup && !rosterSel.isEmpty()) {
			int first = -1;
			for (ArmyListPayload.WarriorInfo w : roster) {
				if (rosterSel.contains(w.id())) {
					first = w.group();
					break;
				}
			}
			int count = NullArmy.GROUPS + 1;
			int next = shift ? (first + count - 1) % count : (first + 1) % count;
			ClientPlayNetworking.send(new SetSelectionPayload(new java.util.ArrayList<>(rosterSel), 0, next));
		} else if (hoverUnits) {
			if (rosterSel.size() >= roster.size()) {
				rosterSel.clear();
			} else {
				for (ArmyListPayload.WarriorInfo w : roster) {
					rosterSel.add(w.id());
				}
			}
		} else if (hoverRow >= 0 && hoverRow < roster.size()) {
			int id = roster.get(hoverRow).id();
			if (shift) {
				if (!rosterSel.remove(id)) {
					rosterSel.add(id);
				}
			} else if (rosterSel.size() == 1 && rosterSel.contains(id)) {
				rosterSel.clear();
			} else {
				rosterSel.clear();
				rosterSel.add(id);
			}
		} else if (hoverAssignFree && targetGroup > 0) {
			ClientPlayNetworking.send(new SetGroupPayload(-2, targetGroup));
		} else if (hoverClearGroups) {
			ClientPlayNetworking.send(new SetGroupPayload(-1, 0));
			// Групп больше нет: приказы снова должны идти всей армии, а не в пустую выбранную группу
			targetGroup = 0;
		} else if (hoverHqGive) {
			ClientPlayNetworking.send(new BaseActionPayload(1));
		} else if (hoverBaseRemove) {
			ClientPlayNetworking.send(new BaseActionPayload(0));
		}
	}

	private void clickCommander() {
		if (hoverCmdBehavior >= 0 && ClientCommanderState.exists) {
			ClientCommanderState.options = (ClientCommanderState.options & 0xCF) | (hoverCmdBehavior << 4);
			ClientPlayNetworking.send(new SetCommanderOptionPayload(10 + hoverCmdBehavior, true));
		} else if (hoverCommander == -2) {
			ClientPlayNetworking.send(new SummonCommanderPayload());
		} else if (hoverCommander >= 0 && ClientCommanderState.exists) {
			ClientPlayNetworking.send(new SetCommanderModePayload(hoverCommander));
		} else if (hoverOption >= 0 && ClientCommanderState.exists) {
			boolean next = !ClientCommanderState.option(hoverOption);
			ClientCommanderState.options = next
					? ClientCommanderState.options | (1 << ClientCommanderState.optionBit(hoverOption))
					: ClientCommanderState.options & ~(1 << ClientCommanderState.optionBit(hoverOption));
			ClientPlayNetworking.send(new SetCommanderOptionPayload(hoverOption, next));
		}
	}

	private void clickAttack(boolean shift) {
		if (hoverHunt == 0 && !huntNames.isEmpty() && !huntActive) {
			int idx = huntNames.indexOf(huntTargetName);
			int step = shift ? -1 : 1;
			huntTargetName = huntNames.get(Math.floorMod(idx + step, huntNames.size()));
		} else if (hoverHunt == 1) {
			huntCount = Math.max(1, huntCount - (shift ? 5 : 1));
		} else if (hoverHunt == 2) {
			huntCount = Math.min(50, huntCount + (shift ? 5 : 1));
		} else if (hoverHunt == 3) {
			if (huntActive) {
				ClientPlayNetworking.send(new HuntStartPayload("", 0));
			} else if (!huntTargetName.isEmpty()) {
				ClientPlayNetworking.send(new HuntStartPayload(huntTargetName, huntCount));
			}
		} else if (hoverBehavior >= 0) {
			currentBehavior = hoverBehavior;
			ClientPlayNetworking.send(new SetModePayload(-1, -1, -1, hoverBehavior, flags(false)));
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (section == Section.MOVE && scrollY != 0) {
			// До 16 шаг 1, дальше шаг 4 (до 64)
			int next = scrollY > 0 ? distance + (distance >= 16 ? 4 : 1) : (distance > 16 ? Math.max(16, distance - 4) : distance - 1);
			distance = Math.max(NullArmy.MIN_DISTANCE, Math.min(NullArmy.MAX_DISTANCE, next));
			distanceChanged = true;
			return true;
		}
		if (section == Section.MISC && scrollY != 0) {
			listScroll = Math.max(0, listScroll + (scrollY > 0 ? -1 : 1));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	/** Дистанцию, выбранную колёсиком, отправляем один раз при закрытии меню (а не на каждый щелчок). */
	@Override
	public void removed() {
		super.removed();
		// Закрыли меню с зажатой кнопкой огня: пушка прекращает стрельбу
		cannonField = -1;
		if (cannonHeld) {
			cannonHeld = false;
			ClientPlayNetworking.send(new CannonPayload(2));
		}
		if (distanceChanged) {
			distanceChanged = false;
			ClientPlayNetworking.send(new SetModePayload(-1, distance, -1, -1, flags(false)));
		}
	}

	// ---- отрисовка ----

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		drawCornerDecor(graphics);
		int cx = this.width / 2;
		int cy = this.height / 2;

		tickHold(graphics, mouseX, mouseY);
		hoverTab = -1;
		for (int i = 0; i < Section.values().length; i++) {
			if (inside(mouseX, mouseY, tabX(i), tabY(), tabX(i) + TAB_W, tabY() + TAB_H)) {
				hoverTab = i;
			}
		}
		hoverFormation = -1;
		hoverStealth = -1;
		hoverBehavior = -1;
		hoverCommander = -1;
		hoverCmdBehavior = -1;
		hoverHunt = -1;
		hoverOption = -1;
		hoverCall = -1;
		hoverRest = false;
		hoverPortalToggle = false;
		hoverGenCrossbow = false;
		selected = -1;
		hoverTarget = -1;
		hoverRow = -1;
		hoverStasisBtn = false;
		hoverUnits = false;
		hoverSelGroup = false;
		hoverClearGroups = false;
		hoverRename = false;
		hoverAssignFree = false;
		hoverSummonRank = -1;
		hoverSummonPreset = -1;
		hoverBaseRemove = false;
		hoverHqGive = false;
		hoverCannon = false;
		hoverSwitch = false;
		hoverCannonMode = -1;
		hoverCannonField = -1;
		hoverCannonHere = false;

		drawTabs(graphics);
		drawPoints(graphics);
		if (section == Section.MOVE || section == Section.ATTACK) {
			drawTargetSelector(graphics, mouseX, mouseY);
		}
		switch (section) {
			case MOVE -> drawMove(graphics, mouseX, mouseY, cx, cy);
			case COMMANDER -> drawCommanderTab(graphics, mouseX, mouseY, cx, cy);
			case ATTACK -> drawAttack(graphics, mouseX, mouseY, cx, cy);
			case MISC -> drawMisc(graphics, mouseX, mouseY);
			case WEAPONS -> drawWeapons(graphics, mouseX, mouseY, cx, cy);
		}
		drawRename(graphics);
	}

	private static boolean inside(int mx, int my, int x1, int y1, int x2, int y2) {
		return mx >= x1 && mx < x2 && my >= y1 && my < y2;
	}

	private void drawTabs(GuiGraphicsExtractor graphics) {
		for (int i = 0; i < Section.values().length; i++) {
			boolean active = Section.values()[i] == section;
			int x1 = tabX(i);
			int y1 = tabY();
			String text = Component.translatable(Section.values()[i].key).getString();
			int color = active ? 0xFFEFEAFF : (hoverTab == i ? 0xFFFFFFFF : 0xFF8A80B0);
			drawIcon(graphics, Section.values()[i].icon, x1 + 4, y1 + (TAB_H - 16) / 2);
			graphics.text(this.font, text, x1 + 22 + (TAB_W - 22 - this.font.width(text)) / 2, y1 + (TAB_H - this.font.lineHeight) / 2, color, true);
			if (active) {
				graphics.fill(x1 + 2, y1 + TAB_H - 1, x1 + TAB_W - 2, y1 + TAB_H, 0xFFB59A5E);
			}
		}
	}

	/** Нулл-поинты: текст под вкладками, виден на всех вкладках. */
	private void drawPoints(GuiGraphicsExtractor graphics) {
		String text = Component.translatable("screen.endermans-null.misc.points", points).getString();
		int x2 = tabX(Section.values().length - 1) + TAB_W;
		int y1 = tabY() + TAB_H + 6;
		graphics.text(this.font, text, x2 - this.font.width(text) - 4, y1, 0xFFD2B872, true);
	}

	// ---- кому адресованы приказы ----

	private void drawTargetSelector(GuiGraphicsExtractor graphics, int mx, int my) {
		final int ox = 28;
		final int oy = 18;
		graphics.text(this.font, Component.translatable("screen.endermans-null.orders").getString(), ox, oy, 0xFF8F82C4, true);
		for (int i = 0; i <= NullArmy.GROUPS; i++) {
			int x1 = ox + i * 26;
			int y1 = oy + 12;
			if (!renaming && inside(mx, my, x1, y1, x1 + 24, y1 + 16)) {
				hoverTarget = i;
			}
			String text = i == 0 ? Component.translatable("screen.endermans-null.orders.all").getString() : String.valueOf(i);
			int tx = x1 + (24 - this.font.width(text)) / 2;
			graphics.text(this.font, text, tx, y1 + 4,
					targetGroup == i ? 0xFFEFEAFF : (hoverTarget == i ? 0xFFFFFFFF : GROUP_COLORS[i]), true);
			if (targetGroup == i) {
				graphics.fill(x1 + 2, y1 + 14, x1 + 22, y1 + 15, 0xFFB59A5E);
			}
		}
		// Имя выбранной (или наведённой) группы и кнопка «Переименовать»
		int shown = hoverTarget >= 0 ? hoverTarget : targetGroup;
		int nx = ox;
		int ny = oy + 34;
		String label = groupName(shown) + " (" + groupCount(shown) + ")";
		graphics.text(this.font, label, nx, ny, GROUP_COLORS[shown], true);
		if (targetGroup > 0) {
			int rx1 = nx + this.font.width(label) + 8;
			String rn = "[ " + Component.translatable("screen.endermans-null.group_rename").getString() + " ]";
			hoverRename = !renaming && inside(mx, my, rx1 - 2, ny - 2, rx1 + this.font.width(rn) + 2, ny + 10);
			graphics.text(this.font, rn, rx1, ny, hoverRename ? 0xFFD2B872 : 0xFF8F82C4, true);
		}
	}

	/** Окно ввода названия группы поверх меню. */
	private void drawRename(GuiGraphicsExtractor graphics) {
		if (!renaming) {
			return;
		}
		int w = 220;
		int x1 = this.width / 2 - w / 2;
		int y1 = this.height / 2 - 30;
		frame(graphics, x1, y1, x1 + w, y1 + 60, 0xF0100818, true);
		String title = Component.translatable("screen.endermans-null.group_rename_title", renameGroup).getString();
		graphics.text(this.font, title, x1 + 8, y1 + 8, 0xFF8F82C4, true);
		frame(graphics, x1 + 8, y1 + 22, x1 + w - 8, y1 + 38, 0xC0000000, false);
		boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
		graphics.text(this.font, renameBuffer + (caret ? "_" : ""), x1 + 12, y1 + 26, 0xFFFFFFFF, true);
		graphics.text(this.font, Component.translatable("screen.endermans-null.group_rename_hint").getString(), x1 + 8, y1 + 44, 0xFF8A8A8A, true);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (cannonField >= 0 && section == Section.WEAPONS) {
			int key = event.key();
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_ESCAPE) {
				cannonField = -1;
			} else if (key == InputConstants.KEY_TAB) {
				cannonField = (cannonField + 1) % 3;
			} else if (key == InputConstants.KEY_BACKSPACE && !CANNON_COORDS[cannonField].isEmpty()) {
				String t = CANNON_COORDS[cannonField];
				CANNON_COORDS[cannonField] = t.substring(0, t.length() - 1);
			}
			return true;
		}
		if (renaming) {
			int key = event.key();
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				ClientPlayNetworking.send(new RenameGroupPayload(renameGroup, renameBuffer.trim()));
				renaming = false;
			} else if (key == InputConstants.KEY_ESCAPE) {
				renaming = false;
			} else if (key == InputConstants.KEY_BACKSPACE && !renameBuffer.isEmpty()) {
				renameBuffer = renameBuffer.substring(0, renameBuffer.length() - 1);
			}
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (cannonField >= 0 && section == Section.WEAPONS) {
			int cp = event.codepoint();
			String t = CANNON_COORDS[cannonField];
			if (((cp >= '0' && cp <= '9') || (cp == '-' && t.isEmpty())) && t.length() < 9) {
				CANNON_COORDS[cannonField] = t + (char) cp;
			}
			return true;
		}
		if (renaming) {
			int cp = event.codepoint();
			if (cp >= 32 && cp != 127 && renameBuffer.length() < 16) {
				renameBuffer += new String(Character.toChars(cp));
			}
			return true;
		}
		return super.charTyped(event);
	}

	// ---- раздел «Разное» ----

	/** Вкладка Weapons: Orbital Wither Cannon (заряд, режим прицеливания, кнопка огня) и заготовка под бомбёжку вагонетками. */
	private void drawWeapons(GuiGraphicsExtractor graphics, int mx, int my, int cx, int cy) {
		int w = 310;
		int h = (cannonManual ? 182 : 156) + 22;
		int x1 = cx - w / 2;
		int y1 = cy - h / 2 - 10;
		boolean burning = cannonHeld || cannonFiring;
		int charge = weapon == 0 ? cannonCharge : bombCharge;
		frame(graphics, x1, y1, x1 + w, y1 + h, 0x90100818, burning);

		drawCentered(graphics, weapon == 0 ? "screen.endermans-null.weapons.cannon" : "screen.endermans-null.weapons.minecart", cx, y1 + 12, 0xFF8F82C4);
		graphics.fill(cx - 60, y1 + 12 + this.font.lineHeight + 2, cx + 60, y1 + 12 + this.font.lineHeight + 3, 0x90B59A5E);
		String hint = Component.translatable("screen.endermans-null.weapons.hint" + (weapon == 1 ? "_bomb" : "") + (cannonManual ? "_manual" : "")).getString();
		graphics.text(this.font, hint, cx - this.font.width(hint) / 2, y1 + 30, 0xFF8A80B0, true);

		// Полоса заряда
		int bx1 = x1 + 20;
		int bx2 = x1 + w - 20;
		int by = y1 + 46;
		graphics.fill(bx1 - 1, by - 1, bx2 + 1, by + 11, 0xFF5E5290);
		graphics.fill(bx1, by, bx2, by + 10, 0xFF0C0814);
		int filled = (bx2 - bx1) * charge / 1000;
		int barColor = burning ? 0xFFC27A7A : (charge >= 1000 ? 0xFFD2B872 : 0xFF7A5FC0);
		graphics.fill(bx1, by, bx1 + filled, by + 10, barColor);
		String pct = Component.translatable("screen.endermans-null.weapons.charge", charge / 10).getString();
		graphics.text(this.font, pct, cx - this.font.width(pct) / 2, by + 14, 0xFFA79FC8, true);
		if (!cannonAtBase && charge < 1000 && !burning) {
			String note = Component.translatable("screen.endermans-null.weapons.nobase").getString();
			graphics.text(this.font, note, cx - this.font.width(note) / 2, by + 26, 0xFFC48A8A, true);
		}

		// Режим прицеливания: взгляд или координаты
		int selY = y1 + 82;
		String other = Component.translatable(weapon == 0 ? "screen.endermans-null.weapons.minecart" : "screen.endermans-null.weapons.cannon").getString();
		int arrowW = 28;
		int nameW = this.font.width(other) + 16;
		int sx2 = x1 + w - 20;
		int sx1 = sx2 - arrowW - 4 - nameW;
		hoverSwitch = inside(mx, my, sx1, selY, sx2, selY + 18);
		frame(graphics, sx1, selY, sx1 + nameW, selY + 18, hoverSwitch ? 0xC0502A80 : 0xA0301860, hoverSwitch);
		graphics.text(this.font, other, sx1 + 8, selY + 5, hoverSwitch ? 0xFFFFFFFF : 0xFFB6AEDC, true);
		frame(graphics, sx2 - arrowW, selY, sx2, selY + 18, hoverSwitch ? 0xC0502A80 : 0xA0301860, hoverSwitch);
		graphics.text(this.font, "<>", sx2 - arrowW + (arrowW - this.font.width("<>")) / 2, selY + 5, hoverSwitch ? 0xFFFFFFFF : 0xFFB6AEDC, true);
		int ty = y1 + 108;
		String look = Component.translatable("screen.endermans-null.weapons.mode_look").getString();
		String coords = Component.translatable("screen.endermans-null.weapons.mode_coords").getString();
		int lw = this.font.width(look);
		int cw = this.font.width(coords);
		int lx = x1 + 20;
		int cxm = lx + lw + 22;
		if (inside(mx, my, lx - 3, ty - 2, lx + lw + 3, ty + 11)) {
			hoverCannonMode = 0;
		} else if (inside(mx, my, cxm - 3, ty - 2, cxm + cw + 3, ty + 11)) {
			hoverCannonMode = 1;
		}
		graphics.text(this.font, look, lx, ty, !cannonManual ? 0xFFEFEAFF : (hoverCannonMode == 0 ? 0xFFFFFFFF : 0xFF8A80B0), true);
		graphics.text(this.font, coords, cxm, ty, cannonManual ? 0xFFEFEAFF : (hoverCannonMode == 1 ? 0xFFFFFFFF : 0xFF8A80B0), true);
		if (!cannonManual) {
			graphics.fill(lx, ty + 10, lx + lw, ty + 11, 0xFFB59A5E);
		} else {
			graphics.fill(cxm, ty + 10, cxm + cw, ty + 11, 0xFFB59A5E);
			String here = "[ " + Component.translatable("screen.endermans-null.weapons.here").getString() + " ]";
			int hx = x1 + w - 20 - this.font.width(here);
			hoverCannonHere = inside(mx, my, hx - 2, ty - 2, hx + this.font.width(here) + 2, ty + 11);
			graphics.text(this.font, here, hx, ty, hoverCannonHere ? 0xFFD2B872 : 0xFF8F82C4, true);
		}

		int nextY = ty + 18;
		if (cannonManual) {
			// Поля X, Y, Z
			String[] names = {"X", "Y", "Z"};
			int gap = 8;
			int fw = (w - 40 - 2 * gap) / 3;
			boolean caret = (System.currentTimeMillis() / 500) % 2 == 0;
			for (int i = 0; i < 3; i++) {
				int fx = x1 + 20 + i * (fw + gap);
				if (inside(mx, my, fx, nextY, fx + fw, nextY + 16)) {
					hoverCannonField = i;
				}
				frame(graphics, fx, nextY, fx + fw, nextY + 16, 0xC0000000, cannonField == i);
				String text = CANNON_COORDS[i];
				if (text.isEmpty() && cannonField != i) {
					graphics.text(this.font, names[i], fx + 6, nextY + 4, 0xFF5E5290, true);
				} else {
					boolean bad = !text.isEmpty() && parseCoord(text) == null;
					graphics.text(this.font, text + (cannonField == i && caret ? "_" : ""), fx + 6, nextY + 4, bad ? 0xFFC48A8A : 0xFFFFFFFF, true);
				}
			}
			nextY += 24;
		}

		// Кнопка огня (держать)
		int fx1 = x1 + 20;
		int fx2 = x1 + w - 20;
		int fy1 = nextY;
		int fy2 = fy1 + 28;
		boolean needCoords = cannonManual && !coordsReady();
		boolean ready = cannonEnabled && !needCoords && charge >= 1000;
		hoverCannon = ready && inside(mx, my, fx1, fy1, fx2, fy2);
		frame(graphics, fx1, fy1, fx2, fy2, burning ? 0xC0602A50 : (hoverCannon ? 0xC0502A80 : 0xA0301860), burning || hoverCannon);
		String label;
		int color;
		if (!cannonEnabled) {
			label = Component.translatable("screen.endermans-null.weapons.disabled").getString();
			color = 0xFF8A80B0;
		} else if (burning) {
			label = Component.translatable("screen.endermans-null.weapons.firing").getString();
			color = 0xFFEFEAFF;
		} else if (needCoords) {
			label = Component.translatable("screen.endermans-null.weapons.need_coords").getString();
			color = 0xFF8A80B0;
		} else if (charge < 1000) {
			label = Component.translatable("screen.endermans-null.weapons.empty").getString();
			color = 0xFF8A80B0;
		} else {
			label = Component.translatable("screen.endermans-null.weapons.fire").getString();
			color = hoverCannon ? 0xFFFFFFFF : 0xFFD2B872;
		}
		graphics.text(this.font, label, (fx1 + fx2 - this.font.width(label)) / 2, (fy1 + fy2 - this.font.lineHeight) / 2, color, true);
	}

	private void drawMisc(GuiGraphicsExtractor graphics, int mx, int my) {
		final int rowH = 14;
		int lx = 10;
		int lw = 200;
		int ly = 56;
		int maxRows = Math.max(3, Math.min(14, (this.height - ly - 22 - 36 - 28) / rowH));
		int total = roster.size();
		listScroll = Math.max(0, Math.min(listScroll, Math.max(0, total - maxRows)));

		// Подгруппы
		frame(graphics, lx, ly, lx + lw, ly + 22 + maxRows * rowH + 6 + 28, 0x90100818, false);
		graphics.text(this.font, Component.translatable("screen.endermans-null.misc.groups").getString(), lx + 6, ly + 7, 0xFF8F82C4, true);
		String clear = "[ " + Component.translatable("screen.endermans-null.misc.clear").getString() + " ]";
		int clearX = lx + lw - 6 - this.font.width(clear);
		hoverClearGroups = inside(mx, my, clearX - 2, ly + 4, lx + lw - 4, ly + 18);
		if (targetGroup > 0) {
			String free = "[ " + Component.translatable("screen.endermans-null.misc.assign_free", targetGroup).getString() + " ]";
			int fx = clearX - 10 - this.font.width(free);
			hoverAssignFree = inside(mx, my, fx - 2, ly + 4, fx + this.font.width(free) + 2, ly + 18);
			graphics.text(this.font, free, fx, ly + 7, hoverAssignFree ? 0xFFD2B872 : GROUP_COLORS[targetGroup], true);
		}
		graphics.text(this.font, clear, clearX, ly + 7, hoverClearGroups ? 0xFFD2B872 : 0xFFC48A8A, true);
		if (total == 0) {
			drawCentered(graphics, "screen.endermans-null.misc.nobody", lx + lw / 2, ly + 30, 0xFF8A8A8A);
		}
		for (int r = 0; r < maxRows; r++) {
			int idx = listScroll + r;
			if (idx >= total) {
				break;
			}
			ArmyListPayload.WarriorInfo info = roster.get(idx);
			int y = ly + 22 + r * rowH;
			String rank = info.wraith() ? Component.translatable("screen.endermans-null.misc.wraith").getString()
					: Component.translatable(NullWarrior.Rank.byId(info.rank()).translationKey()).getString();
			String text = (idx + 1) + ". " + rank + " \u00b7 " + (info.dist() < 0 ? "?" : info.dist() + "m");
			boolean sel = rosterSel.contains(info.id());
			boolean overRow = inside(mx, my, lx + 3, y, lx + lw - 3, y + rowH - 1);
			if (overRow) {
				hoverRow = idx;
			}
			if (sel) {
				graphics.fill(lx + 3, y, lx + lw - 3, y + rowH - 1, 0x60A040FF);
				graphics.fill(lx + 3, y, lx + lw - 3, y + 1, 0xFF8F82C4);
				graphics.fill(lx + 3, y + rowH - 2, lx + lw - 3, y + rowH - 1, 0xFF8F82C4);
				graphics.fill(lx + 3, y, lx + 4, y + rowH - 1, 0xFF8F82C4);
				graphics.fill(lx + lw - 4, y, lx + lw - 3, y + rowH - 1, 0xFF8F82C4);
			} else if (overRow) {
				graphics.fill(lx + 3, y, lx + lw - 3, y + rowH - 1, 0x30FFFFFF);
			}
			graphics.text(this.font, text, lx + 6, y + 2, info.stasis() ? 0xFFD2B872 : (info.group() > 0 ? 0xFFFFFFFF : 0xFFA79FC8), true);
			int g = Math.max(0, Math.min(NullArmy.GROUPS, info.group()));
			if (g > 0) {
				String gt = String.valueOf(g);
				graphics.text(this.font, gt, lx + lw - 8 - this.font.width(gt), y + 2, GROUP_COLORS[g], true);
			}
		}

		// Нижняя панель: T (стазис), счётчик выбранных, группа выбранных
		int barY = ly + 22 + maxRows * rowH + 8;
		int selCount = rosterSel.size();
		int needStasis = 0;
		int hasStasis = 0;
		int commonGroup = -2;
		for (ArmyListPayload.WarriorInfo w : roster) {
			if (!rosterSel.contains(w.id())) {
				continue;
			}
			if (w.stasis()) {
				hasStasis++;
			} else {
				needStasis++;
			}
			commonGroup = commonGroup == -2 ? w.group() : (commonGroup == w.group() ? commonGroup : -1);
		}
		boolean turnOn = needStasis > 0;
		hoverStasisBtn = selCount > 0 && inside(mx, my, lx + 6, barY, lx + 24, barY + 16);
		graphics.fill(lx + 6, barY, lx + 24, barY + 16, selCount == 0 ? 0x60301860 : (turnOn ? (hoverStasisBtn ? 0xFFD4A017 : 0xFFB8860B) : (hoverStasisBtn ? 0xC0502A80 : 0xC0301860)));
		graphics.text(this.font, "T", lx + 6 + (18 - this.font.width("T")) / 2, barY + 4, selCount == 0 ? 0xFF707070 : 0xFFFFFFFF, true);
		int gbx = lx + lw - 6 - 30;
		hoverUnits = inside(mx, my, lx + 28, barY, gbx - 4, barY + 16);
		graphics.fill(lx + 28, barY, gbx - 4, barY + 16, hoverUnits ? 0xC0502A80 : 0xA0301860);
		String units = Component.translatable("screen.endermans-null.misc.units", selCount).getString();
		graphics.text(this.font, units, lx + 28 + (gbx - 4 - lx - 28 - this.font.width(units)) / 2, barY + 4, 0xFFE6D6FF, true);
		hoverSelGroup = selCount > 0 && inside(mx, my, gbx, barY, gbx + 30, barY + 16);
		graphics.fill(gbx, barY, gbx + 30, barY + 16, hoverSelGroup ? 0xC0502A80 : 0xA0301860);
		String gsel = selCount == 0 ? "-" : (commonGroup == -1 ? "?" : (commonGroup <= 0 ? "-" : String.valueOf(commonGroup)));
		int gcol = commonGroup > 0 && commonGroup <= NullArmy.GROUPS ? GROUP_COLORS[commonGroup] : 0xFFA79FC8;
		graphics.text(this.font, gsel, gbx + (30 - this.font.width(gsel)) / 2, barY + 4, gcol, true);
		if (hoverStasisBtn) {
			int count = turnOn ? needStasis : hasStasis;
			String tip = Component.translatable(turnOn ? "screen.endermans-null.misc.stasis_cost" : "screen.endermans-null.misc.stasis_refund", count, count * stasisCost).getString();
			int tw = this.font.width(tip);
			int tx2 = Math.min(mx + 8, this.width - tw - 8);
			graphics.fill(tx2 - 3, my - 16, tx2 + tw + 3, my - 3, 0xF0100010);
			graphics.text(this.font, tip, tx2, my - 13, points >= count * stasisCost || !turnOn ? 0xFFD2B872 : 0xFFC48A8A, true);
		}

		// Справа: статистика и склад
		int rw = 190;
		int rx = this.width - 10 - rw;
		int soldiers = stat(1);
		int generals = stat(2);
		int resting = stat(3);
		int[] groups = {stat(7), stat(4), stat(5), stat(6)};
		int armyTotal = Math.max(stat(0), roster.size());
		int sy = ly + 22;
		frame(graphics, rx, sy, rx + rw, sy + 22 + 5 * 12 + 6, 0x90100818, false);
		graphics.text(this.font, Component.translatable("screen.endermans-null.misc.stats").getString(), rx + 6, sy + 7, 0xFF8F82C4, true);
		String yes = Component.translatable(ClientCommanderState.exists ? "screen.endermans-null.misc.yes" : "screen.endermans-null.misc.no").getString();
		String[] lines = {
				Component.translatable("screen.endermans-null.misc.total", armyTotal).getString(),
				Component.translatable("screen.endermans-null.misc.ranks", soldiers, generals).getString(),
				Component.translatable("screen.endermans-null.misc.commander", yes).getString(),
				Component.translatable("screen.endermans-null.misc.resting", resting).getString(),
				Component.translatable("screen.endermans-null.misc.group_free", groups[0]).getString()
		};
		for (int i = 0; i < lines.length; i++) {
			graphics.text(this.font, lines[i], rx + 6, sy + 22 + i * 12, 0xFFD0D0D0, true);
		}

		int by = sy + 22 + 5 * 12 + 6 + 8;
		frame(graphics, rx, by, rx + rw, by + 22 + 2 * 12 + 24 + 20, 0x90100818, false);
		graphics.text(this.font, Component.translatable("screen.endermans-null.misc.base").getString(), rx + 6, by + 7, 0xFF8F82C4, true);
		if (!baseExists) {
			graphics.text(this.font, Component.translatable("screen.endermans-null.misc.base_none").getString(), rx + 6, by + 22, 0xFF8A8A8A, true);
		} else {
			String where = baseHere
					? Component.translatable("screen.endermans-null.misc.base_at", baseX, baseY, baseZ).getString()
					: Component.translatable("screen.endermans-null.misc.base_far").getString();
			graphics.text(this.font, where, rx + 6, by + 22, 0xFFD0D0D0, true);
			graphics.text(this.font, Component.translatable("screen.endermans-null.misc.base_resting", resting).getString(), rx + 6, by + 34, 0xFFD0D0D0, true);
			hoverBaseRemove = inside(mx, my, rx + 6, by + 22 + 2 * 12, rx + rw - 6, by + 22 + 2 * 12 + 16);
			button(graphics, rx + 6, by + 22 + 2 * 12, rx + rw - 6, by + 22 + 2 * 12 + 16,
					Component.translatable("screen.endermans-null.misc.base_remove").getString(), hoverBaseRemove, 0xFFC48A8A);
		}
		// Получить Сундук Нулла (база армии, как в ратуше)
		int hy = by + 22 + 2 * 12 + 20;
		hoverHqGive = inside(mx, my, rx + 6, hy, rx + rw - 6, hy + 16);
		button(graphics, rx + 6, hy, rx + rw - 6, hy + 16,
				Component.translatable("screen.endermans-null.misc.hq_give").getString(), hoverHqGive, 0xFFA07AD0);
		// Арбалеты генералов: чёрные фейерверки (для всей армии)
		int gy = by + 22 + 2 * 12 + 24 + 20 + 6;
		boolean crossbowOn = (ClientCommanderState.options & 64) != 0;
		hoverGenCrossbow = inside(mx, my, rx, gy, rx + rw, gy + 16);
		button(graphics, rx, gy, rx + rw, gy + 16,
				Component.translatable("screen.endermans-null.misc.gen_crossbow").getString() + ": "
						+ Component.translatable(crossbowOn ? "screen.endermans-null.misc.on" : "screen.endermans-null.misc.off").getString(),
				hoverGenCrossbow, crossbowOn ? 0xFF8FB8A0 : 0xFFA79FC8);
		drawSummon(graphics, mx, my, lx + lw + 10, rx - 10, ly);
	}

	private static final int FIG_W = 16;
	private static final int FIG_H = 32;
	/** Палитра фигур воинов (индекс = символ в FIG_SOLDIER / FIG_GENERAL, «.» = пусто). */
	private static final String FIG_CHARS = "0123456789ABCDEFGHIJKL";
	private static final int[] FIG_PAL = {0xFF060606, 0xFF45353B, 0xFFD32008, 0xFF585158, 0xFF2B2626, 0xFFC0C0C0, 0xFF706470, 0xFFAA1B07, 0xFF101116, 0xFF4D404A, 0xFF3B2D37, 0xFF221E1E, 0xFF881404, 0xFF282121, 0xFF592627, 0xFF2F2424, 0xFF353334, 0xFF080809, 0xFF332A2A, 0xFF443B3C, 0xFF261C1C, 0xFF4A464A};
	/** Броня солдата, перерисована по референсу, 16x32 пикселя. */
	private static final String[] FIG_SOLDIER = {
			"...AA9D63D9AA...",
			"...DD3D66D3DD...",
			"...DDKK66KKDD...",
			"...FD886388DF...",
			"...IF886388FI...",
			"...AA883188AA...",
			"...1188888811...",
			"...9938888399...",
			"...1198888911...",
			"33A99A8888A99A33",
			"39A99B8888B99A93",
			"91F994D88D499F19",
			"AFBGG949949GGBFA",
			"44DDD366663DDD44",
			"FBFBBD4664DBBFBF",
			"F8F8134334318F8F",
			"8888AAD66DAA8888",
			"8888DDKAAKDD8888",
			"8888A136631A8888",
			"8888BF1331FB8888",
			"....3IFAAFI3....",
			"....KKDBBDKK....",
			"....G3DDDD3G....",
			"....J36LL63J....",
			"....JJ3GG3JJ....",
			"....JJLGGLJJ....",
			"....KD4444DK....",
			"....A994499A....",
			"....949DD949....",
			"....94DKKD49....",
			"....F33FF33F....",
			"....44DDDD44...."
	};
	/** Броня генерала (красный трим, светящиеся глаза), 16x32 пикселя. */
	private static final String[] FIG_GENERAL = {
			"...AA9D63D9AA...",
			"...DD3D66D3DD...",
			"...DDKK66KKDD...",
			"...FDH8638HDF...",
			"...FFHH63HHFF...",
			"...AA553155AA...",
			"...11HHHHHH11...",
			"...993HHHH399...",
			"...119HHHH911...",
			"33A9BA0000AB9A33",
			"39A9AB0HH0BA9A93",
			"91F9227HH7229F19",
			"AFBE29299292EBFA",
			"2277736666377722",
			"FBFBC726627CBFBF",
			"FHF0132332310FHF",
			"0HHHAA7667AAHHH0",
			"000H77CAAC77H000",
			"0000A136631A0000",
			"0000BF1331FB0000",
			"....3IFAAFI3....",
			"....KKDBBDKK....",
			"....G3DDDD3G....",
			"....J36LL63J....",
			"....JJ3GG3JJ....",
			"....JJLGGLJJ....",
			"....KD4444DK....",
			"....A994499A....",
			"....949DD949....",
			"....94DKKD49....",
			"....F33FF33F....",
			"....44DDDD44...."
	};

	private static boolean figSolid(String[] f, int x, int y) {
		return x >= 0 && y >= 0 && x < FIG_W && y < FIG_H && f[y].charAt(x) != '.';
	}

	/** Пиксель-арт брони по референсу + тонкий фиолетовый контур снаружи, чтобы тёмная фигура читалась на тёмной карточке. */
	private void drawWarriorFigure(GuiGraphicsExtractor graphics, int x, int y, int scale, boolean general) {
		String[] f = general ? FIG_GENERAL : FIG_SOLDIER;
		final int outline = 0xFF7A3FD0;
		for (int cy = -1; cy <= FIG_H; cy++) {
			for (int cx = -1; cx <= FIG_W; cx++) {
				if (figSolid(f, cx, cy)) {
					continue;
				}
				if (figSolid(f, cx - 1, cy) || figSolid(f, cx + 1, cy) || figSolid(f, cx, cy - 1) || figSolid(f, cx, cy + 1)) {
					graphics.fill(x + cx * scale, y + cy * scale, x + (cx + 1) * scale, y + (cy + 1) * scale, outline);
				}
			}
		}
		for (int cy = 0; cy < FIG_H; cy++) {
			int cx = 0;
			while (cx < FIG_W) {
				char ch = f[cy].charAt(cx);
				if (ch == '.') {
					cx++;
					continue;
				}
				int end = cx + 1;
				while (end < FIG_W && f[cy].charAt(end) == ch) {
					end++;
				}
				graphics.fill(x + cx * scale, y + cy * scale, x + end * scale, y + (cy + 1) * scale, FIG_PAL[FIG_CHARS.indexOf(ch)]);
				cx = end;
			}
		}
	}

	/** Панель призыва между списком групп и статистикой: карточки солдата и генерала с кнопками 1 / 5 / 10. */
	private void drawSummon(GuiGraphicsExtractor graphics, int mx, int my, int x1, int x2, int y1) {
		int pw = x2 - x1;
		if (pw < 90) {
			return;
		}
		int gridH = FIG_H;
		int avail = this.height - y1 - 40;
		int scale = Math.max(2, Math.min(4, (avail - 22 - 8 - 24 - 4 - 18 - 8) / gridH));
		int figW = FIG_W * scale;
		int figH = gridH * scale;
		int cardW = Math.max(46, Math.min(110, (pw - 18) / 2));
		int cardH = 8 + figH + 6 + 12 + 12 + 4 + 16 + 6;
		int panelH = 22 + cardH + 8;
		frame(graphics, x1, y1, x2, y1 + panelH, 0x90100818, false);
		graphics.text(this.font, Component.translatable("screen.endermans-null.misc.summon").getString(), x1 + 6, y1 + 7, 0xFF8F82C4, true);
		int totalW = cardW * 2 + 6;
		int startX = x1 + (pw - totalW) / 2;
		int free = stat(11);
		for (int rank = 0; rank < 2; rank++) {
			boolean general = rank == 1;
			int cost = stat(general ? 10 : 9);
			int cx1 = startX + rank * (cardW + 6);
			int cy1 = y1 + 22;
			graphics.fill(cx1, cy1, cx1 + cardW, cy1 + cardH, 0x90080410);
			graphics.fill(cx1, cy1, cx1 + cardW, cy1 + 1, 0xFF6A4FB0);
			graphics.fill(cx1, cy1 + cardH - 1, cx1 + cardW, cy1 + cardH, 0xFF6A4FB0);
			graphics.fill(cx1, cy1, cx1 + 1, cy1 + cardH, 0xFF6A4FB0);
			graphics.fill(cx1 + cardW - 1, cy1, cx1 + cardW, cy1 + cardH, 0xFF6A4FB0);
			drawWarriorFigure(graphics, cx1 + (cardW - figW) / 2, cy1 + 8, scale, general);
			String name = Component.translatable((general ? NullWarrior.Rank.GENERAL : NullWarrior.Rank.SOLDIER).translationKey()).getString();
			int ty = cy1 + 8 + figH + 6;
			graphics.text(this.font, name, cx1 + (cardW - this.font.width(name)) / 2, ty, 0xFFFFFFFF, true);
			String price = Component.translatable("screen.endermans-null.misc.summon_cost", cost).getString();
			graphics.text(this.font, price, cx1 + (cardW - this.font.width(price)) / 2, ty + 12, 0xFFA79FC8, true);
			boolean canAny = points >= cost && free > 0;
			int bw = (cardW - 8 - 4) / 3;
			int by = ty + 12 + 12 + 4;
			for (int i = 0; i < SUMMON_PRESETS.length; i++) {
				int bx = cx1 + 4 + i * (bw + 2);
				boolean over = inside(mx, my, bx, by, bx + bw, by + 16);
				if (over) {
					hoverSummonRank = rank;
					hoverSummonPreset = i;
				}
				button(graphics, bx, by, bx + bw, by + 16, String.valueOf(SUMMON_PRESETS[i]), over,
						canAny ? 0xFF8FB8A0 : 0xFF6A6A6A);
			}
		}
	}

	// ---- раздел «Перемещение» ----

	private void drawMove(GuiGraphicsExtractor graphics, int mx, int my, int cx, int cy) {
		int dx = mx - cx;
		int dy = my - cy;
		int top = blockTop();
		int rows = NullWarrior.Formation.values().length;

		// Формация слева
		int lx = leftCenterX();
		if (inside(mx, my, lx - PANEL_HALF, top, lx + PANEL_HALF, top + rows * ROW_HEIGHT + 6)) {
			int row = Math.floorDiv(my - top - 4, ROW_HEIGHT);
			hoverFormation = (row >= 0 && row < rows) ? row : -1;
		}
		// Скрытность под формацией: сетка 2x2
		int stTop = top + rows * ROW_HEIGHT + 14;
		int stW = (2 * PANEL_HALF - 16) / 2;
		for (int i = 0; i < 4; i++) {
			int x1 = lx - PANEL_HALF + 6 + (i % 2) * (stW + 4);
			int y1 = stTop + 18 + (i / 2) * 18;
			if (inside(mx, my, x1, y1, x1 + stW, y1 + 16)) {
				hoverStealth = i;
			}
		}
		// Кнопки справа
		int rx = rightCenterX();
		if (inside(mx, my, rx - PANEL_HALF, callY1() - 20, rx + PANEL_HALF, callY1() - 4)) {
			hoverPortalToggle = true;
		}
		if (inside(mx, my, rx - PANEL_HALF, callY1(), rx + PANEL_HALF, callY1() + 22)) {
			hoverCall = 0;
		}
		int presetW = (2 * PANEL_HALF) / CALL_PRESETS.length;
		for (int i = 0; i < CALL_PRESETS.length; i++) {
			int x1 = rx - PANEL_HALF + i * presetW;
			if (inside(mx, my, x1, presetY1(), x1 + presetW, presetY1() + 18)) {
				hoverCall = i + 1;
			}
		}
		if (inside(mx, my, rx - PANEL_HALF, restY1(), rx + PANEL_HALF, restY1() + 22)) {
			hoverRest = true;
		}
		// Радиальный выбор в центре (только вне колонок)
		boolean overPanel = hoverFormation >= 0 || hoverStealth >= 0 || hoverCall >= 0 || hoverRest || hoverPortalToggle || Math.abs(dx) > COLUMN_EDGE
				|| dx * dx + dy * dy < DEAD_ZONE * DEAD_ZONE;
		if (!overPanel) {
			double angle = Math.toDegrees(Math.atan2(dx, -dy));
			if (angle >= 25.0 && angle < 65.0) {
				selected = 4;
			} else if (Math.abs(dy) > Math.abs(dx) && dy < 0) {
				selected = 0;
			} else if (Math.abs(dx) > Math.abs(dy) && dx > 0) {
				selected = 1;
			} else if (Math.abs(dx) > Math.abs(dy)) {
				selected = 6;
			} else if (dy > 0) {
				selected = 7;
			}
		}

		drawRing(graphics, cx, cy);
		drawLabel(graphics, cx, cy - RADIUS, NullWarrior.Mode.FOLLOW.translationKey(), selected == 0, currentMode == NullWarrior.Mode.FOLLOW);
		drawLabel(graphics, cx + RADIUS + 20, cy, NullWarrior.Mode.HOLD.translationKey(), selected == 1, currentMode == NullWarrior.Mode.HOLD);
		drawLabel(graphics, cx + 62, cy - 42, NullWarrior.Mode.CURSOR.translationKey(), selected == 4, currentMode == NullWarrior.Mode.CURSOR);
		drawLabel(graphics, cx - RADIUS - 20, cy, NullWarrior.Mode.CHASE.translationKey(), selected == 6, currentMode == NullWarrior.Mode.CHASE);
		drawLabel(graphics, cx, cy + RADIUS, NullWarrior.Mode.SCATTER.translationKey(), selected == 7, currentMode == NullWarrior.Mode.SCATTER);
		graphics.text(this.font, "●", cx - this.font.width("●") / 2, cy - this.font.lineHeight / 2, 0xFFFFFFFF, true);
		String hint = Component.translatable("screen.endermans-null.radial.distance", distance).getString();
		graphics.text(this.font, hint, cx - this.font.width(hint) / 2, cy + RING_RADIUS + 12, 0xFF6A5AA6, true);

		// Формация
		frame(graphics, lx - PANEL_HALF, top - 28, lx + PANEL_HALF, top + rows * ROW_HEIGHT + 6, 0x90100818, false);
		drawColumn(graphics, lx, top - 22, "screen.endermans-null.radial.formation");
		for (int i = 0; i < rows; i++) {
			drawItem(graphics, lx, top + i * ROW_HEIGHT + 4,
					NullWarrior.Formation.values()[i].translationKey(), hoverFormation == i, currentFormation == i);
		}
		// Скрытность
		frame(graphics, lx - PANEL_HALF, stTop - 2, lx + PANEL_HALF, stTop + 18 + 2 * 18 + 2, 0x90100818, false);
		drawColumn(graphics, lx, stTop + 3, "screen.endermans-null.stealth.title");
		String[] stKeys = {"sneak", "ambush", "full", "reveal"};
		int[] stColors = {0xFFA79FC8, 0xFFA07AD0, 0xFF8A4FD6, 0xFF8FB8A0};
		for (int i = 0; i < 4; i++) {
			int x1 = lx - PANEL_HALF + 6 + (i % 2) * (stW + 4);
			int y1 = stTop + 18 + (i / 2) * 18;
			boolean current = i < 3 && currentStealth == i + 1;
			button(graphics, x1, y1, x1 + stW, y1 + 16,
					(current ? "● " : "") + Component.translatable("screen.endermans-null.stealth." + stKeys[i]).getString(),
					hoverStealth == i, stColors[i]);
		}
		if (hoverStealth >= 0) {
			int ly = stTop + 18 + 2 * 18 + 6;
			for (String part : wrap(Component.translatable("screen.endermans-null.stealth.desc." + stKeys[hoverStealth]).getString(), 2 * PANEL_HALF)) {
				graphics.text(this.font, part, lx - PANEL_HALF, ly, 0xFF8F82C4, true);
				ly += 10;
			}
		}
		// Позвать Нулл и Rest
		int callColor = portalMode ? 0xFFA07AD0 : 0xFF8FB8A0;
		button(graphics, rx - PANEL_HALF, callY1() - 20, rx + PANEL_HALF, callY1() - 4,
				"⇄ " + Component.translatable(portalMode ? "screen.endermans-null.call.portals" : "screen.endermans-null.call.pearls").getString(),
				hoverPortalToggle, callColor);
		button(graphics, rx - PANEL_HALF, callY1(), rx + PANEL_HALF, callY1() + 22,
				Component.translatable(portalMode ? "screen.endermans-null.radial.call_portal" : "screen.endermans-null.radial.call").getString(),
				hoverCall == 0, callColor);
		for (int i = 0; i < CALL_PRESETS.length; i++) {
			int x1 = rx - PANEL_HALF + i * presetW;
			button(graphics, x1, presetY1(), x1 + presetW, presetY1() + 18, String.valueOf(CALL_PRESETS[i]), hoverCall == i + 1, callColor);
		}
		button(graphics, rx - PANEL_HALF, restY1(), rx + PANEL_HALF, restY1() + 22,
				Component.translatable("mode.endermans-null.rest").getString(),
				hoverRest || currentMode == NullWarrior.Mode.REST, 0xFFB88AA8);
	}

	// ---- раздел «Атака» ----

	private void drawAttack(GuiGraphicsExtractor graphics, int mx, int my, int cx, int cy) {
		int top = cy - 40;
		int behaviors = NullWarrior.Behavior.values().length;
		int bx = cx - 100;
		int kx = cx + 100;

		if (inside(mx, my, bx - PANEL_HALF, top, bx + PANEL_HALF, top + behaviors * ROW_HEIGHT + 6)) {
			int row = Math.floorDiv(my - top - 4, ROW_HEIGHT);
			hoverBehavior = (row >= 0 && row < behaviors) ? row : -1;
		}
		frame(graphics, bx - PANEL_HALF, top - 28, bx + PANEL_HALF, top + behaviors * ROW_HEIGHT + 6, 0x90100818, false);
		drawColumn(graphics, bx, top - 22, "screen.endermans-null.radial.behavior");
		for (int i = 0; i < behaviors; i++) {
			drawItem(graphics, bx, top + i * ROW_HEIGHT + 4,
					NullWarrior.Behavior.values()[i].translationKey(), hoverBehavior == i, currentBehavior == i);
		}
		drawHunt(graphics, mx, my, kx, top - 28);
	}

	/** Панель охоты: цель (клик листает игроков онлайн), число охотников, Start/Stop и состояние. */
	private void drawHunt(GuiGraphicsExtractor graphics, int mx, int my, int centerX, int y1) {
		int x1 = centerX - PANEL_HALF;
		int x2 = centerX + PANEL_HALF;
		int y2 = y1 + 28 + 18 + 22 + 22 + 30;
		frame(graphics, x1, y1, x2, y2, 0x90100818, false);
		drawColumn(graphics, centerX, y1 + 6, "screen.endermans-null.hunt.title");
		// Ник цели
		int ty = y1 + 22;
		String name = huntTargetName.isEmpty()
				? Component.translatable("screen.endermans-null.hunt.nobody").getString() : huntTargetName;
		boolean overName = inside(mx, my, x1 + 6, ty, x2 - 6, ty + 16);
		if (overName) {
			hoverHunt = 0;
		}
		button(graphics, x1 + 6, ty, x2 - 6, ty + 16, "[ " + name + " ]", overName && !huntActive,
				huntActive ? 0xFF8A8A8A : 0xFFFFD0F0);
		// Количество охотников
		int cy = ty + 22;
		graphics.text(this.font, Component.translatable("screen.endermans-null.hunt.count").getString(), x1 + 8, cy + 4, 0xFFA79FC8, true);
		int minusX = x2 - 6 - 16 - 4 - this.font.width("00") - 8 - 16;
		boolean overMinus = inside(mx, my, minusX, cy, minusX + 16, cy + 16);
		int numX = minusX + 20;
		int plusX = numX + this.font.width("00") + 8;
		boolean overPlus = inside(mx, my, plusX, cy, plusX + 16, cy + 16);
		if (overMinus) {
			hoverHunt = 1;
		}
		if (overPlus) {
			hoverHunt = 2;
		}
		button(graphics, minusX, cy, minusX + 16, cy + 16, "-", overMinus, 0xFFFFFFFF);
		String num = String.valueOf(huntCount);
		graphics.text(this.font, num, numX + (this.font.width("00") + 8 - this.font.width(num)) / 2 - 4 + 4, cy + 4, 0xFFFFFFFF, true);
		button(graphics, plusX, cy, plusX + 16, cy + 16, "+", overPlus, 0xFFFFFFFF);
		// Start / Stop
		int sy = cy + 22;
		boolean overStart = inside(mx, my, x1 + 6, sy, x2 - 6, sy + 16);
		if (overStart) {
			hoverHunt = 3;
		}
		button(graphics, x1 + 6, sy, x2 - 6, sy + 16,
				Component.translatable(huntActive ? "screen.endermans-null.hunt.stop" : "screen.endermans-null.hunt.start").getString(),
				overStart, huntActive ? 0xFFC48A8A : 0xFF8FB8A0);
		// Состояние
		String status = huntActive
				? Component.translatable("screen.endermans-null.hunt.status", huntAlive, huntDistance < 0 ? "?" : String.valueOf(huntDistance)).getString()
				: Component.translatable("screen.endermans-null.hunt.hint").getString();
		graphics.text(this.font, status, centerX - this.font.width(status) / 2, sy + 22, huntActive ? 0xFFD2B872 : 0xFF8A8A8A, true);
	}

	private static final String[] OPTION_KEYS = {"escort", "whisper_enemies", "whisper_players", "whisper_army", "whisper_chat"};
	private static final NullWarrior.Behavior[] CMD_BEHAVIORS = NullWarrior.COMMANDER_BEHAVIORS;
	private static final int TERM_LINES = 6;

	/**
	 * Вкладка командира: слева режимы (Охрана точки, Разведка, Охрана) и кнопка «Призвать», справа настройки,
	 * под ними поведения (pacifist, passive, aggressive, raid) и терминал, куда приходят сообщения командира.
	 */
	private void drawCommanderTab(GuiGraphicsExtractor graphics, int mx, int my, int cx, int cy) {
		int top = cy - 40;
		int lx = cx - 100;
		int ox = cx + 100;
		int cmdRows = NullWarrior.CommanderMode.values().length + 1;
		boolean exists = ClientCommanderState.exists;
		if (inside(mx, my, lx - PANEL_HALF, top - 4, lx + PANEL_HALF, top + cmdRows * ROW_HEIGHT + 2)) {
			int row = Math.floorDiv(my - top, ROW_HEIGHT);
			if (!exists) {
				if (row == 0 || (row == 1 && !ClientCommanderState.paid)) {
					hoverCommander = -2;
				}
			} else if (row == 0) {
				hoverCommander = -2;
			} else if (row >= 1 && row <= NullWarrior.CommanderMode.values().length) {
				hoverCommander = row - 1;
			}
		}
		frame(graphics, lx - PANEL_HALF, top - 4, lx + PANEL_HALF, top + cmdRows * ROW_HEIGHT + 2, 0x90100818, false);
		drawCommander(graphics, lx, top);

		// Настройки
		int optBottom = top + Math.max(cmdRows, OPTION_KEYS.length) * ROW_HEIGHT + 2;
		frame(graphics, ox - PANEL_HALF, top - 28, ox + PANEL_HALF, optBottom, 0x90100818, false);
		drawColumn(graphics, ox, top - 22, "screen.endermans-null.commander.options");
		for (int i = 0; i < OPTION_KEYS.length; i++) {
			int y = top + i * ROW_HEIGHT;
			boolean over = exists && inside(mx, my, ox - PANEL_HALF, y, ox + PANEL_HALF, y + ROW_HEIGHT);
			if (over) {
				hoverOption = i;
			}
			boolean on = ClientCommanderState.option(i);
			String label = (on ? "[x] " : "[ ] ") + Component.translatable("screen.endermans-null.commander.opt." + OPTION_KEYS[i]).getString();
			int color = !exists ? 0xFF6A6A6A : (over ? 0xFFD2B872 : (on ? 0xFFFFFFFF : 0xFFA79FC8));
			graphics.text(this.font, label, ox - PANEL_HALF + 6, y + 4, color, true);
		}

		// Поведения командира
		int bx = cx - 4 * 31;
		int by = optBottom + 6;
		for (int i = 0; i < CMD_BEHAVIORS.length; i++) {
			int x1 = bx + i * 62;
			boolean over = exists && inside(mx, my, x1, by, x1 + 61, by + 16);
			if (over) {
				hoverCmdBehavior = i;
			}
			boolean current = exists && ClientCommanderState.behavior() == i;
			String label = Component.translatable(CMD_BEHAVIORS[i].translationKey()).getString();
			button(graphics, x1, by, x1 + 61, by + 16, (current ? "● " : "") + label, over,
					!exists ? 0xFF6A6A6A : (current ? 0xFFB59A5E : 0xFFA79FC8));
		}

		drawTerminal(graphics, cx, by + 22);
	}

	/** Окно «терминала» командира: заголовок со статусом, последние строки сообщений, мигающий курсор. */
	private void drawTerminal(GuiGraphicsExtractor graphics, int cx, int ty) {
		int x1 = cx - 125;
		int x2 = cx + 125;
		int h = 14 + TERM_LINES * 10 + 4;
		graphics.fill(x1, ty, x2, ty + h, 0xE0100818);
		int green = 0xFF8A4FD6;
		graphics.fill(x1, ty, x2, ty + 1, green);
		graphics.fill(x1, ty + h - 1, x2, ty + h, green);
		graphics.fill(x1, ty, x1 + 1, ty + h, green);
		graphics.fill(x2 - 1, ty, x2, ty + h, green);
		graphics.fill(x1 + 1, ty + 12, x2 - 1, ty + 13, 0x808A4FD6);
		String where;
		if (!ClientCommanderState.exists || ClientCommanderState.status == 0) {
			where = Component.translatable("screen.endermans-null.commander.status_none").getString();
		} else if (ClientCommanderState.status == 2) {
			where = Component.translatable("screen.endermans-null.commander.status_far").getString();
		} else if (ClientCommanderState.distance >= 0) {
			where = Component.translatable("screen.endermans-null.commander.status_near", ClientCommanderState.distance).getString();
		} else {
			where = Component.translatable("screen.endermans-null.commander.status_other_dim").getString();
		}
		String hp = ClientCommanderState.health < 0 ? "-" : String.valueOf(ClientCommanderState.health);
		String head = "NULL//CMD  HP " + hp + "  " + where;
		graphics.text(this.font, trimTo(head, x2 - x1 - 8), x1 + 4, ty + 3, 0xFFD0A8FF, true);
		int width = x2 - x1 - 10;
		java.util.List<String> visual = new java.util.ArrayList<>();
		java.util.List<Boolean> isHint = new java.util.ArrayList<>();
		for (String entry : ClientCommanderState.log) {
			for (String part : wrap("> " + entry, width)) {
				visual.add(part);
				isHint.add(false);
			}
		}
		if (visual.isEmpty()) {
			visual.add("> " + Component.translatable("terminal.endermans-null.idle").getString());
			isHint.add(false);
		}
		if (hoverOption >= 0) {
			String desc = Component.translatable("screen.endermans-null.commander.desc." + OPTION_KEYS[hoverOption]).getString();
			for (String part : wrap("? " + desc, width)) {
				visual.add(part);
				isHint.add(true);
			}
		}
		int from = Math.max(0, visual.size() - TERM_LINES);
		boolean cursor = (System.currentTimeMillis() / 500L) % 2L == 0L;
		for (int i = from; i < visual.size(); i++) {
			boolean last = i == visual.size() - 1;
			String text = visual.get(i) + (last && cursor ? "_" : "");
			graphics.text(this.font, text, x1 + 4, ty + 16 + (i - from) * 10, isHint.get(i) ? 0xFF7FD0C0 : 0xFFD0A8FF, false);
		}
	}

	/** Переносит текст по словам под заданную ширину; продолжения строки с отступом. */
	private java.util.List<String> wrap(String text, int width) {
		java.util.List<String> out = new java.util.ArrayList<>();
		String current = "";
		for (String word : text.split(" ")) {
			String candidate = current.isEmpty() ? word : current + " " + word;
			if (this.font.width(candidate) <= width || current.isEmpty()) {
				current = candidate;
				while (this.font.width(current) > width && current.length() > 1) {
					// слово длиннее строки: режем
					int cut = current.length() - 1;
					while (cut > 1 && this.font.width(current.substring(0, cut)) > width) {
						cut--;
					}
					out.add(current.substring(0, cut));
					current = "  " + current.substring(cut);
				}
			} else {
				out.add(current);
				current = "  " + word;
			}
		}
		if (!current.isEmpty()) {
			out.add(current);
		}
		return out;
	}

	private String trimTo(String text, int width) {
		String t = text;
		while (t.length() > 1 && this.font.width(t) > width) {
			t = t.substring(0, t.length() - 1);
		}
		return t;
	}

	/** Блок командира: название, кнопка «Призвать» (пока его нет) и режимы Охрана точки, Разведка, Охрана. */
	private void drawCommander(GuiGraphicsExtractor graphics, int centerX, int headY) {
		boolean exists = ClientCommanderState.exists;
		String name = "♛ " + Component.translatable("screen.endermans-null.radial.commander").getString();
		graphics.text(this.font, name, centerX - 66, headY + 4, exists ? 0xFF8F82C4 : 0xFF8A8A8A, true);
		String toggle = "[ " + Component.translatable("screen.endermans-null.radial.commander_toggle").getString() + " ]";
		graphics.text(this.font, toggle, centerX + 66 - this.font.width(toggle), headY + 4,
				hoverCommander == -2 ? 0xFFD2B872 : 0xFF7AE08A, true);
		if (!exists) {
			if (!ClientCommanderState.paid) {
				String hint = Component.translatable("screen.endermans-null.radial.commander_summon", NullConfig.pointsCommander).getString();
				graphics.text(this.font, hint, centerX - this.font.width(hint) / 2, headY + 4 + ROW_HEIGHT,
						hoverCommander == -2 ? 0xFFD2B872 : 0xFF8A8A8A, true);
			}
			return;
		}
		for (int i = 0; i < NullWarrior.CommanderMode.values().length; i++) {
			drawItem(graphics, centerX, headY + (i + 1) * ROW_HEIGHT + 4,
					NullWarrior.CommanderMode.values()[i].translationKey(),
					hoverCommander == i, ClientCommanderState.mode == i);
		}
	}

	// ---- примитивы оформления ----

	/**
	 * Рамка блока: тонкая обводка со скошенными углами. У больших блоков от каждого угла идут золотые лучи (продолжение сторон
	 * маленького квадратика на углу), которые к концу гаснут.
	 */
	private void frame(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int fill, boolean active) {
		final int c = 3;
		// Подложка без скошенных углов
		graphics.fill(x1 + c, y1, x2 - c, y2, fill);
		graphics.fill(x1, y1 + c, x1 + c, y2 - c, fill);
		graphics.fill(x2 - c, y1 + c, x2, y2 - c, fill);

		int border = active ? 0xFF9A8FCB : 0xFF5E5290;
		graphics.fill(x1 + c, y1, x2 - c, y1 + 1, border);
		graphics.fill(x1 + c, y2 - 1, x2 - c, y2, border);
		graphics.fill(x1, y1 + c, x1 + 1, y2 - c, border);
		graphics.fill(x2 - 1, y1 + c, x2, y2 - c, border);
		for (int i = 0; i < c; i++) {
			graphics.fill(x1 + c - 1 - i, y1 + i, x1 + c - i, y1 + i + 1, border);
			graphics.fill(x2 - c + i, y1 + i, x2 - c + i + 1, y1 + i + 1, border);
			graphics.fill(x1 + c - 1 - i, y2 - 1 - i, x1 + c - i, y2 - i, border);
			graphics.fill(x2 - c + i, y2 - 1 - i, x2 - c + i + 1, y2 - i, border);
		}

		if (x2 - x1 >= 24 && y2 - y1 >= 24) {
			int len = Math.max(8, Math.min(40, Math.min(x2 - x1, y2 - y1) * 22 / 100));
			goldCorner(graphics, x1, y1, 1, 1, len, active);
			goldCorner(graphics, x2, y1, -1, 1, len, active);
			goldCorner(graphics, x1, y2, 1, -1, len, active);
			goldCorner(graphics, x2, y2, -1, -1, len, active);
		}
	}

	/** Прямоугольник в координатах угла: u растёт внутрь по горизонтали, v по вертикали (sx и sy задают, какой это угол). */
	private static void cfill(GuiGraphicsExtractor graphics, int px, int py, int sx, int sy, int u, int v, int w, int h, int color) {
		int xa = sx > 0 ? px + u : px - u - w;
		int ya = sy > 0 ? py + v : py - v - h;
		graphics.fill(xa, ya, xa + w, ya + h, color);
	}

	/** Угол блока: полый квадратик 4x4 и два гаснущих луча как продолжение его внутренних сторон. */
	private static void goldCorner(GuiGraphicsExtractor graphics, int px, int py, int sx, int sy, int len, boolean active) {
		int rgb = 0x00B59A5E;
		int alpha = active ? 0xFF : 0xE0;
		int solid = (alpha << 24) | rgb;
		cfill(graphics, px, py, sx, sy, -1, -1, 4, 1, solid);
		cfill(graphics, px, py, sx, sy, -1, 2, 4, 1, solid);
		cfill(graphics, px, py, sx, sy, -1, 0, 1, 2, solid);
		cfill(graphics, px, py, sx, sy, 2, 0, 1, 2, solid);
		int steps = 5;
		int seg = Math.max(1, len / steps);
		for (int k = 0; k < steps; k++) {
			int a = alpha * (steps - k) / steps;
			int color = (a << 24) | rgb;
			cfill(graphics, px, py, sx, sy, 3 + k * seg, 2, seg, 1, color);
			cfill(graphics, px, py, sx, sy, 2, 3 + k * seg, 1, seg, color);
		}
	}

	/** Кнопка с чуть более мягким ховером. */
	private void button(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, String text, boolean hovered, int color) {
		frame(graphics, x1, y1, x2, y2, hovered ? 0xC0502A80 : 0xA0301860, hovered);
		graphics.text(this.font, text, (x1 + x2 - this.font.width(text)) / 2, (y1 + y2 - this.font.lineHeight) / 2,
				hovered ? 0xFFFFFFFF : color, true);
	}

	/** Кольцо: тонкое двойное, «дышит» (яркость и внутренний радиус плавно меняются раз в 4 секунды), метки золотые. */
	private void drawRing(GuiGraphicsExtractor graphics, int cx, int cy) {
		int r = RING_RADIUS;
		double phase = (System.currentTimeMillis() % 4000L) / 4000.0;
		double pulse = 0.5 + 0.5 * Math.sin(phase * Math.PI * 2.0);

		// Лёгкая тёмная подложка внутри кольца
		for (int dy = -r + 1; dy < r; dy++) {
			int dx = (int) Math.sqrt((double) r * r - (double) dy * dy);
			graphics.fill(cx - dx, cy + dy, cx + dx, cy + dy + 1, 0x28160C2E);
		}

		int mainColor = ((0xA0 + (int) (pulse * 0x4F)) << 24) | 0x8E7DC4;
		int edgeColor = ((0x70 + (int) (pulse * 0x30)) << 24) | 0x6A5AA6;
		int innerColor = ((0x40 + (int) (pulse * 0x28)) << 24) | 0x5A4A98;
		int innerR = r - 8 + (int) Math.round(pulse);
		for (int i = 0; i < 720; i++) {
			double a = i * Math.PI / 360.0;
			double cos = Math.cos(a);
			double sin = Math.sin(a);
			plot(graphics, cx, cy, cos, sin, r, mainColor);
			plot(graphics, cx, cy, cos, sin, r - 1, edgeColor);
			plot(graphics, cx, cy, cos, sin, innerR, innerColor);
		}

		// Золотые метки: квадратики на сторонах света и короткие дуги на диагоналях (светятся в такт дыханию)
		int markA = 0xB0 + (int) (pulse * 0x4F);
		int gold = (markA << 24) | 0xB59A5E;
		for (int i = 0; i < 4; i++) {
			double a = i * Math.PI / 2.0;
			int x = cx + (int) Math.round(Math.cos(a) * r);
			int y = cy + (int) Math.round(Math.sin(a) * r);
			graphics.fill(x - 1, y - 1, x + 2, y + 2, gold);
		}
		for (int i = 0; i < 4; i++) {
			double center = Math.PI / 4.0 + i * Math.PI / 2.0;
			for (int j = -6; j <= 6; j++) {
				double a = center + j * 0.011;
				plot(graphics, cx, cy, Math.cos(a), Math.sin(a), r + 1, gold);
				plot(graphics, cx, cy, Math.cos(a), Math.sin(a), r, gold);
			}
		}
	}

	private static void plot(GuiGraphicsExtractor graphics, int cx, int cy, double cos, double sin, int r, int color) {
		int x = cx + (int) Math.round(cos * r);
		int y = cy + (int) Math.round(sin * r);
		graphics.fill(x, y, x + 1, y + 1, color);
	}

	/** Заголовок колонки + тонкая золотая линия под ним. */
	private void drawColumn(GuiGraphicsExtractor graphics, int centerX, int y, String key) {
		String text = Component.translatable(key).getString();
		int tw = this.font.width(text);
		graphics.text(this.font, text, centerX - tw / 2, y, 0xFF8F82C4, true);

		// Тонкая золотая линия под заголовком
		int lineW = Math.min(tw + 12, 70);
		int lx = centerX - lineW / 2;
		graphics.fill(lx, y + this.font.lineHeight + 1, lx + lineW, y + this.font.lineHeight + 2, 0x90E8B84A);
	}

	private void drawCentered(GuiGraphicsExtractor graphics, String key, int x, int y, int color) {
		String text = Component.translatable(key).getString();
		graphics.text(this.font, text, x - this.font.width(text) / 2, y, color, true);
	}

	/** Элемент списка (формация / поведение / режимы). */
	private void drawItem(GuiGraphicsExtractor graphics, int centerX, int y, String key, boolean hovered, boolean current) {
		String text = (current ? "● " : "  ") + Component.translatable(key).getString();
		int color = hovered ? 0xFFD2B872 : (current ? 0xFFFFFFFF : 0xFFA79FC8);
		int tw = this.font.width(text);
		graphics.text(this.font, text, centerX - tw / 2, y, color, true);

		// Золотая полоска под активным пунктом
		if (current) {
			int lineW = Math.min(tw - 4, 60);
			int lx = centerX - lineW / 2;
			graphics.fill(lx, y + this.font.lineHeight, lx + lineW, y + this.font.lineHeight + 1, 0xB0E8B84A);
		}
	}

	/** Подпись сектора радиального меню. */
	private void drawLabel(GuiGraphicsExtractor graphics, int centerX, int centerY, String key, boolean hovered, boolean current) {
		String text = (hovered ? "> " : "") + Component.translatable(key).getString() + (hovered ? " <" : "");
		int color = hovered ? 0xFFD2B872 : (current ? 0xFFB59A5E : 0xFFA79FC8);
		int tw = this.font.width(text);
		graphics.text(this.font, text, centerX - tw / 2, centerY - this.font.lineHeight / 2, color, true);

		// Под текущим режимом — тонкая золотая линия
		if (current && !hovered) {
			int lineW = Math.min(tw + 4, 72);
			int lx = centerX - lineW / 2;
			int ly = centerY + this.font.lineHeight / 2 + 1;
			graphics.fill(lx, ly, lx + lineW, ly + 1, 0xA0E8B84A);
		}
	}

	/** Орнамент из прямых золотых линий в углах экрана: свой у каждого угла, случайный при запуске игры и дальше постоянный. */
	private static final int ORN_CELL = 4;
	private static final int ORN_MAX = 7;
	private static final int[][][] ORNAMENTS = buildOrnaments();

	private static int[][][] buildOrnaments() {
		java.util.Random rnd = new java.util.Random();
		int[][][] out = new int[4][][];
		for (int k = 0; k < 4; k++) {
			java.util.List<int[]> segs = new java.util.ArrayList<>();
			walk(segs, rnd, 0, 0, true, 5 + rnd.nextInt(2));
			walk(segs, rnd, 0, 0, false, 5 + rnd.nextInt(2));
			walk(segs, rnd, 1 + rnd.nextInt(2), 1 + rnd.nextInt(2), rnd.nextBoolean(), 4 + rnd.nextInt(3));
			for (int i = 0; i < 3; i++) {
				int x = 1 + rnd.nextInt(5);
				int y = 1 + rnd.nextInt(5);
				int l = 1 + rnd.nextInt(2);
				segs.add(rnd.nextBoolean() ? new int[] {x, y, x + l, y} : new int[] {x, y, x, y + l});
			}
			out[k] = segs.toArray(new int[0][]);
		}
		return out;
	}

	private static int clampOrn(int v) {
		return Math.max(0, Math.min(ORN_MAX, v));
	}

	/** Случайный обход по клеточной сетке с поворотами на 90 градусов и короткими ответвлениями. */
	private static void walk(java.util.List<int[]> segs, java.util.Random rnd, int x, int y, boolean horiz, int steps) {
		for (int i = 0; i < steps; i++) {
			int len = 1 + rnd.nextInt(4);
			int dir = rnd.nextDouble() < 0.78 ? 1 : -1;
			int nx = x;
			int ny = y;
			if (horiz) {
				nx = clampOrn(x + dir * len);
			} else {
				ny = clampOrn(y + dir * len);
			}
			if (nx != x || ny != y) {
				segs.add(new int[] {x, y, nx, ny});
				if (rnd.nextDouble() < 0.45) {
					int bl = 1 + rnd.nextInt(2);
					int bd = rnd.nextBoolean() ? 1 : -1;
					segs.add(horiz ? new int[] {nx, ny, nx, clampOrn(ny + bd * bl)} : new int[] {nx, ny, clampOrn(nx + bd * bl), ny});
				}
				x = nx;
				y = ny;
			}
			horiz = !horiz;
		}
	}

	private void drawCornerDecor(GuiGraphicsExtractor graphics) {
		int margin = 5;
		int color = 0xB0B59A5E;
		for (int k = 0; k < 4; k++) {
			boolean left = (k & 1) == 0;
			boolean top = k < 2;
			int ox = left ? margin : this.width - margin;
			int oy = top ? margin : this.height - margin;
			for (int[] seg : ORNAMENTS[k]) {
				int xa = ox + (left ? 1 : -1) * seg[0] * ORN_CELL;
				int xb = ox + (left ? 1 : -1) * seg[2] * ORN_CELL;
				int ya = oy + (top ? 1 : -1) * seg[1] * ORN_CELL;
				int yb = oy + (top ? 1 : -1) * seg[3] * ORN_CELL;
				graphics.fill(Math.min(xa, xb), Math.min(ya, yb), Math.max(xa, xb) + 1, Math.max(ya, yb) + 1, color);
			}
		}
	}
}
