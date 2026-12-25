package com.doctornowhere.client.screen;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/** What there is to say when it is over: one line after the other, going up slowly, in the dark. */
public class EpilogueScreen extends Look {
	private static final float SPEED = 0.44F;
	private static final int GAP = 20;
	private final String title, under;
	private final List<String> said = new ArrayList<>();
	private final List<List<OrderedText>> lines = new ArrayList<>();
	private int tall;
	private boolean over;

	public EpilogueScreen(JsonObject o) {
		super(Text.literal(o.get("title").getAsString()));
		title = o.get("title").getAsString();
		under = o.get("under").getAsString();
		for (var e : o.getAsJsonArray("lines")) said.add(e.getAsString());
	}

	@Override
	protected void init() {
		clearLines();
		lines.clear();
		tall = 0;
		for (String s : said) {
			var l = textRenderer.wrapLines(Text.literal(s), Math.min(300, width - 40));
			lines.add(l);
			tall += l.size() * 11 + GAP;
		}
		if (over) line(width / 2 - 70, height - 40, 140, "Go on living here", false, this::close);
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
		int a = (int) (245 * Math.min(1, age / 30F));
		g.fill(0, 0, width, height, a << 24 | 0x060505);
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		float t = age + delta;
		renderBackground(g, mx, my, delta);
		float move = Math.max(0, t - 70) * SPEED, end = tall + height * 0.12F;
		if (move >= end) {
			move = end;
			if (!over) {
				over = true;
				init();
			}
		}
		float top = height * 0.34F - move;
		if (top > -50) SceneScreen.title(g, textRenderer, title, under, width / 2, (int) top, Math.max(8, (int) (255 * Math.min(1, t / 40F) * edge(top))));
		float y = height * 0.34F + 62 - move;
		for (var l : lines) {
			for (OrderedText s : l) {
				int a = (int) (255 * edge(y) * Math.min(1, Math.max(0, t - 50) / 30F));
				if (a > 8) g.drawText(textRenderer, s, width / 2 - textRenderer.getWidth(s) / 2, (int) y, a << 24 | 0xCFC6B8, false);
				y += 11;
			}
			y += GAP;
		}
		if (over) drawLines(g, mx, my);
		else if (t > 60) {
			String s = "Space to skip";
			g.drawText(textRenderer, s, width - 8 - textRenderer.getWidth(s), height - 14, 0x50FFFFFF, false);
		}
	}

	/** Fades towards the top and the bottom of the screen. */
	private float edge(float y) {
		return Math.max(0, Math.min(1, Math.min((y - 14) / 46F, (height - 46 - y) / 46F)));
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (age > 20 && (key.isEnterOrSpace() || key.isEscape())) close();
		return true;
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
