package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** Two answers and not much time. */
public class ChoiceScreen extends Look {
	private final String text, a, b, ca, cb;

	public ChoiceScreen(JsonObject o) {
		super(Text.literal(o.get("text").getAsString()));
		text = o.get("text").getAsString();
		a = o.get("a").getAsString();
		b = o.get("b").getAsString();
		ca = o.get("ca").getAsString();
		cb = o.get("cb").getAsString();
	}

	private void pick(String c) {
		if (client != null) client.setScreen(null);
		ClientWar.command(c);
	}

	@Override
	protected void init() {
		clearLines();
		int w = 170, y = height / 2 + 24;
		line(width / 2 - w - 8, y, w, a, false, () -> pick(ca));
		line(width / 2 + 8, y, w, b, false, () -> pick(cb));
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
		g.fillGradient(0, 0, width, height, 0x60100000, 0xC0060000);
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		float a = Math.min(1, age / 14F);
		SceneScreen.title(g, textRenderer, text, "", width / 2, height / 2 - 20, Math.max(8, (int) (255 * a)));
		drawLines(g, mx, my);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}
}
