package enderman21.nullarmy.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import enderman21.nullarmy.NullArmy;
import enderman21.nullarmy.SchematicStore;
import enderman21.nullarmy.network.BuildActionPayload;
import enderman21.nullarmy.network.BuildInfoPayload;
import enderman21.nullarmy.network.SchematicChunkPayload;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Окно поста стройки: список схем (из папки schematics игры и уже загруженные на сервер), поворот, смещение угла постройки,
 * контур, старт, список материалов (нужно / есть на складе) и группы. Стиль как у окна «Оплот».
 */
public class BuildPostScreen extends Screen {
	private static final int W = 320;
	private static final int H = 296;
	private static final int ROWS = 9;
	private static final int MAT_ROWS = 5;
	private static final int BG = 0xF0100818;
	private static final int PANEL = 0x90100818;
	private static final int LINE = 0xFFB38CFF;
	private static final int LINE_DIM = 0xFF7A5FC0;
	private static final int TEXT = 0xFFE6D6FF;
	private static final int DIM = 0xFF9A7FD0;
	private static final int GOLD = 0xFFFFD54A;
	private static final int GOOD = 0xFF6BE08A;
	private static final int WARN = 0xFFFFB347;
	private static final int[] GROUP_COLORS = {0xFFB0B0B0, 0xFFFF6B6B, 0xFFFFB347, 0xFFFFE24A, 0xFF6BE08A, 0xFF4AD8D8, 0xFF5C9DFF, 0xFFB45CFF, 0xFFFF8FD0};

	private static BuildPostScreen current;

	private BuildInfoPayload info;
	private final List<String> names = new ArrayList<>();
	private final Map<String, Path> local = new TreeMap<>();
	private int listScroll;
	private int matScroll;
	private int hover;
	private int hoverArg;
	private int refreshTimer;
	private String note = "";
	private long confirmUntil;

	public BuildPostScreen(BuildInfoPayload info) {
		super(Component.empty());
		this.info = info;
		current = this;
		scanLocal();
		rebuildNames();
	}

	public static void show(BuildInfoPayload payload) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (current != null && current.info.pos() == payload.pos()) {
			current.info = payload;
			current.rebuildNames();
			return;
		}
		mc.gui.setScreen(new BuildPostScreen(payload));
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

	@Override
	public void tick() {
		super.tick();
		if (++refreshTimer >= 40) {
			refreshTimer = 0;
			send(8, 0, "");
		}
	}

	/** Схемы из папки schematics в папке игры (как у других модов). */
	private void scanLocal() {
		local.clear();
		Path dir = FabricLoader.getInstance().getGameDir().resolve("schematics");
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (java.util.stream.Stream<Path> files = Files.list(dir)) {
			files.filter(Files::isRegularFile).forEach(p -> {
				String clean = SchematicStore.clean(p.getFileName().toString());
				if (!clean.isEmpty()) {
					local.put(clean, p);
				}
			});
		} catch (IOException ignored) {
			// папки нет или она не читается: остаются только схемы сервера
		}
	}

	private void rebuildNames() {
		java.util.Set<String> all = new java.util.TreeSet<>(local.keySet());
		all.addAll(info.serverNames());
		names.clear();
		names.addAll(all);
	}

	private void send(int action, int value, String text) {
		ClientPlayNetworking.send(new BuildActionPayload(info.pos(), action, value, text));
	}

	private void choose(String name, boolean force) {
		Path file = local.get(name);
		boolean onServer = info.serverNames().contains(name);
		if (file != null && (!onServer || force)) {
			try {
				byte[] data = Files.readAllBytes(file);
				if (data.length > 8 * 1024 * 1024) {
					note = Component.translatable("screen.endermans-null.build.too_big").getString();
					return;
				}
				int chunk = SchematicStore.CHUNK;
				int total = Math.max(1, (data.length + chunk - 1) / chunk);
				for (int i = 0; i < total; i++) {
					byte[] part = Arrays.copyOfRange(data, i * chunk, Math.min(data.length, (i + 1) * chunk));
					ClientPlayNetworking.send(new SchematicChunkPayload(name, i, total, part));
				}
			} catch (IOException e) {
				note = Component.translatable("screen.endermans-null.build.read_error").getString();
				return;
			}
		}
		note = "";
		send(0, 0, name);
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

	private String fit(String s, int width) {
		if (this.font.width(s) <= width) {
			return s;
		}
		while (this.font.width(s + "...") > width && s.length() > 1) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "...";
	}

	/** Переносит текст по словам на строки не шире width. */
	private List<String> wrap(String text, int width) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String next = line.length() == 0 ? word : line + " " + word;
			if (this.font.width(next) > width && line.length() > 0) {
				lines.add(line.toString());
				line = new StringBuilder(word);
			} else {
				line = new StringBuilder(next);
			}
		}
		if (line.length() > 0) {
			lines.add(line.toString());
		}
		return lines;
	}

	/** Кнопка; возвращает true, если над ней курсор (и запоминает id). */
	private void button(GuiGraphicsExtractor g, int mx, int my, int x1, int y1, int x2, int y2, String label, int id, int arg, boolean enabled) {
		boolean over = enabled && inside(mx, my, x1, y1, x2, y2);
		if (over) {
			hover = id;
			hoverArg = arg;
		}
		box(g, x1, y1, x2, y2, over ? 0xC0502A80 : PANEL, enabled ? LINE_DIM : 0xFF3A2A50);
		g.text(this.font, label, (x1 + x2) / 2 - this.font.width(label) / 2, y1 + (y2 - y1 - 8) / 2 + 1, enabled ? (over ? 0xFFFFFFFF : TEXT) : DIM, true);
	}

	private static String itemName(String id) {
		try {
			int c = id.indexOf(':');
			Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(id.substring(0, c), id.substring(c + 1)));
			return new ItemStack(item).getHoverName().getString();
		} catch (Exception e) {
			return id;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
		super.extractRenderState(g, mx, my, delta);
		hover = 0;
		hoverArg = 0;
		int x = (this.width - W) / 2;
		int y = (this.height - H) / 2;
		boolean running = info.num(4) == 1;
		box(g, x, y, x + W, y + H, BG, LINE);
		g.fill(x + 3, y + 3, x + 13, y + 4, GOLD);
		g.fill(x + 3, y + 3, x + 4, y + 13, GOLD);
		g.fill(x + W - 13, y + H - 4, x + W - 3, y + H - 3, GOLD);
		g.fill(x + W - 4, y + H - 13, x + W - 3, y + H - 3, GOLD);
		g.text(this.font, Component.translatable("block.endermans-null.build_post").getString(), x + 14, y + 8, GOLD, true);
		g.fill(x + 10, y + 22, x + W - 10, y + 23, LINE_DIM);

		// Список схем
		g.text(this.font, Component.translatable("screen.endermans-null.build.schematics").getString(), x + 12, y + 28, DIM, true);
		int lx1 = x + 10;
		int lx2 = x + 150;
		int ly = y + 40;
		box(g, lx1, ly, lx2, ly + ROWS * 12 + 4, PANEL, LINE_DIM);
		listScroll = Math.max(0, Math.min(listScroll, Math.max(0, names.size() - ROWS)));
		for (int r = 0; r < ROWS; r++) {
			int idx = listScroll + r;
			if (idx >= names.size()) {
				break;
			}
			String name = names.get(idx);
			int ry = ly + 2 + r * 12;
			boolean over = !running && inside(mx, my, lx1 + 2, ry, lx2 - 2, ry + 12);
			if (over) {
				hover = 100;
				hoverArg = idx;
			}
			boolean sel = name.equals(info.schem());
			if (sel) {
				g.fill(lx1 + 2, ry, lx2 - 2, ry + 12, 0xD0402070);
			} else if (over) {
				g.fill(lx1 + 2, ry, lx2 - 2, ry + 12, 0x80301860);
			}
			boolean server = info.serverNames().contains(name);
			g.text(this.font, fit(name, 126), lx1 + 5, ry + 2, sel ? GOLD : (server ? TEXT : DIM), true);
		}
		if (names.isEmpty()) {
			int ty = ly + 6;
			for (String line : wrap(Component.translatable("screen.endermans-null.build.empty").getString(), 126)) {
				g.text(this.font, line, lx1 + 5, ty, DIM, true);
				ty += 11;
			}
		}

		// Поворот и смещение
		int rx = x + 160;
		g.text(this.font, Component.translatable("screen.endermans-null.build.rotation").getString(), rx, y + 32, DIM, true);
		button(g, mx, my, rx + 70, y + 28, rx + 86, y + 42, "<", 1, -1, !running);
		String deg = (info.num(0) * 90) + "°";
		g.text(this.font, deg, rx + 108 - this.font.width(deg) / 2, y + 32, GOLD, true);
		button(g, mx, my, rx + 130, y + 28, rx + 146, y + 42, ">", 1, 1, !running);
		String[] axes = {"X", "Y", "Z"};
		for (int a = 0; a < 3; a++) {
			int ay = y + 48 + a * 16;
			g.text(this.font, Component.translatable("screen.endermans-null.build.offset", axes[a]).getString(), rx, ay + 4, DIM, true);
			button(g, mx, my, rx + 70, ay, rx + 86, ay + 14, "-", 2 + a, -1, !running);
			String v = String.valueOf(info.num(1 + a));
			g.text(this.font, v, rx + 108 - this.font.width(v) / 2, ay + 4, GOLD, true);
			button(g, mx, my, rx + 130, ay, rx + 146, ay + 14, "+", 2 + a, 1, !running);
		}
		String size = info.num(7) + "x" + info.num(8) + "x" + info.num(9);
		g.text(this.font, Component.translatable("screen.endermans-null.build.size", size).getString(), rx, y + 100, TEXT, true);
		g.text(this.font, Component.translatable("screen.endermans-null.build.progress", info.num(11), info.num(10), info.num(12)).getString(), rx, y + 112, TEXT, true);
		button(g, mx, my, rx, y + 126, rx + 72, y + 142, Component.translatable("screen.endermans-null.build.outline").getString(), 9, 0, !info.schem().isEmpty());
		button(g, mx, my, rx + 76, y + 126, rx + 148, y + 142,
				Component.translatable(running ? "screen.endermans-null.build.stop" : "screen.endermans-null.build.start").getString(), 10, 0,
				running || !info.schem().isEmpty());

		boolean onServer = info.serverNames().contains(info.schem());
		boolean asking = System.currentTimeMillis() < confirmUntil;
		button(g, mx, my, rx, y + 146, rx + 148, y + 160,
				Component.translatable(asking ? "screen.endermans-null.build.delete_confirm" : "screen.endermans-null.build.delete").getString(), 11, 0,
				!running && onServer);

		// Материалы
		int my0 = y + 178;
		g.text(this.font, Component.translatable("screen.endermans-null.build.materials").getString(), x + 12, my0 - 11, DIM, true);
		box(g, x + 10, my0, x + W - 10, my0 + MAT_ROWS * 11 + 4, PANEL, LINE_DIM);
		int mats = info.matIds().size();
		matScroll = Math.max(0, Math.min(matScroll, Math.max(0, mats - MAT_ROWS)));
		for (int r = 0; r < MAT_ROWS; r++) {
			int idx = matScroll + r;
			if (idx >= mats) {
				break;
			}
			int need = info.matNums().get(idx * 2);
			int have = info.matNums().get(idx * 2 + 1);
			int ry = my0 + 3 + r * 11;
			g.text(this.font, fit(itemName(info.matIds().get(idx)), 190), x + 16, ry, TEXT, true);
			String counts = have + " / " + need;
			g.text(this.font, counts, x + W - 16 - this.font.width(counts), ry, have >= need ? GOOD : WARN, true);
		}

		// Группы
		int gy = y + 250;
		for (int gi = 1; gi <= NullArmy.GROUPS; gi++) {
			int bx = x + 10 + (gi - 1) * 37;
			boolean on = (info.num(5) & (1 << (gi - 1))) != 0;
			boolean over = inside(mx, my, bx, gy, bx + 35, gy + 14);
			if (over) {
				hover = 20 + gi;
			}
			box(g, bx, gy, bx + 35, gy + 14, on ? 0xD0402070 : (over ? 0x80301860 : PANEL), on ? LINE : LINE_DIM);
			g.fill(bx + 3, gy + 3, bx + 7, gy + 11, GROUP_COLORS[gi]);
			g.text(this.font, String.valueOf(gi), bx + 11, gy + 3, on ? GOLD : TEXT, true);
			if (on) {
				g.text(this.font, "+", bx + 24, gy + 3, GOOD, true);
			}
		}
		g.text(this.font, Component.translatable("screen.endermans-null.build.groups").getString(), x + 12, gy - 11, DIM, true);

		int status = info.num(13);
		String st = note.isEmpty() ? Component.translatable("screen.endermans-null.build.status." + status, info.num(6), info.num(14)).getString() : note;
		g.fill(x + 10, y + H - 26, x + W - 10, y + H - 25, LINE_DIM);
		g.text(this.font, fit(st, W - 28), x + 14, y + H - 21, note.isEmpty() && status == 0 ? GOOD : WARN, true);
		String hint = Component.translatable("screen.endermans-null.build.hint").getString();
		g.text(this.font, fit(hint, W - 20), x + W / 2 - this.font.width(fit(hint, W - 20)) / 2, y + H - 11, DIM, true);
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
		int step = event.hasShiftDown() ? 8 : 1;
		if (hover == 100 && hoverArg < names.size()) {
			choose(names.get(hoverArg), event.hasShiftDown());
			return true;
		}
		if (hover == 1) {
			send(1, hoverArg, "");
			return true;
		}
		if (hover >= 2 && hover <= 4) {
			send(hover, hoverArg * step, "");
			return true;
		}
		if (hover == 9) {
			send(7, 0, "");
			return true;
		}
		if (hover == 10) {
			send(5, 0, "");
			return true;
		}
		if (hover == 11) {
			if (System.currentTimeMillis() < confirmUntil) {
				confirmUntil = 0;
				send(9, 0, info.schem());
			} else {
				confirmUntil = System.currentTimeMillis() + 3000;
			}
			return true;
		}
		if (hover > 20 && hover <= 20 + NullArmy.GROUPS) {
			send(6, hover - 20, "");
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (scrollY != 0) {
			int x = (this.width - W) / 2;
			int y = (this.height - H) / 2;
			int dir = scrollY > 0 ? -1 : 1;
			if (inside((int) mouseX, (int) mouseY, x + 10, y + 40, x + 150, y + 40 + ROWS * 12 + 4)) {
				listScroll = Math.max(0, listScroll + dir);
				return true;
			}
			if (inside((int) mouseX, (int) mouseY, x + 10, y + 178, x + W - 10, y + 178 + MAT_ROWS * 11 + 4)) {
				matScroll = Math.max(0, matScroll + dir);
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}
}
