package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.ProfileComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Three pages in a chest: who, which faction, and what to do about it. It is an ordinary chest screen, so nobody's game has
 * to have this mod but the one that runs the world. Nothing in it can be taken out.
 */
public final class RelationsMenu extends GenericContainerScreenHandler {
	private static final int SIZE = 54;
	private static final int[] FACTIONS = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24, 29, 30, 31, 32, 33};

	private final SimpleInventory shown;
	private final ServerPlayerEntity admin;
	private final Map<Integer, Runnable> buttons = new HashMap<>();
	private UUID who;
	private Faction faction;

	private RelationsMenu(int id, PlayerInventory inv, SimpleInventory shown, ServerPlayerEntity admin, ServerPlayerEntity about) {
		super(ScreenHandlerType.GENERIC_9X6, id, inv, shown, 6);
		this.shown = shown;
		this.admin = admin;
		List<ServerPlayerEntity> all = players();
		who = about != null ? about.getUuid() : all.size() == 1 ? all.get(0).getUuid() : null;
		draw();
	}

	public static void open(ServerPlayerEntity admin, ServerPlayerEntity about) {
		admin.openHandledScreen(new SimpleNamedScreenHandlerFactory((id, inv, p) -> new RelationsMenu(id, inv, new SimpleInventory(SIZE), admin, about), Text.literal("Faction relations")));
	}

	private List<ServerPlayerEntity> players() {
		return admin.getEntityWorld().getServer().getPlayerManager().getPlayerList();
	}

	private ServerPlayerEntity chosen() {
		return who == null ? null : admin.getEntityWorld().getServer().getPlayerManager().getPlayer(who);
	}

	// ---------------------------------------------------------------- the pages

	private void draw() {
		buttons.clear();
		for (int i = 0; i < SIZE; i++) shown.setStack(i, ItemStack.EMPTY);
		ServerPlayerEntity p = chosen();
		if (War.get() == null) return;
		if (p == null) {
			who = null;
			faction = null;
			everybody();
		} else if (faction == null) everyFaction(p);
		else one(p, faction);
	}

	private void everybody() {
		int i = 0;
		for (ServerPlayerEntity p : players()) {
			if (i >= SIZE) break; // /relations menu <player> still reaches the rest
			put(i++, head(p, "Click to see how the factions treat them"), () -> who = p.getUuid());
		}
	}

	private ItemStack head(ServerPlayerEntity p, String more) {
		ItemStack s = icon(Items.PLAYER_HEAD, text(RelationsCommand.name(p), 0xFFE08A), belongs(p), gray(more));
		s.set(DataComponentTypes.PROFILE, ProfileComponent.ofStatic(p.getGameProfile()));
		return s;
	}

	private static Text belongs(ServerPlayerEntity p) {
		for (Faction f : Faction.ALL) if (Relations.member(p, f)) return text("Belongs to " + War.title(f), RelationsCommand.readable(War.color(f)));
		return gray("Belongs to nobody");
	}

	private void everyFaction(ServerPlayerEntity p) {
		put(4, head(p, "Pick a faction below"), null);
		for (int i = 0; i < FACTIONS.length; i++) {
			Faction f = Faction.ALL[i];
			ItemStack s = badge(p, f);
			put(FACTIONS[i], s, () -> faction = f);
		}
		if (players().size() > 1) put(45, icon(Items.ARROW, text("Back", 0xFFFFFF), gray("Pick somebody else")), () -> who = null);
		int[] at = {47, 48, 49, 50, 51};
		for (int i = 0; i < 5; i++) {
			Relations.Level l = Relations.Level.values()[i];
			put(at[i], icon(look(l), text("Every faction: " + l.title, color(l)), gray(about(l))), () -> {
				for (Faction f : Faction.ALL) Relations.set(p, f, l);
				told(RelationsCommand.name(p) + " and every faction: " + l.title.toLowerCase(java.util.Locale.ROOT) + ".");
			});
		}
		put(53, icon(Items.TNT, text("Start over", 0xFF6A5A), gray("Forget everything between them and every faction,"), gray("and leave the one they are in")), () -> {
			Relations.reset(p);
			told(RelationsCommand.name(p) + " is a stranger to every faction again.");
		});
	}

	private static ItemStack badge(ServerPlayerEntity p, Faction f) {
		int n = Relations.standing(p, f);
		String now = Relations.now(p, f);
		List<Text> l = new ArrayList<>(List.of(text(now, now.startsWith("Hostile") || now.startsWith("Enemy") || now.startsWith("Hunting") ? 0xFF6A5A : now.startsWith("Neutral") ? 0xD8D0C0 : 0x8FE07A), gray("Points: " + n + " (from -100 to 100)")));
		ItemStack s = icon(look(f), text(War.title(f), RelationsCommand.readable(War.color(f))), l.toArray(Text[]::new));
		if (Relations.member(p, f)) s.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
		return s;
	}

	private void one(ServerPlayerEntity p, Faction f) {
		put(4, badge(p, f), null);
		put(0, head(p, "This is about them"), null);
		for (int i = 0; i < 5; i++) {
			Relations.Level l = Relations.Level.values()[i];
			put(20 + i, icon(look(l), text(l.title, color(l)), gray(about(l))), () -> {
				Relations.set(p, f, l);
				told(p, f);
			});
		}
		int[] by = {-25, -5, 5, 25};
		for (int i = 0; i < 4; i++) {
			int n = by[i];
			put(29 + i + (i > 1 ? 1 : 0), icon(n < 0 ? Items.RED_CANDLE : Items.LIME_CANDLE, text((n > 0 ? "+" : "") + n + " points", n < 0 ? 0xFF6A5A : 0x8FE07A), gray("-50 or less: they shoot on sight"), gray("30 or more: they greet them like a friend")), () -> {
				Relations.number(p, f, Relations.standing(p, f) + n);
				told(p, f);
			});
		}
		put(31, icon(Items.PAPER, text("Points: " + Relations.standing(p, f), 0xFFFFFF), gray("What they do in the game keeps changing this")), null);
		boolean in = Relations.member(p, f);
		put(39, in ? icon(Items.LEATHER_BOOTS, text("Take them out of this faction", 0xFFC46A), gray("Nobody will call them a deserter")) : icon(Items.IRON_CHESTPLATE, text("Put them in this faction", 0x8FE07A), gray("Its enemies become their enemies")), () -> {
			if (in) Relations.leave(p);
			else Relations.join(p, f);
			told(p, f);
		});
		int hunted = Relations.wantedFor(p, f);
		put(41, icon(hunted > 0 ? Items.BELL : Items.STICK, text("Call off the hunt", hunted > 0 ? 0xFFC46A : 0x9A9284), gray(hunted > 0 ? "They are after them for " + hunted + " more seconds" : "Nobody here is hunting them")), hunted > 0 ? () -> {
			Relations.forgive(p, f);
			told(p, f);
		} : null);
		put(45, icon(Items.ARROW, text("Back", 0xFFFFFF), gray("Every faction")), () -> faction = null);
	}

	/** Close to their color on the war map, and no two alike. */
	private static Item look(Faction f) {
		return switch (f) {
			case COLLECTORS -> Items.RED_WOOL;
			case FORSAKEN -> Items.PURPLE_WOOL;
			case FREE_CAMPS -> Items.LIME_WOOL;
			case NINTH_DIVISION -> Items.GREEN_TERRACOTTA;
			case LANTERN_GUARD -> Items.YELLOW_WOOL;
			case SALT_REPUBLIC -> Items.CYAN_WOOL;
			case HOLLOW_CROWN -> Items.CRIMSON_PLANKS;
			case VESPER_INSTITUTE -> Items.WHITE_WOOL;
			case IRONMOUTH_UNION -> Items.ORANGE_WOOL;
			case DROWNED_FLEET -> Items.BLUE_WOOL;
			case PALE_ROAD -> Items.BIRCH_PLANKS;
			case HEARTHLESS -> Items.BROWN_WOOL;
			case BLACK_ORCHARD -> Items.MOSS_BLOCK;
			case ALDER_RANGERS -> Items.GREEN_WOOL;
			case GLASS_EYE -> Items.LIGHT_GRAY_WOOL;
			default -> Items.WHITE_BANNER;
		};
	}

	private static Item look(Relations.Level l) {
		return switch (l) {
			case ALLY -> Items.DIAMOND;
			case FRIENDLY -> Items.EMERALD;
			case NEUTRAL -> Items.QUARTZ;
			case HOSTILE -> Items.REDSTONE;
			case ENEMY -> Items.IRON_SWORD;
		};
	}

	private static int color(Relations.Level l) {
		return switch (l) {
			case ALLY -> 0x7AD8E0;
			case FRIENDLY -> 0x8FE07A;
			case NEUTRAL -> 0xE8E0D0;
			case HOSTILE -> 0xFF8A6A;
			case ENEMY -> 0xFF4A3A;
		};
	}

	private static String about(Relations.Level l) {
		return switch (l) {
			case ALLY -> "Never attacks them first, whatever they do";
			case FRIENDLY -> "Likes them, until they do something bad";
			case NEUTRAL -> "Lets them come and go, until they do something bad";
			case HOSTILE -> "Shoots on sight, until they win them over";
			case ENEMY -> "Shoots on sight, whatever they do";
		};
	}

	// ---------------------------------------------------------------- the pieces

	private static Text gray(String s) {
		return Text.literal(s).styled(x -> x.withItalic(false).withColor(Formatting.GRAY));
	}

	private static MutableText text(String s, int color) {
		return Text.literal(s).styled(x -> x.withItalic(false).withColor(color));
	}

	private static ItemStack icon(Item i, Text name, Text... lore) {
		ItemStack s = new ItemStack(i);
		s.set(DataComponentTypes.CUSTOM_NAME, name);
		s.set(DataComponentTypes.LORE, new LoreComponent(List.of(lore)));
		s.remove(DataComponentTypes.ATTRIBUTE_MODIFIERS);
		return s;
	}

	private void put(int slot, ItemStack s, Runnable go) {
		shown.setStack(slot, s);
		if (go != null) buttons.put(slot, go);
	}

	private void told(ServerPlayerEntity p, Faction f) {
		told(RelationsCommand.line(p, f, true).getString());
	}

	/** The same as typing it, so other admins see it too. */
	private void told(String s) {
		admin.getCommandSource().sendFeedback(() -> Text.literal(s), true);
	}

	// ---------------------------------------------------------------- clicks

	@Override
	public void onSlotClick(int slot, int button, SlotActionType type, PlayerEntity player) {
		if (RelationsCommand.ADMIN.test(admin.getCommandSource())) {
			Runnable go = type == SlotActionType.PICKUP || type == SlotActionType.QUICK_MOVE ? buttons.get(slot) : null;
			if (go != null && chosenIsHere()) {
				go.run();
				admin.getEntityWorld().playSound(null, admin.getX(), admin.getY(), admin.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundCategory.MASTER, 0.25F, 1F);
				draw();
			} else if (go != null) draw(); // they have left
		} else admin.closeHandledScreen(); // no longer an admin
		sendContentUpdates();
		syncState(); // whatever the other side thinks it picked up, it did not
	}

	private boolean chosenIsHere() {
		return War.get() != null && (who == null || chosen() != null);
	}

	@Override
	public ItemStack quickMove(PlayerEntity player, int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean canUse(PlayerEntity player) {
		return true;
	}
}
