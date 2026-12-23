package com.doctornowhere.client.screen;

import com.doctornowhere.config.DnConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** Asked once, the first time a world is opened. Only changes how it looks on this computer. */
public class PresetScreen extends Look {
	private static final String[][] ALL = {
			{"low", "Low", "A laptop, or 4 GB. Simple bodies past 16 blocks, few particles"},
			{"medium", "Medium", "An ordinary PC. Full detail up close"},
			{"high", "High", "A gaming PC. Full detail much further out"},
			{"ultra", "Ultra", "A strong PC. Everything, everywhere"}};

	public PresetScreen() {
		super(Text.literal("How should it look on this computer?"));
	}

	@Override
	protected void init() {
		clearLines();
		int w = Math.min(380, width - 30), x = (width - w) / 2, y = height / 2 - 36;
		for (String[] a : ALL) {
			line(x, y, w, a[1] + ": " + a[2], false, () -> {
				DnConfig.get().graphics.apply(a[0]);
				DnConfig.save();
				if (client != null) client.setScreen(com.doctornowhere.client.world.ClientWar.afterChoice());
			});
			y += 20;
		}
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		SceneScreen.title(g, textRenderer, "How should it look?", "Only for you. The dark, the fog and what is in them stay the same", width / 2, height / 2 - 80, 255);
		drawLines(g, mx, my);
		g.drawCenteredTextWithShadow(textRenderer, "You can change this later: press J", width / 2, height / 2 + 58, 0xFF8C8478);
	}

	@Override
	public void close() {
		DnConfig.get().graphics.chosen = true;
		DnConfig.save();
		if (client != null) client.setScreen(com.doctornowhere.client.world.ClientWar.afterChoice());
	}
}
