package com.doctornowhere.client.screen;

import com.doctornowhere.DoctorNowhereMod;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** The way every screen of the war looks: a sheet of old paper or a dark plate, and choices written on it. */
abstract class Look extends Screen {
	static final Identifier PAPER = DoctorNowhereMod.id("textures/gui/paper.png"), PLATE = DoctorNowhereMod.id("textures/gui/plate.png");
	static final int INK = 0xFF2A211A, FADED = 0xFF6E5C48, RED = 0xFF7A1C16;
	private final List<Line> lines = new ArrayList<>();
	protected int age;

	private record Line(int x, int y, int w, int h, String text, boolean ink, Runnable go) {}

	Look(Text title) {
		super(title);
	}

	static void sheet(DrawContext g, Identifier what, int x, int y, int w, int h) {
		g.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x70000000);
		g.drawTexture(RenderPipelines.GUI_TEXTURED, what, x, y, 0F, 0F, w, h, w, h, 0xFFFFFFFF);
	}

	/** Whatever goes wrong while drawing one of these closes it, and never the game. */
	@Override
	public final void render(DrawContext g, int mouseX, int mouseY, float delta) {
		try {
			draw(g, mouseX, mouseY, delta);
		} catch (RuntimeException e) {
			DoctorNowhereMod.LOGGER.error("{} could not be drawn and was closed", getClass().getSimpleName(), e);
			if (client != null) client.send(() -> client.setScreen(null));
		}
	}

	protected void draw(DrawContext g, int mouseX, int mouseY, float delta) {
		super.render(g, mouseX, mouseY, delta);
	}

	protected void clearLines() {
		lines.clear();
	}

	/** A choice, written out. */
	protected void line(int x, int y, int w, String text, boolean ink, Runnable go) {
		lines.add(new Line(x, y, w, 14, text, ink, go));
	}

	protected void drawLines(DrawContext g, int mx, int my) {
		for (Line l : lines) {
			boolean over = mx >= l.x && mx < l.x + l.w && my >= l.y && my < l.y + l.h;
			if (over) g.fill(l.x, l.y, l.x + l.w, l.y + l.h, l.ink ? 0x2A5A2A10 : 0x38C8A070);
			g.fill(l.x, l.y + l.h - 1, l.x + l.w, l.y + l.h, l.ink ? 0x30402A18 : 0x28FFFFFF);
			g.drawText(textRenderer, (over ? "> " : "") + l.text, l.x + 5, l.y + 3, l.ink ? over ? RED : INK : over ? 0xFFF0D8B0 : 0xFFD0C6B8, false);
		}
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (click.button() == 0) for (Line l : List.copyOf(lines)) if (click.x() >= l.x && click.x() < l.x + l.w && click.y() >= l.y && click.y() < l.y + l.h) {
			if (client != null) client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.ui(net.minecraft.sound.SoundEvents.ITEM_BOOK_PAGE_TURN, 1F));
			l.go.run();
			return true;
		}
		return super.mouseClicked(click, doubled);
	}

	/** Text a few letters at a time. @return the height it takes when it is all there */
	static int typed(DrawContext g, TextRenderer font, String text, int x, int y, int w, int shown, int color) {
		List<OrderedText> all = font.wrapLines(Text.literal(text), w), some = shown >= text.length() ? all : font.wrapLines(Text.literal(text.substring(0, Math.max(0, shown))), w);
		for (int i = 0; i < some.size(); i++) g.drawText(font, some.get(i), x, y + i * 11, color, false);
		return all.size() * 11;
	}

	@Override
	public void tick() {
		age++;
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
		g.fillGradient(0, 0, width, height, 0x90000000, 0xC0000000);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	protected ButtonWidget button(int x, int y, int w, String text, Runnable go) {
		return addDrawableChild(ButtonWidget.builder(Text.literal(text), b -> go.run()).dimensions(x, y, w, 20).build());
	}
}
