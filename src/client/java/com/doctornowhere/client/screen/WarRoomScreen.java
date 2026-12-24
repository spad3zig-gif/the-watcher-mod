package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/** The table with the map on it: how your side is doing, its armies, the battles, who is talking to whom, and your own orders. */
public class WarRoomScreen extends Look {
	private static final int W = 400, GOOD = 0xFF3E5A2E, WARN = 0xFF8A5A14;
	private static final String[] TABS = {"Overview", "Armies", "Battles", "Treaties", "Past", "Orders", "People"};
	private JsonObject o;
	private int tab, x0, y0, h, asked;
	/** The side somebody has picked on the page of treaties. */
	private String with;
	private final List<int[]> buttons = new ArrayList<>();

	public WarRoomScreen(JsonObject o) {
		super(Text.literal("The war"));
		this.o = o;
	}

	public void update(JsonObject o) {
		this.o = o;
		if (client != null) build();
	}

	/** For the tests, too. */
	public void show(int t) {
		tab = t;
		build();
	}

	@Override
	protected void init() {
		build();
	}

	private void build() {
		clearLines();
		buttons.clear();
		h = Math.min(236, height - 8);
		x0 = (width - W) / 2;
		y0 = (height - h) / 2;
		for (int i = 0, x = x0 + 10; i < TABS.length; i++) {
			int t = i, w = textRenderer.getWidth(TABS[i]) + 11;
			line(x, y0 + 24, w, i == tab ? "[" + TABS[i] + "]" : TABS[i], true, () -> show(t));
			x += w + 3;
		}
		if (tab == 5 && is("command") && is("member")) orders();
		if (tab == 3 && is("leads")) talks();
	}

	private boolean is(String k) {
		return o.has(k) && o.get(k).getAsBoolean();
	}

	private int num(String k) {
		return o.has(k) ? o.get(k).getAsInt() : 0;
	}

	private void press(int x, int y, int w, String text, String command) {
		buttons.add(new int[]{x, y, w});
		line(x, y, w, text, true, () -> {
			ClientWar.command(command);
			asked = age - 52; // and see what came of it
		});
	}

	/** Only for whoever leads a side of their own: pick somebody, then say what you want from them. */
	private void talks() {
		JsonArray a = o.getAsJsonArray("treaties");
		int i = 0, half = (W - 28) / 2 - 4, rows = (a.size() + 1) / 2;
		for (var e : a) {
			String n = e.getAsJsonObject().get("name").getAsString();
			int px = x0 + 14 + i / rows * (half + 8), py = y0 + 48 + i % rows * 15;
			i++;
			if (py > y0 + h - 40) continue;
			line(px + 6, py - 4, half - 86, n.equals(with) ? "> " + n : n, true, () -> {
				with = n.equals(with) ? null : n;
				build();
			});
		}
		if (with == null) return;
		String[][] b = {{"Truce", "faction truce "}, {"Trade", "faction trade "}, {"Alliance", "faction ally "}, {"War", "faction war "}, {"10 emeralds", "faction gift 10 "}};
		for (int k = 0; k < b.length; k++) press(x0 + 14 + k * 75, y0 + h - 34, 71, b[k][0], b[k][1] + with);
	}

	private void orders() {
		int x = x0 + 14, y = y0 + 62;
		if (!o.has("with")) press(x, y, 130, "Take people along", "army call");
		else {
			String[] a = {"follow", "hold", "attack", "back"};
			for (int i = 0; i < a.length; i++) press(x + i * 74, y, 70, a[i].substring(0, 1).toUpperCase() + a[i].substring(1), "army " + a[i]);
			press(x + 296, y, 74, "Send home", "army dismiss");
			String[] f = {"line", "wedge", "flank", "encircle", "skirmish", "reserve", "column"};
			for (int i = 0; i < f.length; i++) press(x + i % 4 * 94, y + 34 + i / 4 * 18, 90, f[i].substring(0, 1).toUpperCase() + f[i].substring(1), "army formation " + f[i]);
		}
		if (is("captain") && is("near")) {
			String[] a = {"advance", "hold", "press", "withdraw", "reserves"}, f = {"line", "wedge", "flank", "encircle", "skirmish"};
			for (int i = 0; i < a.length; i++) press(x + i * 75, y + 98, 71, a[i].substring(0, 1).toUpperCase() + a[i].substring(1), "army battle " + a[i]);
			for (int i = 0; i < f.length; i++) press(x + i * 75, y + 116, 71, f[i].substring(0, 1).toUpperCase() + f[i].substring(1), "army battle " + f[i]);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (age - asked >= 60) { // it goes on while you look at it
			asked = age;
			ClientWar.act("warroom again");
		}
	}

	private int text(DrawContext g, String s, int x, int y, int w, int color) {
		for (OrderedText t : textRenderer.wrapLines(Text.literal(s), w)) {
			if (y > y0 + h - 16) return y;
			g.drawText(textRenderer, t, x, y, color, false);
			y += 10;
		}
		return y;
	}

	private static int ink(int c) { // their color, dark enough for paper
		return 0xFF000000 | (int) ((c >> 16 & 255) * 0.55) << 16 | (int) ((c >> 8 & 255) * 0.55) << 8 | (int) ((c & 255) * 0.55);
	}

	private void bar(DrawContext g, int x, int y, int w, int v, int color) {
		g.fill(x, y, x + w, y + 4, 0x50402A18);
		g.fill(x, y, x + Math.max(0, Math.min(w, w * v / 100)), y + 4, color);
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		sheet(g, PAPER, x0, y0, W, h);
		g.drawText(textRenderer, "The war, day " + num("day"), x0 + 14, y0 + 10, INK, false);
		String who = (is("member") ? (o.has("rank") ? o.get("rank").getAsString() + ", " : "") : "Around here: ") + o.get("side").getAsString();
		g.drawText(textRenderer, who, x0 + W - 14 - textRenderer.getWidth(who), y0 + 10, ink(num("color")), false);
		int x = x0 + 14, y = y0 + 48, w = W - 28;
		switch (tab) {
			case 0 -> {
				String s = o.get("side").getAsString();
				y = text(g, s + ": " + num("towns") + " towns, " + num("citizens") + " people, " + num("soldiers") + " soldiers under arms.", x, y, w, INK);
				y = text(g, "Battles won " + num("won") + ", lost " + num("lost") + ". Treasury " + num("money") + ". Learning: " + o.get("study").getAsString() + ".", x, y + 2, w, FADED) + 8;
				if (o.has("town")) {
					JsonObject t = o.getAsJsonObject("town");
					y = text(g, t.get("name").getAsString() + ", " + t.get("kind").getAsString().toLowerCase() + " of " + t.get("owner").getAsString(), x, y, w, INK);
					y = text(g, t.get("people").getAsInt() + " people, food for " + t.get("food").getAsInt() + " days, " + t.get("recruits").getAsInt() + (t.get("recruits").getAsInt() == 1 ? " recruit." : " recruits."), x, y + 2, w, FADED) + 3;
					int p = t.get("prosperity").getAsInt(), d = t.get("damage").getAsInt();
					g.drawText(textRenderer, "Prosperity", x, y, FADED, false);
					bar(g, x + 70, y + 2, 120, p, p > 45 ? GOOD : WARN);
					g.drawText(textRenderer, "Damage", x + 206, y, FADED, false);
					bar(g, x + 252, y + 2, 118, d, RED);
					if (t.has("wall")) {
						y += 11;
						int v = t.get("wall").getAsInt();
						g.drawText(textRenderer, "Wall", x, y, FADED, false);
						bar(g, x + 70, y + 2, 120, v, v > 70 ? GOOD : v > 30 ? WARN : RED);
					}
					y = text(g, t.get("building").getAsString() + ". Food costs " + t.get("bread").getAsInt() + "% of the usual here, and everything else " + t.get("goods").getAsInt() + "%.", x, y + 13, w, FADED) + 8;
				}
				if (o.has("plans")) for (var e : o.getAsJsonArray("plans")) {
					y = text(g, "The plan. " + e.getAsJsonObject().get("title").getAsString(), x, y, w, INK);
					y = text(g, e.getAsJsonObject().get("text").getAsString(), x, y + 1, w, FADED) + 6;
				}
				if (o.has("base")) y = text(g, o.get("base").getAsString(), x, y, w, INK) + 6;
				JsonArray past = o.getAsJsonArray("past");
				if (!past.isEmpty() && y < y0 + h - 40) {
					g.drawText(textRenderer, "The latest", x, y, INK, false);
					y += 12;
					for (int i = 0; i < Math.min(4, past.size()) && y < y0 + h - 18; i++) y = text(g, past.get(i).getAsJsonObject().get("text").getAsString(), x, y, w, FADED) + 2;
				}
			}
			case 1 -> {
				JsonArray a = o.getAsJsonArray("armies");
				if (a.isEmpty()) text(g, is("member") ? "Your side has no army in the field." : "Nobody tells a stranger where their armies are. Join a side and ask again.", x, y, w, FADED);
				for (var e : a) {
					if (y > y0 + h - 36) break;
					JsonObject k = e.getAsJsonObject();
					String n = k.get("name").getAsString() + ", " + k.get("fit").getAsInt() + (k.get("fit").getAsInt() < k.get("n").getAsInt() ? " fit of " + k.get("n").getAsInt() : " strong");
					g.drawText(textRenderer, n, x, y, INK, false);
					int m = k.get("morale").getAsInt();
					bar(g, x + W - 98, y + 2, 70, m, m > 55 ? GOOD : m > 35 ? WARN : RED);
					String ww = k.get("wheels").getAsString();
					y = text(g, k.get("doing").getAsString() + ". Led by " + k.get("led").getAsString() + (ww.isEmpty() ? "." : ". " + ww + ".") + " Supplies " + k.get("supplies").getAsInt() + "%.", x + 6, y + 10, w - 6, FADED) + 4;
				}
				for (var e : o.getAsJsonArray("columns")) if (y < y0 + h - 28) y = text(g, e.getAsString() + ".", x, y + 2, w, INK) + 2;
			}
			case 2 -> {
				JsonArray a = o.getAsJsonArray("battles");
				if (a.isEmpty()) text(g, "No battle that you have heard of.", x, y, w, FADED);
				for (var e : a) {
					if (y > y0 + h - 44) break;
					JsonObject k = e.getAsJsonObject();
					g.drawText(textRenderer, k.get("name").getAsString() + ", " + k.get("far").getAsInt() + " blocks away, " + k.get("time").getAsInt() + " min", x, y, INK, false);
					y += 11;
					if (k.has("about")) {
						g.drawText(textRenderer, k.get("about").getAsString(), x + 6, y, FADED, false);
						y += 10;
					}
					for (String q : new String[]{"a", "b"}) {
						JsonObject t = k.getAsJsonObject(q);
						int m = t.get("morale").getAsInt(), v = t.get("wheels").getAsInt();
						String s = t.get("name").getAsString() + ": " + t.get("n").getAsInt() + (v > 0 ? " and " + v + " vehicles" : "") + ", " + t.get("dead").getAsInt() + " dead, " + t.get("does").getAsString();
						g.drawText(textRenderer, textRenderer.trimToWidth(s, w - 84), x + 6, y, ink(t.get("color").getAsInt()), false);
						bar(g, x + W - 98, y + 2, 70, m, m > 55 ? GOOD : m > 35 ? WARN : RED);
						y += 10;
					}
					y += 5;
				}
			}
			case 3 -> {
				JsonArray a = o.getAsJsonArray("treaties");
				int i = 0, half = w / 2 - 4, rows = (a.size() + 1) / 2;
				for (var e : a) {
					JsonObject k = e.getAsJsonObject();
					int px = x + i / rows * (half + 8), py = y + i % rows * 15;
					i++;
					if (py > y0 + h - 18) continue;
					String state = k.get("state").getAsString();
					int c = switch (state) {
						case "allies" -> GOOD;
						case "trade" -> 0xFF2E5A5A;
						case "truce" -> WARN;
						case "gone" -> FADED;
						default -> RED;
					}, f = k.get("feeling").getAsInt();
					g.fill(px, py + 1, px + 5, py + 7, ink(k.get("color").getAsInt()));
					if (!is("leads")) g.drawText(textRenderer, textRenderer.trimToWidth(k.get("name").getAsString(), half - 88), px + 9, py, INK, false);
					g.drawText(textRenderer, state, px + half - 74, py, c, false);
					int mid = px + half - 18; // what they feel, left of the middle for bad and right of it for good
					g.fill(mid - 17, py + 3, mid + 17, py + 5, 0x50402A18);
					g.fill(f < 0 ? mid + f * 17 / 100 : mid, py + 2, f < 0 ? mid : mid + f * 17 / 100 + 1, py + 6, f < 0 ? RED : GOOD);
				}
				g.drawText(textRenderer, is("leads") && with == null ? "Click a side to talk to them." : "The line on the right is how they feel about " + (is("leads") && with == null ? "" : is("member") ? "your side." : "this side."), x, y0 + h - 16, FADED, false);
			}
			case 4 -> {
				JsonArray a = o.getAsJsonArray("past");
				if (a.isEmpty()) text(g, "Nothing has happened that anybody wrote down.", x, y, w, FADED);
				for (var e : a) {
					if (y > y0 + h - 18) break;
					JsonObject k = e.getAsJsonObject();
					g.drawText(textRenderer, "Day " + k.get("day").getAsInt(), x, y, INK, false);
					y = text(g, k.get("text").getAsString(), x + 44, y, w - 44, FADED) + 3;
				}
			}
			case 6 -> {
				JsonArray a = o.getAsJsonArray("known");
				if (a.isEmpty()) text(g, is("member") ? "Nobody has made a name for themselves yet." : "You do not know anybody here.", x, y, w, FADED);
				for (var e : a) {
					if (y > y0 + h - 26) break;
					JsonObject k = e.getAsJsonObject();
					String n = k.get("name").getAsString();
					g.drawText(textRenderer, n, x, y, k.get("dead").getAsBoolean() ? RED : INK, false);
					y = text(g, k.get("what").getAsString() + ".", x + 8, y + 10, w - 8, FADED) + 2;
				}
			}
			default -> {
				if (!is("command")) text(g, "Players do not lead soldiers in this world. An admin can allow it with /campaign set playerCommand on.", x, y, w, FADED);
				else if (!is("member")) text(g, "You belong to nobody. Join a side at a government hall first.", x, y, w, FADED);
				else {
					g.drawText(textRenderer, o.has("with") ? num("with") + " people are with you" : "Nobody is with you. You may take " + num("people") + ".", x, y, INK, false);
					if (o.has("with")) g.drawText(textRenderer, "How they stand", x, y0 + 84, INK, false);
					g.drawText(textRenderer, is("captain") ? is("near") ? "The battle here is yours to lead" : "In a battle of your own side you can take command here." : "From Captain up you can lead whole battles.", x, y0 + 146, is("captain") && is("near") ? INK : FADED, false);
				}
			}
		}
		for (int[] q : buttons) {
			g.fill(q[0], q[1], q[0] + q[2], q[1] + 14, 0xFF6A4E30);
			g.fill(q[0] + 1, q[1] + 1, q[0] + q[2] - 1, q[1] + 13, 0xFFEBDDBB);
		}
		drawLines(g, mx, my);
	}

	@Override
	public boolean keyPressed(KeyInput input) {
		if (com.doctornowhere.client.DoctorNowhereClient.warKey.matchesKey(input)) {
			close();
			return true;
		}
		return super.keyPressed(input);
	}
}
