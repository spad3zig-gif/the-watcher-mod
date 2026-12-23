package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** Talking to somebody, or reading what is pinned to a board. The world goes on behind it. */
public class TalkScreen extends Look {
	private final String name, faction, text;
	private final int color;
	private final JsonArray options;
	private int top, panel;

	public TalkScreen(JsonObject o) {
		super(Text.literal(o.get("name").getAsString()));
		name = o.get("name").getAsString();
		faction = o.has("faction") ? o.get("faction").getAsString() : "";
		text = o.get("text").getAsString();
		color = o.has("color") ? 0xFF000000 | o.get("color").getAsInt() : 0xFFB0A898;
		options = o.getAsJsonArray("options");
	}

	@Override
	protected void init() {
		clearLines();
		int w = Math.min(400, width - 24), x = (width - w) / 2, lines = textRenderer.wrapLines(Text.literal(text), w - 28).size();
		panel = 34 + lines * 11 + options.size() * 15 + 12;
		top = Math.max(6, height - panel - 34);
		int y = top + 30 + lines * 11;
		for (int i = 0; i < options.size(); i++) {
			JsonArray a = options.get(i).getAsJsonArray();
			String command = a.get(1).getAsString();
			line(x + 12, y + i * 15, w - 24, a.get(0).getAsString(), false, () -> {
				if (client != null) client.setScreen(null);
				if (!command.isEmpty()) ClientWar.command(command);
			});
		}
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
		g.fillGradient(0, height / 3, width, height, 0x00000000, 0xB0000000);
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		int w = Math.min(400, width - 24), x = (width - w) / 2;
		sheet(g, PLATE, x, top, w, panel);
		g.fill(x, top, x + 3, top + panel, color);
		g.drawText(textRenderer, name, x + 14, top + 9, 0xFFF2EADC, false);
		g.drawText(textRenderer, faction, x + w - 12 - textRenderer.getWidth(faction), top + 9, color, false);
		g.fill(x + 12, top + 21, x + w - 12, top + 22, 0x40FFFFFF);
		typed(g, textRenderer, text, x + 14, top + 27, w - 28, age * 3, 0xFFD8CFC0);
		drawLines(g, mx, my);
	}
}
