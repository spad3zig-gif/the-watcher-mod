package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

/** Press to talk. Whoever else has one hears it, and so might something else. */
public class WalkieScreen extends Look {
	private TextFieldWidget box;

	public WalkieScreen() {
		super(Text.literal("Walkie-talkie"));
	}

	@Override
	protected void init() {
		int w = Math.min(300, width - 40);
		box = addDrawableChild(new TextFieldWidget(textRenderer, (width - w) / 2, height / 2 + 24, w, 20, Text.literal("Say something")));
		box.setMaxLength(120);
		setInitialFocus(box);
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) { }

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		g.fill(width / 2 - 158, height / 2 + 4, width / 2 + 158, height / 2 + 50, 0xB0080A06);
		g.drawCenteredTextWithShadow(textRenderer, "Channel 6. Enter to send.", width / 2, height / 2 + 10, 0xFFB8C8A0);
		super.draw(g, mx, my, delta);
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.isEnter()) {
			String s = box.getText().trim();
			if (client != null) client.setScreen(null);
			if (!s.isEmpty()) ClientWar.act("walkie " + s);
			return true;
		}
		return super.keyPressed(key);
	}
}
