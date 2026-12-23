package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import com.doctornowhere.config.DnConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** What is wrong with you, where, what it is doing to you, and what would help. The same for whoever is standing next to you. */
public class InjuryScreen extends Look {
	private static final int W = 384, GOOD = 0xFF3E5A2E, WARN = 0xFF8A5A14, FIXED = 0xFF5E6A3C;

	/** One thing that is wrong. */
	private record Wrong(String name, String does, String fix, int color, String item, int part) {}

	private JsonObject data;
	private int who = -1, x0, y0, h, since;
	private final List<Wrong> list = new ArrayList<>();
	private final List<int[]> buttons = new ArrayList<>();
	private boolean asked;

	public InjuryScreen(JsonObject o) {
		super(Text.literal("Injuries"));
		data = o;
	}

	public void update(JsonObject o) {
		data = o;
		since = age;
		if (client != null) build();
	}

	/** Looks at somebody else, if they are close enough. */
	public void look(int id) {
		who = id;
		build();
	}

	private JsonObject body() {
		JsonArray a = data.getAsJsonArray("people");
		for (int i = 0; i < a.size(); i++) if (a.get(i).getAsJsonObject().get("id").getAsInt() == who) return a.get(i).getAsJsonObject();
		who = a.get(0).getAsJsonObject().get("id").getAsInt();
		return a.get(0).getAsJsonObject();
	}

	private int have(String item) {
		return data.get(item).getAsInt();
	}

	private static boolean is(JsonObject o, String k) {
		return o.get(k).getAsBoolean();
	}

	@Override
	protected void init() {
		build();
	}

	private void build() {
		clearLines();
		buttons.clear();
		list.clear();
		h = Math.min(232, height - 8);
		x0 = (width - W) / 2;
		y0 = (height - h) / 2;
		JsonObject b = body();
		boolean me = is(b, "me"), down = is(b, "down");
		int health = b.get("health").getAsInt(), max = b.get("max").getAsInt(), bullets = b.get("bullets").getAsInt(), dizzy = b.get("concussion").getAsInt(), marks = b.get("marks").getAsInt();
		boolean wound = is(b, "wound");
		if (down) list.add(new Wrong(me ? "You are down" : "Down", me ? "A friend has to get you up." : "Hold use on them to get them up.", "", RED, null, 1));
		if (is(b, "bleeding")) list.add(new Wrong(wound ? "Bleeding badly" : "Bleeding", "Losing health every " + (wound ? "2" : "4") + " seconds.", "bandage it", RED, "bandage", 1));
		if (bullets > 0) list.add(new Wrong(bullets == 1 ? "A bullet inside" : bullets + " bullets inside", "It can start the bleeding again.", "pliers, or a doctor", RED, "pliers", 1));
		if (wound) list.add(new Wrong("Deep wound", "Bleeds twice as fast. Running can open it.", "a doctor", RED, null, 1));
		if (is(b, "leg")) list.add(is(b, "splintLeg") ? new Wrong("Leg in a splint", "A little slower. It will hold.", "a doctor", FIXED, null, 3) : new Wrong("Broken leg", "Half speed, and hardly any jump.", "a splint", RED, "splint", 3));
		if (is(b, "arm")) list.add(is(b, "splintArm") ? new Wrong("Arm in a splint", "Aim shakes a little.", "a doctor", FIXED, null, 2) : new Wrong("Broken arm", "Aim shakes, and every swing is slow.", "a splint", RED, "splint", 2));
		if (is(b, "ribs")) list.add(new Wrong("Cracked ribs", "Running knocks the breath out.", "a doctor", RED, null, 1));
		if (dizzy > 0) list.add(new Wrong("Concussion", "Blurred, and aim drifts.", "passes in " + dizzy + " s", WARN, null, 0));
		if (marks > 0) list.add(new Wrong(marks == 1 ? "A mark" : marks + " marks", "It can find " + (me ? "you" : "them") + " more easily.", "a doctor", RED, null, 2));
		if (health < max && !is(b, "bleeding")) list.add(new Wrong("Hurt", health + " of " + max + " health.", "a bandage or food", WARN, "bandage", 1));

		// whoever is close enough to look at
		JsonArray a = data.getAsJsonArray("people");
		if (a.size() > 1) for (int i = 0, x = x0 + 116; i < a.size(); i++) {
			JsonObject o = a.get(i).getAsJsonObject();
			int id = o.get("id").getAsInt();
			String n = textRenderer.trimToWidth(is(o, "me") ? "You" : o.get("name").getAsString(), 62);
			int w = textRenderer.getWidth(n) + 18;
			if (x + w > x0 + W - 10) break;
			line(x, y0 + 26, w, id == who ? "[" + n + "]" : n, true, () -> {
				who = id;
				build();
			});
			x += w + 4;
		}
		int y = top(), step = step();
		boolean idle = data.get("left").getAsInt() <= 0;
		for (Wrong w : list) {
			if (w.item != null && idle) {
				int n = have(w.item);
				String verb = switch (w.item) {
					case "pliers" -> "Dig it out";
					case "splint" -> "Splint it (" + n + ")";
					default -> "Bandage (" + n + ")";
				};
				if (n > 0) use(x0 + W - 98, y - 3 + (step >= 22 ? 3 : 0), 86, verb, w.item);
			}
			y += step;
		}
		int numb = b.get("numb").getAsInt();
		boolean pain = is(b, "leg") || is(b, "arm") || is(b, "ribs") || wound || bullets > 0;
		if (idle && have("painkillers") > 0 && numb < 10 && pain) use(x0 + W - 136, y0 + h - 21, 124, "Painkillers (" + have("painkillers") + ")", "painkillers");
	}

	private void use(int x, int y, int w, String text, String item) {
		buttons.add(new int[]{x, y, w});
		line(x, y, w, text, true, () -> ClientWar.act("treat " + item + " " + who));
	}

	private int top() {
		return y0 + (data.getAsJsonArray("people").size() > 1 ? 66 : 50);
	}

	private int step() {
		int room = y0 + h - 26 - top();
		return Math.max(12, Math.min(23, room / Math.max(1, list.size())));
	}

	private static String mind(int s) {
		return s > 80 ? "steady" : s > 60 ? "uneasy" : s > 40 ? "frightened" : s > 20 ? "coming apart" : "nearly gone";
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		sheet(g, PAPER, x0, y0, W, h);
		JsonObject b = body();
		boolean me = is(b, "me");
		String title = me ? "How you are" : b.get("name").getAsString();
		g.drawText(textRenderer, title, x0 + 116, y0 + 12, INK, false);
		int health = b.get("health").getAsInt(), max = Math.max(1, b.get("max").getAsInt()), bar = 110, bx = x0 + W - 12 - bar;
		g.fill(bx - 1, y0 + 11, bx + bar + 1, y0 + 21, INK);
		g.fill(bx, y0 + 12, bx + bar, y0 + 20, 0xFFB9A98C);
		g.fill(bx, y0 + 12, bx + Math.min(bar, bar * health / max), y0 + 20, health * 3 < max ? 0xFF9A241A : health * 3 < max * 2 ? 0xFFA8701E : 0xFF5C7A3A);
		String hp = health + " / " + max;
		g.drawText(textRenderer, hp, bx + (bar - textRenderer.getWidth(hp)) / 2, y0 + 12, 0xFFF4ECDC, true);
		figure(g, x0 + 22, y0 + 34, b);
		int s = b.get("sanity").getAsInt(), numb = b.get("numb").getAsInt();
		g.drawText(textRenderer, "Mind: " + mind(s), x0 + 14, y0 + h - 30, s > 60 ? GOOD : s > 40 ? WARN : RED, false);
		if (numb > 0) g.drawText(textRenderer, "Numb for " + numb + " s", x0 + 14, y0 + h - 18, FADED, false);

		int y = top(), step = step();
		String about = null;
		if (!data.get("on").getAsBoolean()) g.drawText(textRenderer, "Injuries are turned off in this world.", x0 + 116, y, FADED, false);
		else if (list.isEmpty()) {
			g.drawText(textRenderer, me ? "Nothing is wrong with you." : "Nothing is wrong with them.", x0 + 116, y, GOOD, false);
			g.drawText(textRenderer, "Nothing you can see, anyway.", x0 + 116, y + 12, FADED, false);
		}
		for (Wrong w : list) {
			if (mx >= x0 + 108 && mx < x0 + W - 10 && my >= y - 2 && my < y + step - 2) {
				g.fill(x0 + 108, y - 2, x0 + W - 10, y + step - 3, 0x18402A18);
				about = w.does;
			}
			g.fill(x0 + 108, y + 1, x0 + 111, y + step - 4, w.color);
			g.drawText(textRenderer, w.name, x0 + 116, y, w.color, false);
			boolean button = w.item != null && have(w.item) > 0;
			if (!button && !w.fix.isEmpty()) {
				String f = (w.fix.startsWith("passes") ? "" : "Needs ") + (w.fix.equals("bandage it") ? "a bandage" : w.fix);
				if (textRenderer.getWidth(f) + textRenderer.getWidth(w.name) < W - 136) g.drawText(textRenderer, f, x0 + W - 12 - textRenderer.getWidth(f), y, FADED, false);
			}
			if (step >= 20) g.drawText(textRenderer, textRenderer.trimToWidth(w.does, button ? 168 : 256), x0 + 116, y + 10, FADED, false);
			y += step;
		}
		g.fill(x0 + 108, y0 + h - 25, x0 + W - 12, y0 + h - 24, 0x40402A18);
		int left = data.get("left").getAsInt();
		if (left > 0) {
			float done = Math.min(1, 1 - (left - (age - since) - delta) / Math.max(1F, data.get("length").getAsInt()));
			String what = switch (data.get("doing").getAsString()) {
				case "splint" -> "Tying the splint";
				case "painkillers" -> "Waiting for it to work";
				default -> "Winding the bandage";
			};
			g.drawText(textRenderer, what + ". Hold still.", x0 + 116, y0 + h - 20, INK, false);
			g.fill(x0 + 116, y0 + h - 9, x0 + W - 12, y0 + h - 6, 0x40402A18);
			g.fill(x0 + 116, y0 + h - 9, x0 + 116 + (int) ((W - 128) * done), y0 + h - 6, FIXED);
		} else {
			String bag = have("bandage") >= 64 ? "" : "Bag: " + have("bandage") + " bandages, " + have("splint") + " splints";
			g.drawText(textRenderer, bag, x0 + 116, y0 + h - 18, FADED, false);
		}
		for (int[] q : buttons) { // these can be pressed, and should look it
			g.fill(q[0], q[1], q[0] + q[2], q[1] + 14, 0xFF6A4E30);
			g.fill(q[0] + 1, q[1] + 1, q[0] + q[2] - 1, q[1] + 13, 0xFFEBDDBB);
		}
		drawLines(g, mx, my);
		if (about != null && step < 20) { // no room for it under the name, so beside the mouse
			int tw = textRenderer.getWidth(about) + 8, tx = Math.min(mx + 10, x0 + W - tw), ty = Math.max(2, my - 16);
			g.fill(tx, ty, tx + tw, ty + 14, 0xFF2A211A);
			g.drawText(textRenderer, about, tx + 4, ty + 3, 0xFFF0E4C8, false);
		}
	}

	/** Their own skin, from the front, with what is wrong drawn on it. */
	private void figure(DrawContext g, int x, int y, JsonObject b) {
		int k = Math.min(5, (h - 74) / 32);
		x += (80 - 16 * k) / 2;
		Identifier skin = null;
		boolean slim = false;
		if (client != null && client.world != null && client.world.getEntityById(who) instanceof AbstractClientPlayerEntity e) {
			skin = e.getSkin().body().texturePath();
			slim = e.getSkin().model() == PlayerSkinType.SLIM;
		}
		int arm = slim ? 3 : 4;
		boolean bleeding = is(b, "bleeding"), wound = is(b, "wound"), bullet = b.get("bullets").getAsInt() > 0, ribs = is(b, "ribs"), dizzy = b.get("concussion").getAsInt() > 0;
		boolean leg = is(b, "leg"), arms = is(b, "arm"), legFixed = is(b, "splintLeg"), armFixed = is(b, "splintArm");
		// head, body, then the right arm and leg on the left, as they would be if they were facing you
		part(g, skin, x + 4 * k, y, 8, 8, 8, 8, 40, 8, k, dizzy ? 2 : 0);
		part(g, skin, x + 4 * k, y + 8 * k, 20, 20, 8, 12, 20, 36, k, wound || bleeding || bullet || ribs ? 1 : 0);
		part(g, skin, x + (4 - arm) * k, y + 8 * k, 44, 20, arm, 12, 44, 36, k, arms ? armFixed ? 3 : 1 : 0);
		part(g, skin, x + 12 * k, y + 8 * k, 36, 52, arm, 12, 52, 52, k, b.get("marks").getAsInt() > 0 ? 2 : 0);
		part(g, skin, x + 4 * k, y + 20 * k, 4, 20, 4, 12, 4, 36, k, 0);
		part(g, skin, x + 8 * k, y + 20 * k, 20, 52, 4, 12, 4, 52, k, leg ? legFixed ? 3 : 1 : 0);
		int cx = x + 8 * k, chest = y + 8 * k;
		if (ribs) for (int i = 0; i < 3; i++) {
			g.fill(cx - 3 * k, chest + (2 + i * 2) * k, cx - k / 2, chest + (2 + i * 2) * k + 2, 0xD0EDE4CC);
			g.fill(cx + k / 2 + (i == 1 ? k : 0), chest + (2 + i * 2) * k + (i == 1 ? 2 : 0), cx + 3 * k, chest + (2 + i * 2) * k + 2 + (i == 1 ? 2 : 0), 0xD0EDE4CC);
		}
		if (wound) for (int i = 0; i < 3 * k; i++) g.fill(cx - 2 * k + i, chest + 7 * k + i / 2, cx - 2 * k + i + 2, chest + 7 * k + i / 2 + 2, 0xFF5A0E0A);
		for (int i = 0; i < Math.min(4, b.get("bullets").getAsInt()); i++) {
			int px = cx + (i % 2 == 0 ? 1 : -2) * k, py = chest + (4 + i * 2) * k;
			g.fill(px - 1, py - 1, px + 3, py + 3, 0xFF2A0806);
			g.fill(px, py, px + 2, py + 2, 0xFFC09A4A);
		}
		if (leg) limb(g, x + 8 * k, y + 20 * k, 4 * k, k, legFixed);
		if (arms) limb(g, x + (4 - arm) * k, chest, arm * k, k, armFixed);
		if (bleeding && !DnConfig.get().accessibility.lessGore) for (int i = 0; i < 3; i++) {
			int t = (age * 2 + i * 23) % 70;
			g.fill(cx - 2 * k + i * 2 * k, chest + 10 * k + t, cx - 2 * k + i * 2 * k + 2, chest + 10 * k + t + 4, (int) (230 * (1 - t / 70F)) << 24 | 0x8A1410);
		}
		if (dizzy) for (int i = 0; i < 3; i++) {
			double a = age * 0.12 + i * 2.1;
			int px = cx + (int) (Math.cos(a) * 6 * k), py = y - 3 + (int) (Math.sin(a) * k);
			g.fill(px - 1, py - 1, px + 2, py + 2, 0xFFC8A848);
		}
	}

	/** @param how 0 for fine, 1 for hurt, 2 for something to watch, 3 for seen to */
	private void part(DrawContext g, Identifier skin, int x, int y, int u, int v, int w, int h, int u2, int v2, int k, int how) {
		g.fill(x - 1, y - 1, x + w * k + 1, y + h * k + 1, 0xFF2A211A);
		if (skin != null) {
			g.drawTexture(RenderPipelines.GUI_TEXTURED, skin, x, y, u, v, w * k, h * k, w, h, 64, 64, 0xFFFFFFFF);
			g.drawTexture(RenderPipelines.GUI_TEXTURED, skin, x, y, u2, v2, w * k, h * k, w, h, 64, 64, 0xFFFFFFFF);
		} else g.fill(x, y, x + w * k, y + h * k, 0xFFC8B490);
		if (how == 0) return;
		int beat = how == 1 ? 105 + (int) (45 * Math.sin(age * 0.18)) : 80;
		g.fill(x, y, x + w * k, y + h * k, beat << 24 | (how == 1 ? 0xA01812 : how == 2 ? 0xB07A18 : 0x6A8038));
	}

	/** Bent where it should not be, or tied straight between two sticks. */
	private static void limb(DrawContext g, int x, int y, int w, int k, boolean fixed) {
		if (fixed) {
			g.fill(x - 1, y + 2 * k, x + 2, y + 11 * k, 0xFF7A5630);
			g.fill(x + w - 2, y + 2 * k, x + w + 1, y + 11 * k, 0xFF7A5630);
			for (int i = 0; i < 3; i++) g.fill(x - 2, y + (3 + i * 3) * k, x + w + 2, y + (4 + i * 3) * k, 0xFFE8E0CC);
			return;
		}
		int m = y + 6 * k;
		for (int i = 0; i < w; i++) g.fill(x + i, m + (i / 2 % 2 == 0 ? -1 : 1) - 1, x + i + 1, m + (i / 2 % 2 == 0 ? -1 : 1) + 2, 0xFF1E0A08);
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (com.doctornowhere.client.DoctorNowhereClient.bodyKey.matchesKey(key)) {
			close();
			return true;
		}
		return super.keyPressed(key);
	}

	/** However it is closed, the other side should stop sending. */
	@Override
	public void removed() {
		if (!asked) ClientWar.act("checked");
		asked = true;
		super.removed();
	}
}
