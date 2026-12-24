package com.doctornowhere.client.screen;

import com.doctornowhere.client.world.ClientWar;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;

/** Several things to choose from, one card each: missions, roles, land, what somebody has learned. */
public class CardsScreen extends Look {
	private record Card(String title, String right, String command, float bar, boolean on, List<OrderedText> text, int height) {}

	private final JsonObject data;
	private final String name, head;
	private final List<Card> cards = new ArrayList<>();
	private List<OrderedText> top = List.of();
	private int x, y, w, h, tall;
	private double scroll;

	public CardsScreen(JsonObject o) {
		super(Text.literal(o.get("name").getAsString()));
		data = o;
		name = o.get("name").getAsString();
		head = o.get("head").getAsString();
	}

	@Override
	protected void init() {
		clearLines();
		cards.clear();
		w = Math.min(430, width - 20);
		x = (width - w) / 2;
		top = head.isEmpty() ? List.of() : textRenderer.wrapLines(Text.literal(head), w - 28);
		tall = 0;
		for (var e : data.getAsJsonArray("cards")) {
			JsonObject c = e.getAsJsonObject();
			List<OrderedText> t = textRenderer.wrapLines(Text.literal(c.get("x").getAsString()), w - 44);
			float bar = c.has("b") ? c.get("b").getAsFloat() : -1;
			int high = 19 + t.size() * 10 + (bar >= 0 ? 7 : 0);
			cards.add(new Card(c.get("t").getAsString(), c.get("r").getAsString(), c.get("c").getAsString(), bar, c.has("o") && c.get("o").getAsBoolean(), t, high));
			tall += high + 4;
		}
		JsonArray foot = data.getAsJsonArray("foot");
		int fixed = 32 + top.size() * 11 + foot.size() * 15 + 14;
		h = Math.min(height - 16, fixed + tall);
		y = Math.max(8, (height - h) / 2);
		for (int i = 0; i < foot.size(); i++) {
			JsonArray a = foot.get(i).getAsJsonArray();
			String command = a.get(1).getAsString();
			line(x + 12, y + h - 9 - (foot.size() - i) * 15, w - 24, a.get(0).getAsString(), false, () -> go(command));
		}
		scroll = MathHelper.clamp(scroll, 0, most());
	}

	private void go(String command) {
		if (client != null) client.setScreen(null);
		if (!command.isEmpty()) ClientWar.command(command);
	}

	private int from() {
		return y + 28 + top.size() * 11;
	}

	private int room() {
		return y + h - 12 - data.getAsJsonArray("foot").size() * 15 - from();
	}

	private double most() {
		return Math.max(0, tall - room());
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
		scroll = MathHelper.clamp(scroll - vertical * 22, 0, most());
		return true;
	}

	/** The card under the mouse, or null. */
	private Card over(double mx, double my) {
		if (mx < x + 10 || mx > x + w - 14 || my < from() || my > from() + room()) return null;
		int at = from() - (int) scroll;
		for (Card c : cards) {
			if (my >= at && my < at + c.height) return c.command.isEmpty() ? null : c;
			at += c.height + 4;
		}
		return null;
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		Card c = click.button() == 0 ? over(click.x(), click.y()) : null;
		if (c == null) return super.mouseClicked(click, doubled);
		if (client != null) client.getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.ui(net.minecraft.sound.SoundEvents.ITEM_BOOK_PAGE_TURN, 1F));
		go(c.command);
		return true;
	}

	@Override
	protected void draw(DrawContext g, int mx, int my, float delta) {
		sheet(g, PLATE, x, y, w, h);
		g.fill(x, y, x + 3, y + h, 0xFFC8B070);
		g.drawText(textRenderer, name, x + 14, y + 9, 0xFFF2EADC, false);
		g.fill(x + 12, y + 21, x + w - 12, y + 22, 0x40FFFFFF);
		for (int i = 0; i < top.size(); i++) g.drawText(textRenderer, top.get(i), x + 14, y + 26 + i * 11, 0xFFB8AE9E, false);
		int a = from(), room = room();
		Card over = over(mx, my);
		g.enableScissor(x + 8, a, x + w - 8, a + room);
		int at = a - (int) scroll;
		for (Card c : cards) {
			if (at + c.height > a && at < a + room) {
				g.fill(x + 12, at, x + w - 16, at + c.height, c == over ? 0x50C8A070 : 0x30000000);
				g.fill(x + 12, at, x + 14, at + c.height, c.on ? 0xFF88A860 : c == over ? 0xFFF0C890 : 0xFF6E5C48);
				g.drawText(textRenderer, c.title, x + 20, at + 5, c == over ? 0xFFFFE8C0 : 0xFFE8D8A8, false);
				g.drawText(textRenderer, c.right, x + w - 22 - textRenderer.getWidth(c.right), at + 5, 0xFFC8B070, false);
				for (int i = 0; i < c.text.size(); i++) g.drawText(textRenderer, c.text.get(i), x + 20, at + 16 + i * 10, 0xFFB8AE9E, false);
				if (c.bar >= 0) {
					int b = at + c.height - 7, full = w - 46;
					g.fill(x + 20, b, x + 20 + full, b + 3, 0x50FFFFFF);
					g.fill(x + 20, b, x + 20 + (int) (full * Math.min(1, c.bar)), b + 3, 0xFFC8B070);
				}
			}
			at += c.height + 4;
		}
		g.disableScissor();
		if (most() > 0) {
			int size = Math.max(14, room * room / tall), pos = a + (int) ((room - size) * scroll / most());
			g.fill(x + w - 11, a, x + w - 9, a + room, 0x30FFFFFF);
			g.fill(x + w - 11, pos, x + w - 9, pos + size, 0xFFA89878);
		}
		drawLines(g, mx, my);
	}
}
