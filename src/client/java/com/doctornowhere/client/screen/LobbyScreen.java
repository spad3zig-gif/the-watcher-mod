package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** Before the first night. Time is stopped, nothing can hurt anybody, and it begins when the host says so. */
public class LobbyScreen extends Look {
	private JsonArray players = new JsonArray();
	private boolean host, ready, chosen;

	public LobbyScreen(JsonObject o) {
		super(Text.literal("Before it begins"));
		read(o);
	}

	private void read(JsonObject o) {
		players = o.getAsJsonArray("players");
		host = o.get("host").getAsBoolean();
		ready = o.get("ready").getAsBoolean();
		chosen = o.get("chosen").getAsBoolean();
	}

	public void update(JsonObject o) {
		read(o);
		clearAndInit();
	}

	@Override
	protected void init() {
		int y = height - 62;
		if (host && !chosen) {
			button(width / 2 - 154, y, 150, "Start now", () -> ClientWar.act("start"));
			button(width / 2 + 4, y, 150, "Wait for friends", () -> ClientWar.act("wait"));
		} else if (host) button(width / 2 - 100, y, 200, everybody() ? "Everyone is ready. Begin" : "Begin without waiting", () -> ClientWar.act("start"));
		else button(width / 2 - 100, y, 200, ready ? "Not ready after all" : "Ready", () -> ClientWar.act("ready"));
	}

	public int count() {
		return players.size();
	}

	private boolean everybody() {
		for (var e : players) if (!e.getAsJsonObject().get("ready").getAsBoolean() && !e.getAsJsonObject().get("host").getAsBoolean()) return false;
		return players.size() > 1;
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, width, height, 0xF6050404);
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		super.draw(g, mx, my, delta);
		SceneScreen.title(g, textRenderer, "The Watcher", chosen || !host ? "Waiting for everybody" : "Is anybody else coming?", width / 2, 28, 255);
		int w = 220, x = (width - w) / 2, y = 74;
		for (var e : players) {
			JsonObject p = e.getAsJsonObject();
			g.fill(x, y, x + w, y + 16, 0x30FFFFFF);
			boolean r = p.get("ready").getAsBoolean(), h = p.get("host").getAsBoolean();
			g.drawText(textRenderer, p.get("name").getAsString(), x + 8, y + 4, 0xFFE8E0D0, false);
			String s = h ? "host" : r ? "ready" : "not ready";
			g.drawText(textRenderer, s, x + w - 8 - textRenderer.getWidth(s), y + 4, h ? 0xFFC8A860 : r ? 0xFF8FB870 : 0xFF907068, false);
			y += 18;
			if (y > height - 90) break;
		}
		g.drawCenteredTextWithShadow(textRenderer, "Time is stopped and nothing can hurt you.", width / 2, height - 35, 0xFF8C8478);
		g.drawCenteredTextWithShadow(textRenderer, "Friends can join until it begins, and after.", width / 2, height - 24, 0xFF8C8478);
	}

	@Override
	public void close() {
		if (client != null) client.setScreen(new net.minecraft.client.gui.screen.GameMenuScreen(true));
	}
}
