package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import com.doctornowhere.config.DnConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/**
 * Taking a bullet out by feel. You are not looking at it: all there is to see is where the metal can go without touching
 * anything. Follow it to the end, twice: in, and out again with something in the pliers.
 */
public class SurgeryScreen extends Look {
	private static final int STEPS = 60;
	private final float[] path = new float[STEPS + 1];
	private boolean held, coming;
	private float reached, x, y, vx, vy;
	private int hurt, done;
	private double lastX = -1, lastY;

	public SurgeryScreen() {
		super(Text.literal("Pliers"));
		java.util.Random r = new java.util.Random();
		float a = r.nextFloat() * 6, b = r.nextFloat() * 6;
		for (int i = 0; i <= STEPS; i++) path[i] = (MathHelper.sin(i * 0.11F + a) * 0.6F + MathHelper.sin(i * 0.23F + b) * 0.4F) * Math.min(1, i / 10F);
	}

	private float cx(float step) {
		int i = MathHelper.clamp((int) step, 0, STEPS - 1);
		return width / 2F + MathHelper.lerp(step - i, path[i], path[i + 1]) * width * 0.13F;
	}

	private float cy(float step) {
		return height * (0.86F - 0.68F * step / STEPS);
	}

	private float room(float step) {
		return height * (0.062F - 0.026F * step / STEPS) * (coming ? 0.88F : 1F);
	}

	@Override
	protected void init() {
		x = cx(0);
		y = cy(0);
	}

	@Override
	public void renderBackground(DrawContext g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, width, height, 0xF4070303);
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		float beat = Math.max(0, MathHelper.sin((age + delta) * 0.42F));
		boolean soft = DnConfig.get().accessibility.lessGore;
		int flesh = soft ? 0x3A3230 : 0x4A0E0C;
		for (int i = STEPS * 2; i >= 0; i--) { // the way in, narrower the deeper it goes
			float s = i / 2F, r = room(s) + beat * 1.5F;
			int px = (int) cx(s), py = (int) cy(s), shade = 74 + (int) (26 * beat);
			g.fill((int) (px - r - 7), py - 2, (int) (px + r + 7), py + 3, 0xFF000000 | flesh);
			g.fill((int) (px - r), py - 2, (int) (px + r), py + 3, 0xFF000000 | shade << 16 | shade / 3 << 8 | shade / 3);
		}
		int ex = (int) cx(STEPS), ey = (int) cy(STEPS);
		if (!coming) g.fill(ex - 3, ey - 4, ex + 4, ey + 4, 0xFF9A9088);
		// the pliers
		int jx = (int) x, jy = (int) y;
		for (int k = 0; k < height - jy + 20; k += 3) {
			int spread = 2 + k / 26;
			g.fill(jx - spread - 2, jy + k, jx - spread + 1, jy + k + 3, 0xFF6C7074);
			g.fill(jx + spread - 1, jy + k, jx + spread + 2, jy + k + 3, 0xFF8A8F94);
		}
		if (coming) g.fill(jx - 3, jy - 5, jx + 4, jy + 3, 0xFFB0A698);
		if (hurt > 0) g.fill(0, 0, width, height, Math.min(170, hurt * 12) << 24 | (soft ? 0x202020 : 0x6A0000));
		String t = done > 0 ? "It is out." : coming ? "Now bring it out. Slowly." : held ? "Go in. Do not touch the sides." : "Hold the left button and follow the way in.";
		g.drawCenteredTextWithShadow(textRenderer, t, width / 2, 12, 0xFFC8B8A8);
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.gui.Click click, boolean doubled) {
		if (click.button() == 0) {
			held = true;
			lastX = click.x();
			lastY = click.y();
		}
		return true;
	}

	@Override
	public boolean mouseReleased(net.minecraft.client.gui.Click click) {
		held = false;
		return true;
	}

	@Override
	public boolean mouseDragged(net.minecraft.client.gui.Click click, double dx, double dy) {
		if (held && lastX >= 0) {
			vx += (float) (click.x() - lastX) * 0.55F;
			vy += (float) (click.y() - lastY) * 0.55F;
		}
		lastX = click.x();
		lastY = click.y();
		return true;
	}

	@Override
	public void tick() {
		super.tick();
		if (hurt > 0) hurt--;
		if (done > 0) {
			if (++done % 20 == 0) ClientWar.act("out"); // it only counts once enough time has really passed
			return;
		}
		// your hands shake, worse with every beat
		float shake = 0.35F + 0.5F * Math.max(0, MathHelper.sin(age * 0.42F));
		x += vx + (float) (Math.random() - 0.5) * shake * 2.4F;
		y += vy + (float) (Math.random() - 0.5) * shake;
		vx *= 0.35F;
		vy *= 0.35F;
		float step = MathHelper.clamp((0.86F - y / height) / 0.68F * STEPS, 0, STEPS);
		y = MathHelper.clamp(y, cy(STEPS) - 2, cy(0) + 6);
		if (Math.abs(x - cx(step)) > room(step) + 1 && step > 2) {
			ClientWar.act("slip");
			hurt = 16;
			reached = coming ? Math.min(STEPS, step + 14) : Math.max(0, step - 14);
			y = cy(reached);
			x = cx(reached);
			vx = vy = 0;
			held = false;
		}
		if (!coming && step >= STEPS - 0.6F) {
			coming = true;
			ClientWar.sound("minecraft:block.chain.place", 1.7F, 0.5F);
		} else if (coming && step <= 1) done = 1;
		if (age % 15 == 0) ClientWar.sound("heartbeat", 1F, 0.5F);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}
}
