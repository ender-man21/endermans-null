package enderman21.nullarmy.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import enderman21.nullarmy.NullArmy;
import enderman21.nullarmy.network.BaseActionPayload;
import enderman21.nullarmy.network.HqInfoPayload;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Окно Сундука Нулла («Оплот»). Стиль намеренно отличается от меню армии: тёмная бирюзовая «бухгалтерская книга»
 * с вертикальными вкладками слева. Вкладки: обзор, содержимое хранилища, группы.
 */
public class HqScreen extends Screen {
	private static final int W = 330;
	private static final int H = 210;
	private static final int BG = 0xF0100818;
	private static final int PANEL = 0x90100818;
	private static final int LINE = 0xFFB38CFF;
	private static final int LINE_DIM = 0xFF7A5FC0;
	private static final int TEXT = 0xFFE6D6FF;
	private static final int DIM = 0xFF9A7FD0;
	private static final int GOLD = 0xFFFFD54A;
	private static final int[] GROUP_COLORS = {0xFFB0B0B0, 0xFFFF6B6B, 0xFFFFB347, 0xFFFFE24A, 0xFF6BE08A, 0xFF4AD8D8, 0xFF5C9DFF, 0xFFB45CFF, 0xFFFF8FD0};
	private static final String[] TAB_KEYS = {"screen.endermans-null.hq.tab_overview", "screen.endermans-null.hq.tab_storage", "screen.endermans-null.hq.tab_groups", "screen.endermans-null.hq.tab_work"};

	/** Открытый сейчас экран (чтобы обновлять его, а не открывать заново). */
	private static HqScreen current;

	private int hoverGet = -1;
	private int hoverStorage = 0;

	private HqInfoPayload info;
	private int tab;
	private int scroll;
	private int hoverTab = -1;
	private boolean hoverOpen;
	private boolean hoverRefresh;

	public HqScreen(HqInfoPayload info) {
		super(Component.empty());
		this.info = info;
		current = this;
	}

	/** Пришли новые данные: обновляем открытый экран или открываем новый. */
	public static void show(HqInfoPayload payload) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (current != null) {
			current.info = payload;
			return;
		}
		mc.gui.setScreen(new HqScreen(payload));
	}

	@Override
	public void removed() {
		super.removed();
		if (current == this) {
			current = null;
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int left() {
		return (this.width - W) / 2;
	}

	private int top() {
		return (this.height - H) / 2;
	}

	private int stat(int i) {
		List<Integer> s = info.stats();
		return i < s.size() ? s.get(i) : 0;
	}

	private static boolean inside(int mx, int my, int x1, int y1, int x2, int y2) {
		return mx >= x1 && mx < x2 && my >= y1 && my < y2;
	}

	private void box(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int fill, int border) {
		g.fill(x1, y1, x2, y2, fill);
		g.fill(x1, y1, x2, y1 + 1, border);
		g.fill(x1, y2 - 1, x2, y2, border);
		g.fill(x1, y1, x1 + 1, y2, border);
		g.fill(x2 - 1, y1, x2, y2, border);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		int x = left();
		int y = top();
		box(g, x, y, x + W, y + H, BG, LINE);
		// Угловые засечки
		g.fill(x + 3, y + 3, x + 13, y + 4, GOLD);
		g.fill(x + 3, y + 3, x + 4, y + 13, GOLD);
		g.fill(x + W - 13, y + H - 4, x + W - 3, y + H - 3, GOLD);
		g.fill(x + W - 4, y + H - 13, x + W - 3, y + H - 3, GOLD);

		// Заголовок
		String title = Component.translatable("screen.endermans-null.hq.title").getString();
		g.text(this.font, title, x + 14, y + 8, GOLD, true);
		String pos = Component.translatable("screen.endermans-null.hq.position", info.x(), info.y(), info.z()).getString();
		g.text(this.font, pos, x + W - 14 - this.font.width(pos), y + 8, DIM, true);
		g.fill(x + 10, y + 22, x + W - 10, y + 23, LINE_DIM);

		// Вкладки слева
		hoverTab = -1;
		hoverGet = -1;
		hoverStorage = 0;
		for (int i = 0; i < TAB_KEYS.length; i++) {
			int ty = y + 30 + i * 26;
			boolean over = inside(mx, my, x + 10, ty, x + 86, ty + 22);
			if (over) {
				hoverTab = i;
			}
			box(g, x + 10, ty, x + 86, ty + 22, i == tab ? 0xD0402070 : (over ? 0x80301860 : PANEL), i == tab ? LINE : LINE_DIM);
			if (i == tab) {
				g.fill(x + 10, ty, x + 13, ty + 22, GOLD);
			}
			String t = Component.translatable(TAB_KEYS[i]).getString();
			g.text(this.font, t, x + 20, ty + 7, i == tab ? GOLD : (over ? 0xFFFFFFFF : TEXT), true);
		}

		// Нижние кнопки под вкладками
		hoverOpen = inside(mx, my, x + 10, y + H - 62, x + 86, y + H - 42);
		hoverRefresh = inside(mx, my, x + 10, y + H - 36, x + 86, y + H - 16);
		button(g, x + 10, y + H - 62, "screen.endermans-null.hq.open", hoverOpen);
		button(g, x + 10, y + H - 36, "screen.endermans-null.hq.refresh", hoverRefresh);

		// Содержимое
		int cx1 = x + 94;
		int cy1 = y + 30;
		int cx2 = x + W - 10;
		int cy2 = y + H - 22;
		box(g, cx1, cy1, cx2, cy2, PANEL, LINE_DIM);
		switch (tab) {
			case 0 -> drawOverview(g, cx1, cy1, cx2, cy2);
			case 1 -> drawStorage(g, mx, my, cx1, cy1, cx2, cy2);
			case 2 -> drawGroups(g, cx1, cy1, cx2, cy2);
			default -> drawWork(g, mx, my, cx1, cy1, cx2, cy2);
		}

		String hint = Component.translatable(tab == 3 ? "screen.endermans-null.hq.work_hint" : "screen.endermans-null.hq.hint").getString();
		g.text(this.font, hint, x + W / 2 - this.font.width(hint) / 2 + 40, y + H - 14, DIM, true);
	}

	private void button(GuiGraphicsExtractor g, int x1, int y1, String key, boolean hover) {
		box(g, x1, y1, x1 + 76, y1 + 20, hover ? 0xC0502A80 : 0xC0402070, hover ? GOLD : LINE);
		String t = Component.translatable(key).getString();
		g.text(this.font, t, x1 + (76 - this.font.width(t)) / 2, y1 + 6, hover ? GOLD : TEXT, true);
	}

	private void bar(GuiGraphicsExtractor g, int x1, int y1, int w, int h, double frac, int color) {
		g.fill(x1, y1, x1 + w, y1 + h, 0xFF080410);
		int fw = (int) Math.round(w * Math.max(0.0, Math.min(1.0, frac)));
		g.fill(x1, y1, x1 + fw, y1 + h, color);
	}

	private void drawOverview(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
		int tx = x1 + 12;
		int ty = y1 + 12;
		g.text(this.font, Component.translatable("screen.endermans-null.hq.units", stat(0)).getString(), tx, ty, TEXT, true);
		g.text(this.font, Component.translatable("screen.endermans-null.hq.stasis", stat(1)).getString(), tx, ty + 14, TEXT, true);
		g.text(this.font, Component.translatable("screen.endermans-null.hq.points", info.points()).getString(), tx, ty + 28, GOLD, true);
		int used = stat(2);
		int total = Math.max(1, stat(3));
		g.text(this.font, Component.translatable("screen.endermans-null.hq.slots", used, stat(3)).getString(), tx, ty + 48, TEXT, true);
		bar(g, tx, ty + 62, x2 - x1 - 24, 8, (double) used / total, used >= total ? 0xFFFF6B6B : LINE);
		boolean totem = info.totemInside();
		g.text(this.font, Component.translatable(totem ? "screen.endermans-null.hq.totem_in" : "screen.endermans-null.hq.totem_out").getString(),
				tx, ty + 82, totem ? GOLD : DIM, true);
	}

	/** Обрезает текст до ширины width и добавляет многоточие. */
	private String fitText(String s, int width) {
		if (this.font.width(s) <= width) {
			return s;
		}
		while (this.font.width(s + "...") > width && s.length() > 1) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "...";
	}

	private void drawStorage(GuiGraphicsExtractor g, int mx, int my, int x1, int y1, int x2, int y2) {
		// Радиус дополнительного хранилища: обычные сундуки и бочки рядом тоже считаются складом
		int radius = stat(13);
		g.text(this.font, fitText(Component.translatable("screen.endermans-null.hq.storage_radius").getString(), x2 - 92 - (x1 + 8)), x1 + 8, y1 + 6, DIM, true);
		boolean overMinus = inside(mx, my, x2 - 84, y1 + 2, x2 - 66, y1 + 18);
		boolean overPlus = inside(mx, my, x2 - 30, y1 + 2, x2 - 12, y1 + 18);
		hoverStorage = overMinus ? -1 : (overPlus ? 1 : 0);
		box(g, x2 - 84, y1 + 2, x2 - 66, y1 + 18, overMinus ? 0xC0502A80 : PANEL, LINE_DIM);
		g.text(this.font, "-", x2 - 77, y1 + 6, TEXT, true);
		String rs = radius == 0 ? Component.translatable("screen.endermans-null.hq.storage_off").getString() : String.valueOf(radius);
		g.text(this.font, rs, x2 - 48 - this.font.width(rs) / 2, y1 + 6, radius == 0 ? DIM : GOLD, true);
		box(g, x2 - 30, y1 + 2, x2 - 12, y1 + 18, overPlus ? 0xC0502A80 : PANEL, LINE_DIM);
		g.text(this.font, "+", x2 - 23, y1 + 6, TEXT, true);
		String linked = Component.translatable("screen.endermans-null.hq.storage_linked", stat(14)).getString();
		g.text(this.font, fitText(linked, x2 - x1 - 16), x1 + 8, y1 + 20, stat(14) > 1 ? 0xFF6BE08A : DIM, true);
		g.fill(x1 + 4, y1 + 32, x2 - 4, y1 + 33, LINE_DIM);
		y1 += 34;
		List<String> keys = info.itemKeys();
		int rowH = 12;
		int rows = Math.max(1, (y2 - y1 - 12) / rowH);
		scroll = Math.max(0, Math.min(scroll, Math.max(0, keys.size() - rows)));
		if (keys.isEmpty()) {
			String empty = Component.translatable("screen.endermans-null.hq.empty").getString();
			g.text(this.font, empty, (x1 + x2) / 2 - this.font.width(empty) / 2, y1 + 20, DIM, true);
			return;
		}
		for (int r = 0; r < rows; r++) {
			int idx = scroll + r;
			if (idx >= keys.size()) {
				break;
			}
			int ry = y1 + 6 + r * rowH;
			if (r % 2 == 0) {
				g.fill(x1 + 3, ry - 1, x2 - 3, ry + rowH - 1, 0x30FFFFFF);
			}
			String count = "x" + info.itemCounts().get(idx);
			g.text(this.font, count, x2 - 8 - this.font.width(count), ry + 1, GOLD, true);
			String name = Component.translatable(keys.get(idx)).getString();
			int max = x2 - x1 - 24 - this.font.width(count);
			while (this.font.width(name) > max && name.length() > 3) {
				name = name.substring(0, name.length() - 2);
			}
			g.text(this.font, name, x1 + 8, ry + 1, TEXT, true);
		}
	}

	private void drawGroups(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
		int units = Math.max(1, stat(0));
		for (int gi = 0; gi <= NullArmy.GROUPS; gi++) {
			int ry = y1 + 8 + gi * 16;
			String custom = gi < info.groupNames().size() ? info.groupNames().get(gi) : "";
			String name = gi == 0 ? Component.translatable("screen.endermans-null.hq.ungrouped").getString()
					: (custom == null || custom.isEmpty() ? Component.translatable("screen.endermans-null.group_default", gi).getString() : custom);
			int count = stat(4 + gi);
			g.fill(x1 + 8, ry + 1, x1 + 14, ry + 11, GROUP_COLORS[gi]);
			g.text(this.font, name, x1 + 20, ry + 2, TEXT, true);
			String c = String.valueOf(count);
			g.text(this.font, c, x2 - 10 - this.font.width(c), ry + 2, GROUP_COLORS[gi], true);
			bar(g, x1 + 110, ry + 4, x2 - x1 - 110 - 36, 5, (double) count / units, GROUP_COLORS[gi]);
		}
	}

	private static final String[] POST_KEYS = {"block.endermans-null.farm_post", "block.endermans-null.build_post"};
	private static final String[] POST_DESC = {"screen.endermans-null.hq.post_farm", "screen.endermans-null.hq.post_build"};

	private void drawWork(GuiGraphicsExtractor g, int mx, int my, int x1, int y1, int x2, int y2) {
		String intro = Component.translatable("screen.endermans-null.hq.post_intro").getString();
		g.text(this.font, intro, x1 + 8, y1 + 6, DIM, true);
		for (int i = 0; i < 2; i++) {
			int ry = y1 + 24 + i * 40;
			box(g, x1 + 6, ry, x2 - 6, ry + 34, 0x90080410, LINE_DIM);
			g.text(this.font, Component.translatable(POST_KEYS[i]).getString(), x1 + 14, ry + 5, GOLD, true);
			g.text(this.font, Component.translatable(POST_DESC[i]).getString(), x1 + 14, ry + 19, TEXT, true);
			int bx1 = x2 - 84;
			boolean over = inside(mx, my, bx1, ry + 7, x2 - 12, ry + 27);
			if (over) {
				hoverGet = i;
			}
			box(g, bx1, ry + 7, x2 - 12, ry + 27, over ? 0xC0502A80 : 0xC0402070, over ? LINE : LINE_DIM);
			String get = Component.translatable("screen.endermans-null.hq.post_get").getString();
			g.text(this.font, get, bx1 + (72 - this.font.width(get)) / 2, ry + 13, over ? 0xFFFFFFFF : TEXT, true);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
			this.onClose();
			return true;
		}
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return super.mouseClicked(event, doubleClick);
		}
		if (hoverTab >= 0) {
			tab = hoverTab;
			scroll = 0;
			return true;
		}
		if (tab == 1 && hoverStorage != 0) {
			int step = event.hasShiftDown() ? 4 : 1;
			ClientPlayNetworking.send(new enderman21.nullarmy.network.StorageRadiusPayload(Math.max(0, stat(13) + hoverStorage * step)));
			return true;
		}
		if (tab == 3 && hoverGet >= 0) {
			ClientPlayNetworking.send(new BaseActionPayload(hoverGet == 0 ? 6 : 7));
			return true;
		}
		if (hoverOpen) {
			ClientPlayNetworking.send(new BaseActionPayload(2));
			return true;
		}
		if (hoverRefresh) {
			ClientPlayNetworking.send(new BaseActionPayload(3));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (tab == 1 && scrollY != 0) {
			scroll = Math.max(0, scroll + (scrollY > 0 ? -1 : 1));
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}
}
