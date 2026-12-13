package enderman21.nullarmy.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import enderman21.nullarmy.NullArmy;
import enderman21.nullarmy.network.WorkPostActionPayload;
import enderman21.nullarmy.network.WorkPostInfoPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Окно рабочего поста: радиус квадратной зоны и группы, которые на нём работают. Стиль как у окна «Оплот». */
public class WorkPostScreen extends Screen {
	private static final int W = 220;
	private static final int H = 178;
	private static final int BG = 0xF0100818;
	private static final int PANEL = 0x90100818;
	private static final int LINE = 0xFFB38CFF;
	private static final int LINE_DIM = 0xFF7A5FC0;
	private static final int TEXT = 0xFFE6D6FF;
	private static final int DIM = 0xFF9A7FD0;
	private static final int GOLD = 0xFFFFD54A;
	private static final int[] GROUP_COLORS = {0xFFB0B0B0, 0xFFFF6B6B, 0xFFFFB347, 0xFFFFE24A, 0xFF6BE08A, 0xFF4AD8D8, 0xFF5C9DFF, 0xFFB45CFF, 0xFFFF8FD0};
	private static final String[] JOB_KEYS = {"", "block.endermans-null.lumber_post", "", "block.endermans-null.farm_post"};

	private static WorkPostScreen current;

	private WorkPostInfoPayload info;
	private int hoverMinus;
	private int hoverPlus;
	private int hoverGroup;

	public WorkPostScreen(WorkPostInfoPayload info) {
		super(Component.empty());
		this.info = info;
		current = this;
	}

	/** Пришли новые данные: обновляем открытое окно или открываем новое. */
	public static void show(WorkPostInfoPayload payload) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (current != null && current.info.pos() == payload.pos()) {
			current.info = payload;
			return;
		}
		mc.gui.setScreen(new WorkPostScreen(payload));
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
		int x = (this.width - W) / 2;
		int y = (this.height - H) / 2;
		box(g, x, y, x + W, y + H, BG, LINE);
		g.fill(x + 3, y + 3, x + 13, y + 4, GOLD);
		g.fill(x + 3, y + 3, x + 4, y + 13, GOLD);
		g.fill(x + W - 13, y + H - 4, x + W - 3, y + H - 3, GOLD);
		g.fill(x + W - 4, y + H - 13, x + W - 3, y + H - 3, GOLD);

		int job = Math.max(1, Math.min(3, info.job()));
		g.text(this.font, Component.translatable(JOB_KEYS[job]).getString(), x + 14, y + 8, GOLD, true);
		g.fill(x + 10, y + 22, x + W - 10, y + 23, LINE_DIM);

		// Радиус
		g.text(this.font, Component.translatable("screen.endermans-null.post.radius").getString(), x + 14, y + 32, DIM, true);
		hoverMinus = -1;
		hoverPlus = -1;
		boolean overMinus = inside(mx, my, x + 110, y + 28, x + 128, y + 44);
		boolean overPlus = inside(mx, my, x + 170, y + 28, x + 188, y + 44);
		box(g, x + 110, y + 28, x + 128, y + 44, overMinus ? 0xC0502A80 : PANEL, LINE_DIM);
		g.text(this.font, "-", x + 117, y + 32, TEXT, true);
		String rs = info.radius() + " (" + (info.radius() * 2 + 1) + "x" + (info.radius() * 2 + 1) + ")";
		g.text(this.font, rs, x + 149 - this.font.width(rs) / 2, y + 32, GOLD, true);
		box(g, x + 170, y + 28, x + 188, y + 44, overPlus ? 0xC0502A80 : PANEL, LINE_DIM);
		g.text(this.font, "+", x + 177, y + 32, TEXT, true);
		hoverMinus = overMinus ? 1 : -1;
		hoverPlus = overPlus ? 1 : -1;

		// Группы
		g.text(this.font, Component.translatable("screen.endermans-null.post.groups").getString(), x + 14, y + 54, DIM, true);
		hoverGroup = -1;
		for (int gi = 1; gi <= NullArmy.GROUPS; gi++) {
			int col = (gi - 1) % 2;
			int row = (gi - 1) / 2;
			int bx = x + 12 + col * 100;
			int by = y + 68 + row * 18;
			boolean on = (info.groups() & (1 << (gi - 1))) != 0;
			boolean over = inside(mx, my, bx, by, bx + 96, by + 16);
			if (over) {
				hoverGroup = gi;
			}
			box(g, bx, by, bx + 96, by + 16, on ? 0xD0402070 : (over ? 0x80301860 : PANEL), on ? LINE : LINE_DIM);
			g.fill(bx + 4, by + 4, bx + 9, by + 12, GROUP_COLORS[gi]);
			String custom = gi < info.groupNames().size() ? info.groupNames().get(gi) : "";
			String name = custom == null || custom.isEmpty() ? Component.translatable("screen.endermans-null.group_default", gi).getString() : custom;
			while (this.font.width(name) > 68 && name.length() > 3) {
				name = name.substring(0, name.length() - 2);
			}
			g.text(this.font, name, bx + 14, by + 4, on ? GOLD : TEXT, true);
			if (on) {
				g.text(this.font, "+", bx + 86, by + 4, 0xFF6BE08A, true);
			}
		}
		String status = Component.translatable("screen.endermans-null.post.status." + info.status(), info.workers()).getString();
		g.fill(x + 10, y + H - 34, x + W - 10, y + H - 33, LINE_DIM);
		g.text(this.font, status, x + 14, y + H - 28, info.status() == 0 ? 0xFF6BE08A : 0xFFFFB347, true);
		String hint = Component.translatable("screen.endermans-null.post.hint").getString();
		g.text(this.font, hint, x + W / 2 - this.font.width(hint) / 2, y + H - 12, DIM, true);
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
		int step = event.hasShiftDown() ? 8 : 2;
		if (hoverMinus > 0) {
			ClientPlayNetworking.send(new WorkPostActionPayload(info.pos(), 0, info.radius() - step));
			return true;
		}
		if (hoverPlus > 0) {
			ClientPlayNetworking.send(new WorkPostActionPayload(info.pos(), 0, info.radius() + step));
			return true;
		}
		if (hoverGroup > 0) {
			ClientPlayNetworking.send(new WorkPostActionPayload(info.pos(), 1, hoverGroup));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}
}
