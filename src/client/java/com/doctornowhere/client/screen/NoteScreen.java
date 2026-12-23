package com.doctornowhere.client.screen;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** A piece of paper somebody left, or the label of a tape while it plays. */
public class NoteScreen extends Look {
	private final String heading, text;
	private final int have, all;

	public NoteScreen(JsonObject o) {
		super(Text.literal(o.get("title").getAsString()));
		heading = o.get("title").getAsString();
		text = o.get("text").getAsString();
		have = o.has("have") ? o.get("have").getAsInt() : -1;
		all = o.has("all") ? o.get("all").getAsInt() : 0;
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		int w = Math.min(230, width - 30), h = Math.min(Math.max(150, 70 + textRenderer.wrapLines(Text.literal(text), w - 44).size() * 11), height - 20), x = (width - w) / 2, y = (height - h) / 2;
		sheet(g, PAPER, x, y, w, h);
		g.drawText(textRenderer, heading, x + 22, y + 20, RED, false);
		typed(g, textRenderer, text, x + 22, y + 38, w - 44, text.length(), INK);
		String n = have < 0 ? "" : have + " of " + all; // the ones from ruins are not part of the forty
		g.drawText(textRenderer, n, x + w - 20 - textRenderer.getWidth(n), y + h - 20, FADED, false);
	}
}
