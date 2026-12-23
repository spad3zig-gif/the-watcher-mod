package com.doctornowhere.client.screen;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.world.ClientWar;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/**
 * The war on one sheet of paper: whose land is whose, the roads, what is burning. Drag to move, scroll to zoom, click a
 * town to point the way. At dawn the same map shows what changed in the night before you get to touch it.
 */
public class WarMapScreen extends Look {
	private static final int LAND = 256;
	private static final Identifier NOW = DoctorNowhereMod.id("war_map_now"), BEFORE = DoctorNowhereMod.id("war_map_before");
	private static final int DAWN = 170;
	private final JsonObject o;
	private final JsonArray towns, roads, nests, sides;
	private final boolean dawn;
	private final double half, px, pz;
	private double cx, cz, zoom;
	private boolean ready;
	private JsonObject over;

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

	/** Whose land it is, washed over the paper in each side's color, with a line where two of them meet. */
	private void paint(Identifier id, String which) {
		int n = towns.size();
		double[] x = new double[n], z = new double[n];
		int[] who = new int[n];
		boolean[] known = new boolean[n];
		for (int i = 0; i < n; i++) {
			JsonObject t = towns.get(i).getAsJsonObject();
			x[i] = t.get("x").getAsDouble();
			z[i] = t.get("z").getAsDouble();
			who[i] = t.has(which) ? t.get(which).getAsInt() : t.get("owner").getAsInt();
			known[i] = true;
		}
		int[] near = new int[LAND * LAND];
		double[] far = new double[LAND * LAND];
		for (int j = 0; j < LAND; j++) for (int i = 0; i < LAND; i++) {
			double wx = (i + 0.5) / LAND * half * 2 - half, wz = (j + 0.5) / LAND * half * 2 - half, best = Double.MAX_VALUE;
			wx += 90 * MathHelper.sin((float) wz * 0.006F) + 40 * MathHelper.sin((float) wz * 0.019F + 2);
			wz += 90 * MathHelper.sin((float) wx * 0.0055F + 1) + 40 * MathHelper.sin((float) wx * 0.021F);
			int b = -1;
			for (int k = 0; k < n; k++) {
				double d = (wx - x[k]) * (wx - x[k]) + (wz - z[k]) * (wz - z[k]);
				if (d < best) {
					best = d;
					b = k;
				}
			}
			near[j * LAND + i] = b < 0 ? -3 : who[b];
			far[j * LAND + i] = Math.sqrt(best);
		}
		NativeImage img = new NativeImage(LAND, LAND, true);
		for (int j = 0; j < LAND; j++) for (int i = 0; i < LAND; i++) {
			int w = near[j * LAND + i];
			boolean edge = i > 0 && near[j * LAND + i - 1] != w || j > 0 && near[(j - 1) * LAND + i] != w;
			double fade = MathHelper.clamp(1.15 - far[j * LAND + i] / 620, 0, 1);
			int a = fade <= 0 ? 0 : (int) (edge ? 150 * fade : ((i + j) % 4 == 0 ? 104 : 74) * fade), c = w == -2 ? 0x141010 : color(w);
			img.setColorArgb(i, j, a << 24 | (edge ? (c >> 17 & 127) << 16 | (c >> 9 & 127) << 8 | (c >> 1 & 127) : c));
		}
		MinecraftClient.getInstance().getTextureManager().registerTexture(id, new NativeImageBackedTexture(id::toString, img));
	}

	@Override
	protected void init() {
		if (!ready) {
			ready = true;
			paint(NOW, "owner");
			if (dawn) {
				paint(BEFORE, "was");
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
		int x0 = sx(-half), z0 = sz(-half), w = (int) (half * 2 * zoom);
		if (dawn && shown < 1) g.drawTexture(RenderPipelines.GUI_TEXTURED, BEFORE, x0, z0, 0F, 0F, w, w, w, w, (int) (255 * (1 - shown)) << 24 | 0xFFFFFF);
		if (shown > 0) g.drawTexture(RenderPipelines.GUI_TEXTURED, NOW, x0, z0, 0F, 0F, w, w, w, w, (int) (255 * shown) << 24 | 0xFFFFFF);
		for (var r : roads) {
			JsonArray p = r.getAsJsonArray();
			for (int i = 0; i + 3 < p.size(); i += 2) stroke(g, sx(p.get(i).getAsDouble()), sz(p.get(i + 1).getAsDouble()), sx(p.get(i + 2).getAsDouble()), sz(p.get(i + 3).getAsDouble()), 0x90503C28);
		}
		for (var n : nests) {
			JsonArray a = n.getAsJsonArray();
			int x = sx(a.get(0).getAsDouble()), y = sz(a.get(1).getAsDouble()), k = 2 + a.get(2).getAsInt();
			for (int i = -k; i <= k; i++) {
				g.fill(x + i, y + i, x + i + 1, y + i + 1, 0xFF5A0E0C);
				g.fill(x + i, y - i, x + i + 1, y - i + 1, 0xFF5A0E0C);
			}
		}
		over = null;
		for (var e : towns) {
			JsonObject q = e.getAsJsonObject();
			int x = sx(q.get("x").getAsDouble()), y = sz(q.get("z").getAsDouble()), k = 2 + q.get("size").getAsInt() * 2;
			if (x < l - 20 || y < t - 20 || x > l + s + 20 || y > t + s + 20) continue;
			int owner = q.get("owner").getAsInt(), was = q.has("was") ? q.get("was").getAsInt() : owner;
			boolean changed = dawn && was != owner, seen = q.get("seen").getAsBoolean();
			int c = 0xFF000000 | (owner == -2 ? 0x141010 : color(dawn && shown < 0.5F ? was : owner));
			g.fill(x - k - 1, y - k - 1, x + k + 2, y + k + 2, INK);
			g.fill(x - k, y - k, x + k + 1, y + k + 1, seen ? c : 0xFFC8B48C);
			if (!seen) g.fill(x - k + 1, y - k + 1, x + k, y + k, c);
			if (q.get("battle").getAsBoolean() || changed && (age / 6 & 1) == 0) for (int i = 0; i < 4; i++) { // on fire
				int fx = x - k + i * (2 * k + 1) / 4, fh = 3 + (int) (3 * Math.abs(MathHelper.sin(age * 0.5F + i * 2)));
				g.fill(fx, y - k - 2 - fh, fx + 2, y - k - 1, i % 2 == 0 ? 0xFFD86A1E : 0xFFB02A12);
			}
			if (q.get("id").getAsInt() == o.get("pointAt").getAsInt()) g.fill(x - k - 3, y + k + 3, x + k + 4, y + k + 4, RED);
			boolean on = Math.abs(mx - x) <= k + 3 && Math.abs(my - y) <= k + 3;
			if (on) over = q;
			if (on || zoom > 0.16 || q.get("size").getAsInt() == 2 || changed) {
				String name = q.get("name").getAsString();
				g.drawText(textRenderer, name, x - textRenderer.getWidth(name) / 2, y + k + 4, on || changed ? RED : INK, false);
			}
		}
		if (o.has("mx")) { // nobody drew this one
			int x = sx(o.get("mx").getAsDouble()), y = sz(o.get("mz").getAsDouble());
			for (int i = -4; i <= 4; i++) {
				g.fill(x + i, y + i, x + i + 2, y + i + 1, 0xE0100808);
				g.fill(x + i, y - i, x + i + 2, y - i + 1, 0xE0100808);
			}
		}
		arrow(g, sx(px), sz(pz), o.get("yaw").getAsFloat());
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

	private void side(DrawContext g, int x, int y) {
		int w = Math.min(150, width - x - 6);
		g.drawText(textRenderer, "Day " + o.get("day").getAsInt(), x, y, 0xFFE8DCC4, false);
		y += 14;
		if (over != null) {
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
		} else y += 4;
		String mine = o.get("mine").getAsString();
		int[] held = new int[sides.size()];
		for (var e : towns) {
			int owner = e.getAsJsonObject().get("owner").getAsInt();
			if (owner >= 0 && owner < held.length) held[owner]++;
		}
		for (int i = 0; i < sides.size() && y < height - 20; i++) {
			if (held[i] == 0) continue;
			g.fill(x, y + 1, x + 6, y + 7, 0xFF000000 | color(i));
			String n = sides.get(i).getAsJsonObject().get("name").getAsString();
			boolean me = i < com.doctornowhere.war.Faction.ALL.length && com.doctornowhere.war.Faction.ALL[i].id.equals(mine);
			g.drawText(textRenderer, textRenderer.trimToWidth(n, w - 24), x + 10, y, me ? 0xFFF0C890 : 0xFFA89C88, false);
			g.drawText(textRenderer, String.valueOf(held[i]), x + w - 10, y, 0xFF807868, false);
			y += 11;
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

	@Override
	public void removed() {
		if (client == null) return;
		client.getTextureManager().destroyTexture(NOW);
		if (dawn) client.getTextureManager().destroyTexture(BEFORE);
		ready = false;
	}
}
