package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientLand;
import com.doctornowhere.client.world.ClientWar;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The war on one sheet of paper: whose land is whose, the roads, what is burning. Drag to move, scroll to zoom, click a
 * town to point the way. At dawn the same map shows what changed in the night before you get to touch it.
 */
public class WarMapScreen extends Look {
	private static final int DAWN = 170;
	private final JsonObject o;
	private final JsonArray towns, roads, nests, sides;
	private final boolean dawn;
	private final double half, px, pz;
	private double cx, cz, zoom;
	private boolean ready;
	private JsonObject over;

	private record Name(String text, int x, int y, boolean red, int weight) {}

	public WarMapScreen(JsonObject o, boolean dawn) {
		super(Text.literal("War map"));
		this.o = o;
		this.dawn = dawn;
		towns = o.getAsJsonArray("towns");
		roads = o.has("roads") ? o.getAsJsonArray("roads") : new JsonArray();
		nests = o.has("nests") ? o.getAsJsonArray("nests") : new JsonArray();
		sides = o.getAsJsonArray("sides");
		half = o.get("half").getAsDouble();
		px = o.get("x").getAsDouble();
		pz = o.get("z").getAsDouble();
		cx = px;
		cz = pz;
	}

	private int color(int owner) {
		return owner < 0 || owner >= sides.size() ? 0x2A2A2A : sides.get(owner).getAsJsonObject().get("color").getAsInt();
	}

	@Override
	protected void init() {
		if (!ready) {
			ready = true;
			ClientLand.draw(o);
			if (dawn) {
				ClientWar.sound("minecraft:item.book.page_turn", 0.8F, 1F);
			}
			zoom = size() / 2600.0;
		}
	}

	private int size() {
		return Math.min(height - 24, width - 170);
	}

	private int left() {
		return Math.max(8, (width - size() - 150) / 2);
	}

	private int sx(double wx) {
		return (int) (left() + size() / 2.0 + (wx - cx) * zoom);
	}

	private int sz(double wz) {
		return (int) (12 + size() / 2.0 + (wz - cz) * zoom);
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		int s = size(), l = left(), t = 12;
		float shown = dawn ? MathHelper.clamp((age + delta - 50) / 40F, 0, 1) : 1;
		if (dawn && age < DAWN) { // start close to where you are, and draw back
			float f = Math.min(1, (age + delta) / 60F);
			zoom = s / MathHelper.lerp(f * f * (3 - 2 * f), 1900.0, 5200.0);
		}
		sheet(g, PAPER, l - 6, t - 6, s + 12, s + 12);
		g.enableScissor(l, t, l + s, t + s);
		if (ClientLand.ready) {
			int x0 = sx(ClientLand.x0), z0 = sz(ClientLand.z0), w = sx(ClientLand.x0 + ClientLand.wide) - x0, h = sz(ClientLand.z0 + ClientLand.tall) - z0;
			layer(g, zoom * MinecraftClient.getInstance().getWindow().getScaleFactor() < 0.3 ? ClientLand.FAR : ClientLand.NEAR, x0, z0, w, h, 1);
			if (dawn && shown < 1) layer(g, ClientLand.BEFORE, x0, z0, w, h, 1 - shown);
			if (shown > 0) layer(g, ClientLand.NOW, x0, z0, w, h, shown);
		} else for (var r : roads) { // the drawing is still wet
			JsonArray p = r.getAsJsonArray();
			for (int i = 0; i + 3 < p.size(); i += 2) stroke(g, sx(p.get(i).getAsDouble()), sz(p.get(i + 1).getAsDouble()), sx(p.get(i + 2).getAsDouble()), sz(p.get(i + 3).getAsDouble()), 0x90503C28);
		}
		if (o.has("aims")) for (var r : o.getAsJsonArray("aims")) aim(g, r.getAsJsonArray());
		if (o.has("sea") && zoom > 0.03) for (var r : o.getAsJsonArray("sea")) ship(g, r.getAsJsonObject());
		if (o.has("rails") && zoom > 0.03) for (var r : o.getAsJsonArray("rails")) rail(g, r.getAsJsonObject());
		for (var n : nests) {
			JsonArray a = n.getAsJsonArray();
			int x = sx(a.get(0).getAsDouble()), y = sz(a.get(1).getAsDouble()), k = 3 + a.get(2).getAsInt();
			for (int i = -k - 2; i <= k + 2; i++) { // a stain, and three cuts across it
				int f = (int) Math.sqrt(Math.max(0, (k + 2.5) * (k + 2.5) - i * i)), q = f * (3 + (i * 7 + x & 1)) / 4;
				g.fill(x - q, y + i, x + f, y + i + 1, 0x90350806);
			}
			for (int c = -1; c <= 1; c++) for (int i = -k; i <= k; i++) g.fill(x + c * 3 - i / 2, y + i, x + c * 3 - i / 2 + (Math.abs(i) < k - 1 ? 2 : 1), y + i + 1, 0xFF120505);
		}
		if (o.has("ruins") && zoom > 0.05) for (var n : o.getAsJsonArray("ruins")) { // places with a story, as a broken arch
			int x = sx(n.getAsJsonArray().get(0).getAsDouble()), y = sz(n.getAsJsonArray().get(1).getAsDouble());
			g.fill(x - 4, y - 3, x - 1, y + 4, INK);
			g.fill(x + 2, y - 1, x + 5, y + 4, INK);
			g.fill(x - 4, y - 5, x + 2, y - 2, INK);
			g.fill(x - 3, y - 2, x - 2, y + 3, 0xFFB8A888);
			g.fill(x + 3, y, x + 4, y + 3, 0xFFB8A888);
			g.fill(x - 3, y - 4, x + 1, y - 3, 0xFFB8A888);
		}
		over = null;
		List<JsonObject> order = new ArrayList<>();
		for (var e : towns) order.add(e.getAsJsonObject());
		order.sort(Comparator.comparingInt(q -> q.get("size").getAsInt())); // the big ones on top
		List<Name> names = new ArrayList<>();
		int less = zoom < 0.034 ? 2 : zoom < 0.066 ? 1 : 0; // seen from further off, a town is a smaller mark
		for (JsonObject q : order) {
			int size = MathHelper.clamp(q.get("size").getAsInt(), 0, 2), mark = size - less, x = sx(q.get("x").getAsDouble()), y = sz(q.get("z").getAsDouble());
			if (x < l - 20 || y < t - 20 || x > l + s + 20 || y > t + s + 20) continue;
			int owner = q.get("owner").getAsInt(), was = q.has("was") ? q.get("was").getAsInt() : owner;
			boolean changed = dawn && was != owner, seen = q.get("seen").getAsBoolean(), battle = q.get("battle").getAsBoolean(), pointed = q.get("id").getAsInt() == o.get("pointAt").getAsInt();
			int k = mark < 0 ? 2 : 4 + mark * 3;
			boolean on = Math.abs(mx - x) <= k + 3 && Math.abs(my - y) <= k + 3;
			if (on) over = q;
			if (mark < -1 && !changed && !battle && !pointed && !on) continue;
			int c = 0xFF000000 | (owner == -2 ? 0x141010 : color(dawn && shown < 0.5F ? was : owner));
			if (mark < 0) {
				int r = size == 0 ? 1 : 2;
				g.fill(x - r - 1, y - r, x + r + 2, y + r + 1, INK);
				g.fill(x - r, y - r - 1, x + r + 1, y + r + 2, INK);
				g.fill(x - r, y - r, x + r + 1, y + r + 1, c);
			} else town(g, x, y, mark, c, seen, owner == -2);
			if (battle || changed && (age / 6 & 1) == 0) for (int i = 0; i < 4; i++) { // on fire
				int fx = x - k + i * (2 * k + 1) / 4, fh = 3 + (int) (3 * Math.abs(MathHelper.sin(age * 0.5F + i * 2)));
				g.fill(fx, y - k - 2 - fh, fx + 2, y - k - 1, i % 2 == 0 ? 0xFFD86A1E : 0xFFB02A12);
			}
			if (pointed) g.fill(x - k - 3, y + k + 3, x + k + 4, y + k + 4, RED);
			if (on || changed || pointed || size == 2 || zoom > (seen ? size == 1 ? 0.04 : 0.08 : 0.16)) names.add(new Name(q.get("name").getAsString(), x, y + k + 3, on || changed, on ? 9 : changed ? 8 : pointed ? 7 : size * 2 + (seen ? 1 : 0)));
		}
		names.sort(Comparator.comparingInt(n -> -n.weight));
		List<int[]> taken = new ArrayList<>();
		for (Name n : names) { // the ones that matter first, and none on top of another
			int w = textRenderer.getWidth(n.text), nx = n.x - w / 2;
			int[] box = {nx - 2, n.y - 1, nx + w + 2, n.y + 9};
			boolean free = true;
			for (int[] q : taken) if (box[0] < q[2] && box[2] > q[0] && box[1] < q[3] && box[3] > q[1]) free = false;
			if (!free) continue;
			taken.add(box);
			for (int d = 0; d < 4; d++) g.drawText(textRenderer, n.text, nx + (d == 0 ? 1 : d == 1 ? -1 : 0), n.y + (d == 2 ? 1 : d == 3 ? -1 : 0), 0xB0D8C8A4, false); // cut out of the drawing so it can be read
			g.drawText(textRenderer, n.text, nx, n.y, n.red ? RED : INK, false);
		}
		marching = null;
		if (o.has("fights")) for (var n : o.getAsJsonArray("fights")) { // two blades across each other
			JsonObject q = n.getAsJsonObject();
			int x = sx(q.get("x").getAsDouble()), y = sz(q.get("z").getAsDouble());
			for (int i = -5; i <= 5; i++) {
				g.fill(x + i, y + i, x + i + 2, y + i + 1, 0xFF000000 | color(q.get("a").getAsInt()));
				g.fill(x + i, y - i, x + i + 2, y - i + 1, 0xFF000000 | color(q.get("b").getAsInt()));
			}
			if ((age / 8 & 1) == 0) g.fill(x - 1, y - 1, x + 2, y + 2, 0xFFD86A1E);
			if (Math.abs(mx - x) < 7 && Math.abs(my - y) < 7) marching = q;
		}
		if (o.has("armies")) for (var n : o.getAsJsonArray("armies")) { // a small flag for every army
			JsonObject q = n.getAsJsonObject();
			int x = sx(q.get("x").getAsDouble()), y = sz(q.get("z").getAsDouble()), k = q.get("n").getAsInt(), w = k > 400 ? 8 : k > 120 ? 6 : 5;
			g.fill(x, y - 9, x + 1, y + 2, INK);
			g.fill(x + 1, y - 10, x + w + 2, y - 9 + w / 2 + 2, INK);
			g.fill(x + 1, y - 9, x + w + 1, y - 9 + w / 2 + 1, 0xFF000000 | color(q.get("side").getAsInt()));
			if (mx >= x - 2 && mx <= x + w + 3 && my >= y - 12 && my <= y + 4) marching = q;
		}
		if (o.has("mx")) { // nobody drew this one
			int x = sx(o.get("mx").getAsDouble()), y = sz(o.get("mz").getAsDouble());
			for (int i = -4; i <= 4; i++) {
				g.fill(x + i, y + i, x + i + 2, y + i + 1, 0xE0100808);
				g.fill(x + i, y - i, x + i + 2, y - i + 1, 0xE0100808);
			}
		}
		arrow(g, sx(px), sz(pz), o.get("yaw").getAsFloat());
		compass(g, l + s - 24, t + 26);
		scale(g, l + 8, t + s - 12 - (dawn && age > 60 ? 52 : 0));
		g.disableScissor();
		side(g, l + s + 16, t);
		if (dawn && o.has("news") && age > 60) {
			String news = o.get("news").getAsString();
			int a = MathHelper.clamp((age - 60) * 9, 8, 205);
			g.fillGradient(l, t + s - 70, l + s, t + s - 50, 0x0E0B08, a << 24 | 0x0E0B08);
			g.fill(l, t + s - 50, l + s, t + s, a << 24 | 0x0E0B08);
			int bright = MathHelper.clamp((age - 60) * 12, 8, 255);
			SceneScreen.title(g, textRenderer, "Day " + o.get("day").getAsInt(), "", l + s / 2, t + s - 46, bright);
			var lines = textRenderer.wrapLines(net.minecraft.text.Text.literal(news), s - 16);
			for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawText(textRenderer, lines.get(i), l + s / 2 - textRenderer.getWidth(lines.get(i)) / 2, t + s - 25 + i * 10, bright << 24 | 0xC8BCA8, true);
		}
	}

	/** The army or the battle under the pointer. */
	private JsonObject marching;

	private String who(int side) {
		return side < 0 || side >= sides.size() ? "Nobody" : sides.get(side).getAsJsonObject().get("name").getAsString();
	}

	private int lines(DrawContext g, int x, int y, int w, int color, String s) {
		for (var line : textRenderer.wrapLines(Text.literal(s), w)) g.drawText(textRenderer, line, x, (y += 11) - 11, color, false);
		return y;
	}

	private void side(DrawContext g, int x, int y) {
		int w = Math.min(150, width - x - 6);
		g.drawText(textRenderer, "Day " + o.get("day").getAsInt(), x, y, 0xFFE8DCC4, false);
		y += 14;
		if (marching != null && over == null) {
			JsonObject q = marching;
			if (q.has("an")) {
				y = lines(g, x, y, w, 0xFFF0C890, "Battle at " + q.get("name").getAsString());
				y = lines(g, x, y, w, 0xFFB8AC98, who(q.get("a").getAsInt()) + ": " + q.get("an").getAsInt() + ", " + q.get("af").getAsString());
				y = lines(g, x, y, w, 0xFFB8AC98, who(q.get("b").getAsInt()) + ": " + q.get("bn").getAsInt() + ", " + q.get("bf").getAsString());
			} else {
				y = lines(g, x, y, w, 0xFFF0C890, q.get("name").getAsString());
				if (q.has("cargo")) y = lines(g, x, y, w, 0xFFB8AC98, "Carrying " + q.get("cargo").getAsString());
				y = lines(g, x, y, w, 0xFFB8AC98, "About " + q.get("n").getAsInt() + " people, " + q.get("doing").getAsString());
				if (q.has("wheels")) y = lines(g, x, y, w, 0xFFB8AC98, "With " + q.get("wheels").getAsString());
				if (!q.get("led").getAsString().isEmpty()) y = lines(g, x, y, w, 0xFFB8AC98, "Led by " + q.get("led").getAsString());
			}
			y += 6;
		} else if (over != null) {
			int owner = over.get("owner").getAsInt();
			g.drawText(textRenderer, over.get("name").getAsString(), x, y, 0xFFF0C890, false);
			String[] kinds = {"Village", "City", "Big city"};
			String who = owner == -2 ? "Nobody left alive" : owner < 0 ? "Nobody" : sides.get(owner).getAsJsonObject().get("name").getAsString();
			g.drawText(textRenderer, kinds[MathHelper.clamp(over.get("size").getAsInt(), 0, 2)] + (over.get("battle").getAsBoolean() ? ", under attack" : ""), x, y + 11, 0xFFB8AC98, false);
			for (var line : textRenderer.wrapLines(Text.literal(who), w)) g.drawText(textRenderer, line, x, (y += 11) + 11, 0xFFB8AC98, false);
			int d = (int) Math.hypot(over.get("x").getAsDouble() - px, over.get("z").getAsDouble() - pz);
			g.drawText(textRenderer, d + " blocks away", x, y + 22, 0xFFB8AC98, false);
			if (over.get("id").getAsInt() >= 0) g.drawText(textRenderer, "Click to point the way", x, y + 33, 0xFF807868, false);
			y += 50;
			if (over.has("people")) {
				y = lines(g, x, y - 4, w, 0xFFB8AC98, over.get("kind").getAsString() + ", " + over.get("people").getAsInt() + " people. Prosperity " + over.get("prosperity").getAsInt() + (over.has("damage") ? ". Damaged" : ""));
				y += 6;
			}
		} else y += 4;
		String mine = o.get("mine").getAsString();
		int[] held = new int[sides.size()];
		for (var e : towns) {
			int owner = e.getAsJsonObject().get("owner").getAsInt();
			if (owner >= 0 && owner < held.length) held[owner]++;
		}
		for (int i = 0; i < sides.size() && y < height - 74; i++) {
			if (held[i] == 0) continue;
			g.fill(x, y + 1, x + 6, y + 7, 0xFF000000 | color(i));
			String n = sides.get(i).getAsJsonObject().get("name").getAsString();
			boolean me = com.doctornowhere.war.Faction.at(i).id.equals(mine);
			g.drawText(textRenderer, textRenderer.trimToWidth(n, w - 24), x + 10, y, me ? 0xFFF0C890 : 0xFFA89C88, false);
			g.drawText(textRenderer, String.valueOf(held[i]), x + w - 10, y, 0xFF807868, false);
			y += 11;
		}
		y = height - 58; // what the marks mean
		g.fill(x, y + 2, x + 14, y + 7, 0xFF3A2A1C);
		g.fill(x, y + 3, x + 14, y + 6, 0xFF94744A);
		g.drawText(textRenderer, "Road", x + 20, y, 0xFFA89C88, false);
		g.fill(x, y + 12, x + 7, y + 20, 0xFF6A4038);
		g.fill(x + 7, y + 12, x + 14, y + 20, 0xFF3E5468);
		g.fill(x + 6, y + 12, x + 8, y + 20, INK);
		g.drawText(textRenderer, "Border", x + 20, y + 12, 0xFFA89C88, false);
		if (o.has("armies")) {
			g.fill(x + 70, y, x + 71, y + 9, INK);
			g.fill(x + 71, y, x + 78, y + 5, 0xFF9A4A3A);
			g.drawText(textRenderer, "Army", x + 84, y, 0xFFA89C88, false);
			for (int i = 0; i < 8; i++) {
				g.fill(x + 70 + i, y + 12 + i, x + 72 + i, y + 13 + i, 0xFFC8B48C);
				g.fill(x + 70 + i, y + 19 - i, x + 72 + i, y + 20 - i, 0xFFC8B48C);
			}
			g.drawText(textRenderer, "Battle", x + 84, y + 12, 0xFFA89C88, false);
		}
		g.fill(x + 1, y + 24, x + 13, y + 32, 0xFF350806);
		for (int c = 0; c < 3; c++) g.fill(x + 3 + c * 3, y + 25, x + 5 + c * 3, y + 31, 0xFF120505);
		g.drawText(textRenderer, "Monster nest", x + 20, y + 24, 0xFFA89C88, false);
		g.fill(x, y + 36, x + 14, y + 44, 0xFFC8B48C);
		g.drawText(textRenderer, "Not explored", x + 20, y + 36, 0xFFA89C88, false);
	}

	private static void layer(DrawContext g, Identifier id, int x, int y, int w, int h, float a) {
		g.drawTexture(RenderPipelines.GUI_TEXTURED, id, x, y, 0F, 0F, w, h, w, h, (int) (255 * MathHelper.clamp(a, 0, 1)) << 24 | 0xFFFFFF);
	}

	/** Houses for a village, walls and a tower for a city, and more of everything for a big one, under the flag of whoever holds it. */
	private static void town(DrawContext g, int x, int y, int size, int flag, boolean seen, boolean dead) {
		int wall = dead ? 0xFF2C2420 : seen ? 0xFFD9CBA8 : 0xFFB6A684, dark = dead ? 0xFF1A1412 : seen ? 0xFFA08C68 : 0xFF8E7E60, roof = dead ? 0xFF120C0C : seen ? 0xFF7A3E2C : 0xFF6E5C48;
		int[][] houses = switch (MathHelper.clamp(size, 0, 2)) { // where, how wide, how tall
			case 0 -> new int[][]{{-4, -2, 4, 2}, {1, -1, 4, 2}, {-2, 2, 4, 2}};
			case 1 -> new int[][]{{-6, -3, 4, 3}, {3, -3, 4, 3}, {-1, -4, 3, 6}, {-7, 2, 5, 3}, {-1, 3, 4, 2}, {4, 2, 4, 3}};
			default -> new int[][]{{-9, -4, 4, 4}, {-4, -6, 4, 7}, {1, -5, 3, 5}, {5, -4, 5, 4}, {-10, 1, 5, 3}, {-4, 2, 4, 3}, {1, 1, 4, 5}, {6, 1, 5, 3}, {-7, 5, 5, 3}, {-1, 6, 4, 2}, {4, 5, 5, 3}};
		};
		if (size > 0) { // the wall around it
			int w = size == 1 ? 9 : 13, h = size == 1 ? 7 : 10;
			for (int i = -h; i <= h; i++) {
				int f = (int) (w * Math.sqrt(1 - i * i / (double) (h * h + 4)));
				g.fill(x - f, y + i, x + f + 1, y + i + 1, 0x70302418);
				g.fill(x - f - 1, y + i, x - f + 1, y + i + 1, 0xE0261D16);
				g.fill(x + f, y + i, x + f + 2, y + i + 1, 0xE0261D16);
			}
			g.fill(x - w / 3, y - h - 1, x + w / 3 + 1, y - h + 1, 0xE0261D16);
			g.fill(x - w / 3, y + h, x + w / 3 + 1, y + h + 2, 0xE0261D16);
		}
		for (int[] q : houses) {
			int a = x + q[0], b = y + q[1], w = q[2], h = q[3];
			g.fill(a - 1, b - 3, a + w + 1, b + h + 1, INK);
			g.fill(a, b, a + w, b + h, wall);
			g.fill(a + w - 1, b, a + w, b + h, dark);
			g.fill(a, b - 2, a + w, b, roof);
			if (h > 3) g.fill(a + 1, b + 1, a + 2, b + 2, INK);
		}
		int top = y - (size == 0 ? 11 : size == 1 ? 15 : 18), pole = x + (size == 0 ? 0 : 1);
		g.fill(pole, top, pole + 1, y - 3 - size, INK);
		g.fill(pole + 1, top - 1, pole + 8, top + 5, INK);
		g.fill(pole + 1, top, pole + 7, top + 4, flag);
		g.fill(pole + 6, top + 1, pole + 7, top + 3, INK);
	}

	private void compass(DrawContext g, int x, int y) {
		for (int i = 0; i <= 13; i++) {
			int w = Math.max(0, 3 - i / 4);
			g.fill(x - w, y - i, x + 1, y - i + 1, 0xE02A211A);
			g.fill(x, y - i, x + w + 1, y - i + 1, 0xE07A1C16);
			g.fill(x - w, y + i, x + 1, y + i + 1, 0xE06E5C48);
			g.fill(x, y + i, x + w + 1, y + i + 1, 0xE02A211A);
			if (i > 9) continue;
			w = Math.max(0, 2 - i / 4);
			g.fill(x - i, y - w, x - i + 1, y + w + 1, 0xE02A211A);
			g.fill(x + i, y - w, x + i + 1, y + w + 1, 0xE06E5C48);
		}
		g.drawText(textRenderer, "N", x - 2, y - 23, INK, false);
	}

	private void scale(DrawContext g, int x, int y) {
		int blocks = 100;
		for (int b : new int[]{200, 500, 1000, 2000}) if (blocks * zoom < 45) blocks = b;
		int w = (int) (blocks * zoom);
		String text = blocks + " blocks";
		g.fill(x - 3, y - 11, x + Math.max(w, textRenderer.getWidth(text)) + 4, y + 6, 0x90D8C8A4);
		g.drawText(textRenderer, text, x, y - 9, INK, false);
		g.fill(x, y, x + w + 1, y + 3, INK);
		g.fill(x + w / 4, y + 1, x + w / 2, y + 2, 0xFFD8C8A4);
		g.fill(x + w * 3 / 4, y + 1, x + w, y + 2, 0xFFD8C8A4);
	}

	/** A line with sleepers across it; a red cross where it is cut; the train, if there is one. */
	/** Dots over the water, and a small boat somewhere on them. */
	/** A crown over a capital that has to fall, crossed out when it has, or a table. */
	private void aim(DrawContext g, JsonArray r) {
		int x = sx(r.get(0).getAsDouble()), y = sz(r.get(1).getAsDouble()) - 24, how = r.get(2).getAsInt(), c = how == 1 ? 0xFFFFD860 : how == 2 ? 0xFF8A7A60 : 0xFFD8A030;
		g.fill(x - 6, y - 5, x + 7, y + 5, 0xB0181210);
		if (how == 3) {
			g.fill(x - 5, y - 1, x + 6, y + 1, 0xFFE8DCC0);
			g.fill(x - 4, y + 1, x - 3, y + 4, 0xFFE8DCC0);
			g.fill(x + 4, y + 1, x + 5, y + 4, 0xFFE8DCC0);
			return;
		}
		g.fill(x - 4, y + 1, x + 5, y + 3, c);
		for (int k = -4; k <= 4; k += 4) g.fill(x + k, y - (k == 0 ? 4 : 2), x + k + 1, y + 1, c);
		g.fill(x - 3, y, x - 1, y + 1, c);
		g.fill(x + 2, y, x + 4, y + 1, c);
		if (how == 2) for (int k = -5; k <= 5; k++) g.fill(x + k, y - k * 4 / 5, x + k + 1, y - k * 4 / 5 + 1, 0xFFB02418);
	}

	private void ship(DrawContext g, JsonObject r) {
		if (r.has("p")) {
			JsonArray p = r.getAsJsonArray("p");
			double carry = 0;
			for (int i = 0; i + 3 < p.size(); i += 2) {
				double x1 = sx(p.get(i).getAsDouble()), y1 = sz(p.get(i + 1).getAsDouble()), x2 = sx(p.get(i + 2).getAsDouble()), y2 = sz(p.get(i + 3).getAsDouble()), d = Math.hypot(x2 - x1, y2 - y1);
				for (; carry < d; carry += 5) g.fill((int) (x1 + (x2 - x1) * carry / d), (int) (y1 + (y2 - y1) * carry / d), (int) (x1 + (x2 - x1) * carry / d) + 1, (int) (y1 + (y2 - y1) * carry / d) + 1, 0xC02A4A5C);
				carry -= d;
			}
		}
		int x = sx(r.get("sx").getAsDouble()), y = sz(r.get("sz").getAsDouble());
		String t = r.get("t").getAsString();
		int c = t.equals("blockade") ? 0xFFB02418 : t.equals("troops") ? 0xFF6E7A3C : 0xFFE0D2B0;
		g.fill(x - 5, y, x + 6, y + 1, 0xFF181210);
		g.fill(x - 4, y + 1, x + 5, y + 3, 0xFF181210);
		g.fill(x - 4, y, x + 5, y + 1, c);
		g.fill(x - 1, y - 4, x + 1, y, 0xFF181210);
		if (t.equals("blockade")) for (int k = -7; k <= 7; k++) if ((k & 1) == 0) {
			int h = (int) Math.sqrt(49 - k * k);
			g.fill(x + k, y - h, x + k + 1, y - h + 1, c);
			g.fill(x + k, y + h, x + k + 1, y + h + 1, c);
		}
	}

	private void rail(DrawContext g, JsonObject r) {
		JsonArray p = r.getAsJsonArray("p");
		boolean run = r.get("run").getAsBoolean();
		int ink = run ? 0xE0241C16 : 0x70241C16;
		double carry = 0;
		for (int i = 0; i + 3 < p.size(); i += 2) {
			double x1 = sx(p.get(i).getAsDouble()), y1 = sz(p.get(i + 1).getAsDouble()), x2 = sx(p.get(i + 2).getAsDouble()), y2 = sz(p.get(i + 3).getAsDouble()), d = Math.hypot(x2 - x1, y2 - y1);
			stroke(g, (int) x1, (int) y1, (int) x2, (int) y2, ink);
			if (d < 0.01) continue;
			double ux = (x2 - x1) / d, uy = (y2 - y1) / d;
			for (carry = Math.max(0, carry); carry < d; carry += 5) for (int k = -2; k <= 2; k++) if (k != 0) {
				int x = (int) Math.round(x1 + ux * carry - uy * k), y = (int) Math.round(y1 + uy * carry + ux * k);
				g.fill(x, y, x + 1, y + 1, ink);
			}
			carry -= d;
		}
		JsonArray cut = r.getAsJsonArray("cut");
		for (int i = 0; i + 1 < cut.size(); i += 2) {
			int x = sx(cut.get(i).getAsDouble()), y = sz(cut.get(i + 1).getAsDouble());
			for (int k = -3; k <= 3; k++) {
				g.fill(x + k, y + k, x + k + 2, y + k + 1, 0xFFB02418);
				g.fill(x - k, y + k, x - k + 2, y + k + 1, 0xFFB02418);
			}
		}
		if (r.has("tx")) {
			int x = sx(r.get("tx").getAsDouble()), y = sz(r.get("tz").getAsDouble());
			boolean guns = r.get("t").getAsString().equals("armored"), men = r.get("t").getAsString().equals("troops");
			g.fill(x - 4, y - 3, x + 5, y + 3, 0xFF181210);
			g.fill(x - 3, y - 2, x + 4, y + 2, guns ? 0xFFB02418 : men ? 0xFF6E7A3C : 0xFFE0D2B0);
			g.fill(x + 2, y - 5, x + 4, y - 2, 0xFF181210);
		}
	}

	private static void stroke(DrawContext g, int x1, int y1, int x2, int y2, int color) {
		int n = Math.max(1, Math.min(400, Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1))));
		for (int i = 0; i < n; i++) if ((i / 5 & 1) == 0) {
			int x = x1 + (x2 - x1) * i / n, y = y1 + (y2 - y1) * i / n;
			g.fill(x, y, x + 1, y + 1, color);
		}
	}

	private static void arrow(DrawContext g, int x, int y, float yaw) {
		var m = g.getMatrices();
		m.pushMatrix();
		m.translate(x + 0.5F, y + 0.5F);
		m.rotate((yaw + 180) * MathHelper.RADIANS_PER_DEGREE);
		for (int i = 0; i < 8; i++) g.fill(-i / 2 - 1, i - 6, i / 2 + 1, i - 5, 0xFFF2EAD8);
		for (int i = 0; i < 6; i++) g.fill(-i / 2, i - 4, i / 2, i - 3, RED);
		m.popMatrix();
	}

	@Override
	public void tick() {
		super.tick();
		if (age % 20 == 5) ClientLand.draw(o);
		if (dawn && age == 70) for (var e : towns) {
			JsonObject t = e.getAsJsonObject();
			if (!t.has("was") || t.get("was").getAsInt() == t.get("owner").getAsInt()) continue;
			ClientWar.sound("blast_far", 0.8F, 0.6F);
			break;
		}
		if (dawn && age > DAWN + 90) close();
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (over != null && over.get("id").getAsInt() >= 0) {
			int id = over.get("id").getAsInt();
			o.addProperty("pointAt", o.get("pointAt").getAsInt() == id ? -1 : id);
			ClientWar.act("point " + id);
			return true;
		}
		return super.mouseClicked(click, doubled);
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		cx = MathHelper.clamp(cx - dx / zoom, -half, half);
		cz = MathHelper.clamp(cz - dy / zoom, -half, half);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		zoom = MathHelper.clamp(zoom * (vertical > 0 ? 1.2 : 1 / 1.2), size() / (half * 2.1), 1.2);
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (dawn && key.isEnterOrSpace()) {
			close();
			return true;
		}
		return super.keyPressed(key);
	}
}
