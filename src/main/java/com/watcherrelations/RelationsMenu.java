package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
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
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * All of it in a chest: who, which faction, what to do about it, and what the factions do to each other. It is an ordinary
 * chest screen, so nobody's game has to have this mod but the one that runs the world. Nothing in it can be taken out.
 */
public final class RelationsMenu extends GenericContainerScreenHandler {
	private static final int SIZE = 54;
	private static final int[] FACTIONS = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24, 29, 30, 31, 32, 33};
	private static final int[] MINUTES = {0, 10, 30, 60, 180, 1440};

	private enum Page { HOME, PLAYER, PAIR, ONE, OTHER, PACT, SETUPS, HISTORY, EVENTS, TOWN, WHO, TO }

	private enum Event { REBELLION, COUP, SWITCH, SURRENDER }

	private final SimpleInventory shown;
	private final ServerPlayerEntity admin;
	private final Map<Integer, Runnable> buttons = new HashMap<>(), shifted = new HashMap<>();
	private Page page = Page.HOME;
	private Who who;
	private Faction faction, other;
	private Event event;
	private WarMap.Site town;
	private Rebellion.Strength strength = Rebellion.Strength.NORMAL;
	private boolean spreads, everything;
	private int from, minutes;

	private RelationsMenu(int id, PlayerInventory inv, SimpleInventory shown, ServerPlayerEntity admin, Who about) {
		super(ScreenHandlerType.GENERIC_9X6, id, inv, shown, 6);
		this.shown = shown;
		this.admin = admin;
		who = about;
		if (about != null) page = Page.PLAYER;
		draw();
	}

	public static void open(ServerPlayerEntity admin, Who about) {
		admin.openHandledScreen(new SimpleNamedScreenHandlerFactory((id, inv, p) -> new RelationsMenu(id, inv, new SimpleInventory(SIZE), admin, about), Text.literal("Faction relations")));
	}

	private String by() {
		return RelationsCommand.name(admin);
	}

	// ---------------------------------------------------------------- the pages

	private void draw() {
		buttons.clear();
		shifted.clear();
		for (int i = 0; i < SIZE; i++) shown.setStack(i, ItemStack.EMPTY);
		if (War.get() == null) return;
		if (who != null && !who.known()) {
			who = null;
			page = Page.HOME;
		}
		switch (page) {
			case HOME -> home();
			case PLAYER -> everyFaction(who);
			case PAIR -> one(who, faction);
			case ONE -> pick("Which faction?", null, f -> {
				faction = f;
				page = Page.OTHER;
			}, Page.HOME);
			case OTHER -> pick("And which other one?", faction, f -> {
				other = f;
				page = Page.PACT;
			}, Page.ONE);
			case PACT -> pact(faction, other);
			case SETUPS -> setups();
			case HISTORY -> history();
			case EVENTS -> events();
			case TOWN -> towns();
			case WHO -> whom();
			case TO -> winner();
		}
	}

	private void back(Page to) {
		put(45, icon(Items.ARROW, text("Back", 0xFFFFFF)), () -> page = to);
	}

	private void home() {
		List<Who> all = Who.all();
		if (from >= all.size()) from = 0;
		for (int i = 0; i < 45 && from + i < all.size(); i++) {
			Who p = all.get(from + i);
			put(i, head(p, p.here() == null ? "Not here just now. It can be changed all the same" : "Click to see how the factions treat them"), () -> {
				who = p;
				page = Page.PLAYER;
			});
		}
		if (from > 0) put(45, icon(Items.ARROW, text("Page before", 0xFFFFFF)), () -> from = Math.max(0, from - 45));
		if (from + 45 < all.size()) put(53, icon(Items.ARROW, text("Next page", 0xFFFFFF)), () -> from += 45);
		put(47, icon(Items.WHITE_BANNER, text("Factions among themselves", 0x9AD0FF), gray("Truce, trade, alliance, war, betrayal")), () -> page = Page.ONE);
		put(48, icon(Items.BELL, text("Make something happen", 0xFF9A5A), gray("Rebellion, coup, a town that changes sides, surrender")), () -> page = Page.EVENTS);
		put(49, icon(Items.BOOKSHELF, text("Setups", 0xE0C080), gray("Everything about one player, saved under a name,"), gray("to be put on anybody else")), () -> {
			who = null;
			page = Page.SETUPS;
		});
		put(50, icon(Items.CLOCK, text("What has been changed", 0xD8D0C0), gray("By whom, and when, and a way back")), () -> {
			from = 0;
			page = Page.HISTORY;
		});
		boolean t = Relations.data().tell;
		put(51, icon(t ? Items.OAK_SIGN : Items.LIGHT_GRAY_DYE, text(t ? "Players are told" : "Players are not told", t ? 0x8FE07A : 0x9A9284), gray("Whether they hear of it when an admin changes something")), () -> {
			Relations.data().tell = !t;
			Relations.changed();
		});
	}

	private ItemStack head(Who p, String more) {
		ItemStack s = icon(Items.PLAYER_HEAD, text(p.name(), p.here() == null ? 0x9A9284 : 0xFFE08A), belongs(p), gray(more));
		ServerPlayerEntity here = p.here();
		s.set(DataComponentTypes.PROFILE, here == null ? ProfileComponent.ofDynamic(p.id()) : ProfileComponent.ofStatic(here.getGameProfile()));
		return s;
	}

	private static Text belongs(Who p) {
		for (Faction f : Faction.ALL) if (Relations.member(p, f)) return text("Belongs to " + War.title(f), RelationsCommand.readable(War.color(f)));
		return gray("Belongs to nobody");
	}

	/** How long whatever is clicked next is going to last. */
	private void clock(int slot) {
		String s = minutes == 0 ? "For good" : minutes < 60 ? "For " + minutes + " minutes" : minutes < 1440 ? "For " + minutes / 60 + (minutes == 60 ? " hour" : " hours") : "For a day";
		put(slot, icon(Items.CLOCK, text(s, minutes == 0 ? 0xD8D0C0 : 0xFFE08A), gray("How long the next change lasts. Click to change it."), gray("Afterwards everything is as it was before")), () -> {
			int i = 0;
			while (i < MINUTES.length - 1 && MINUTES[i] != minutes) i++;
			minutes = MINUTES[(i + 1) % MINUTES.length];
		});
	}

	private String lasts() {
		return minutes == 0 ? "" : ", for " + minutes + " min";
	}

	private void everyFaction(Who p) {
		put(4, head(p, "Pick a faction below"), null);
		clock(8);
		put(0, icon(Items.BOOKSHELF, text("Setups", 0xE0C080), gray("Put one on " + p.name() + ", or save how it is now")), () -> page = Page.SETUPS);
		for (int i = 0; i < FACTIONS.length; i++) {
			Faction f = Faction.ALL[i];
			put(FACTIONS[i], badge(p, f), () -> {
				faction = f;
				page = Page.PAIR;
			});
		}
		put(45, icon(Items.ARROW, text("Back", 0xFFFFFF), gray("Pick somebody else")), () -> {
			who = null;
			page = Page.HOME;
		});
		int[] at = {47, 48, 49, 50, 51};
		for (int i = 0; i < 5; i++) {
			Relations.Level l = Relations.Level.values()[i];
			put(at[i], icon(look(l), text("Every faction: " + l.title, color(l)), gray(about(l))), () -> {
				RelationsCommand.change(by(), List.of(p), List.of(Faction.ALL), minutes, l.title.toLowerCase(Locale.ROOT), (w, f) -> Relations.set(w, f, l));
				told(p.name() + " and every faction: " + l.title.toLowerCase(Locale.ROOT) + lasts() + ".");
			});
		}
		put(53, icon(Items.TNT, text("Start over", 0xFF6A5A), gray("Forget everything between them and every faction,"), gray("and leave the one they are in")), () -> {
			RelationsCommand.everybody(by(), p, Relations::reset, "a stranger again");
			told(p.name() + " is a stranger to every faction again.");
		});
	}

	private static ItemStack badge(Who p, Faction f) {
		int n = Relations.standing(p, f), left = Relations.minutesLeft(p, f);
		String now = Relations.now(p, f);
		List<Text> l = new ArrayList<>(List.of(text(now, now.startsWith("Hostile") || now.startsWith("Enemy") || now.startsWith("Hunting") ? 0xFF6A5A : now.startsWith("Neutral") ? 0xD8D0C0 : 0x8FE07A), gray("Points: " + n + " (from -100 to 100)")));
		if (left > 0) l.add(text("For " + left + " more min", 0xFFE08A));
		for (Relations.Door d : Relations.Door.values()) {
			Boolean b = Relations.door(p.id(), f, d);
			if (b != null) l.add(text(d.title + ": " + (b ? "always" : "never"), b ? 0x8FE07A : 0xFF6A5A));
		}
		l.add(gray("Led by " + Events.leader(f)));
		ItemStack s = icon(look(f), text(War.title(f), RelationsCommand.readable(War.color(f))), l.toArray(Text[]::new));
		if (Relations.member(p, f)) s.set(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true);
		return s;
	}

	private void one(Who p, Faction f) {
		put(4, badge(p, f), null);
		put(0, head(p, "This is about them"), null);
		clock(8);
		for (int i = 0; i < 5; i++) {
			Relations.Level l = Relations.Level.values()[i];
			put(20 + i, icon(look(l), text(l.title, color(l)), gray(about(l))), () -> {
				RelationsCommand.change(by(), List.of(p), List.of(f), minutes, l.title.toLowerCase(Locale.ROOT), (w, k) -> Relations.set(w, k, l));
				told(p, f);
			});
		}
		int[] by = {-25, -5, 5, 25};
		for (int i = 0; i < 4; i++) {
			int n = by[i];
			put(29 + i + (i > 1 ? 1 : 0), icon(n < 0 ? Items.RED_CANDLE : Items.LIME_CANDLE, text((n > 0 ? "+" : "") + n + " points", n < 0 ? 0xFF6A5A : 0x8FE07A), gray("-50 or less: they shoot on sight"), gray("30 or more: they greet them like a friend")), () -> {
				RelationsCommand.change(by(), List.of(p), List.of(f), minutes, (n > 0 ? "+" : "") + n + " points", (w, k) -> Relations.number(w, k, Relations.standing(w, k) + n));
				told(p, f);
			});
		}
		put(31, icon(Items.PAPER, text("Points: " + Relations.standing(p, f), 0xFFFFFF), gray("What they do in the game keeps changing this")), null);
		boolean in = Relations.member(p, f);
		put(39, in ? icon(Items.LEATHER_BOOTS, text("Take them out of this faction", 0xFFC46A), gray("Nobody will call them a deserter")) : icon(Items.IRON_CHESTPLATE, text("Put them in this faction", 0x8FE07A), gray("Its enemies become their enemies")), () -> {
			RelationsCommand.change(by(), List.of(p), List.of(f), 0, in ? "left" : "joined", (w, k) -> {
				if (in) Relations.leave(w);
				else Relations.join(w, k);
			});
			told(p, f);
		});
		int hunted = Relations.wantedFor(p, f);
		put(41, icon(hunted > 0 ? Items.BELL : Items.STICK, text("Call off the hunt", hunted > 0 ? 0xFFC46A : 0x9A9284), gray(hunted > 0 ? "They are after them for " + hunted + " more seconds" : "Nobody here is hunting them")), hunted > 0 ? () -> {
			RelationsCommand.change(by(), List.of(p), List.of(f), 0, "forgiven", Relations::forgive);
			told(p, f);
		} : null);
		Item[] look = {Items.EMERALD, Items.OAK_DOOR, Items.IRON_DOOR, Items.WRITABLE_BOOK};
		for (int i = 0; i < 4; i++) {
			Relations.Door d = Relations.Door.values()[i];
			Boolean b = Relations.door(p.id(), f, d), next = b == null ? Boolean.TRUE : b ? Boolean.FALSE : null;
			ItemStack s = icon(b == null ? look[i] : b ? Items.LIME_DYE : Items.RED_DYE, text(d.title + ": " + (b == null ? "up to them" : b ? "always" : "never"), b == null ? 0xD8D0C0 : b ? 0x8FE07A : 0xFF6A5A), gray(d.about + "."), gray("Click: up to them, always, never"));
			put(47 + i, s, () -> {
				RelationsCommand.change(by(), List.of(p), List.of(f), minutes, d.title.toLowerCase(Locale.ROOT) + ": " + (next == null ? "up to them" : next ? "always" : "never"), (w, k) -> Relations.door(w, k, d, next));
				told(p.name() + " and " + War.title(f) + ", " + d.title.toLowerCase(Locale.ROOT) + ": " + (next == null ? "up to them" : next ? "always" : "never") + lasts() + ".");
			});
		}
		put(45, icon(Items.ARROW, text("Back", 0xFFFFFF), gray("Every faction")), () -> page = Page.PLAYER);
	}

	// ---------------------------------------------------------------- the factions among themselves

	/** @param with the one that has been picked already */
	private void pick(String title, Faction with, java.util.function.Consumer<Faction> then, Page to) {
		put(4, icon(Items.WHITE_BANNER, text(title, 0xFFE08A), with == null ? gray(" ") : text(War.title(with), RelationsCommand.readable(War.color(with)))), null);
		for (int i = 0; i < FACTIONS.length; i++) {
			Faction f = Faction.ALL[i];
			if (f == with) continue;
			List<Text> l = new ArrayList<>();
			int n = Events.towns(War.get(), f).size();
			l.add(gray("Led by " + Events.leader(f) + ", " + n + (n == 1 ? " town" : " towns")));
			if (with != null && Pacts.off() == null) {
				String k = Pacts.now(with, f);
				l.add(text(k + (Pacts.held(with, f) ? " (stays that way)" : ""), k.equals("War") ? 0xFF6A5A : 0x8FE07A));
				l.add(gray("They " + Pacts.feels(Pacts.feeling(with, f)) + " (" + Pacts.feeling(with, f) + ")"));
			} else if (Pacts.off() == null) for (Faction o : Faction.ALL) if (o != f && !Pacts.now(f, o).equals("War")) l.add(text(Pacts.now(f, o) + " with " + War.title(o), 0x8FE07A));
			put(FACTIONS[i], icon(look(f), text(War.title(f), RelationsCommand.readable(War.color(f))), l.toArray(Text[]::new)), () -> then.accept(f));
		}
		back(to);
	}

	private void pact(Faction a, Faction b) {
		String no = Pacts.off();
		back(Page.OTHER);
		if (no != null) {
			put(22, icon(Items.BARRIER, text("Not here", 0xFF6A5A), wrap(no)), null);
			return;
		}
		boolean held = Pacts.held(a, b);
		int n = Pacts.feeling(a, b);
		put(3, icon(look(a), text(War.title(a), RelationsCommand.readable(War.color(a)))), null);
		put(5, icon(look(b), text(War.title(b), RelationsCommand.readable(War.color(b)))), null);
		put(4, icon(Items.PAPER, text(Pacts.now(a, b), 0xFFFFFF), gray("They " + Pacts.feels(n) + " (" + n + ")")), null);
		Item[] look = {Items.WHITE_WOOL, Items.EMERALD, Items.DIAMOND, Items.IRON_SWORD, Items.SPIDER_EYE};
		int[] color = {0xE8E0D0, 0x8FE07A, 0x7AD8E0, 0xFF8A6A, 0xFF4A3A};
		for (int i = 0; i < 5; i++) {
			Pacts.Kind k = Pacts.Kind.values()[i];
			put(20 + i, icon(look[i], text(k.title, color[i]), wrap(k == Pacts.Kind.BETRAYAL ? War.title(a) + " turn on " + War.title(b) + ", and everybody hears of it" : k.about)), () -> {
				RelationsCommand.pact(by(), a, b, k);
				told(RelationsCommand.between(a, b).getString());
			});
		}
		int[] by = {-25, -5, 5, 25};
		for (int i = 0; i < 4; i++) {
			int d = by[i];
			put(29 + i + (i > 1 ? 1 : 0), icon(d < 0 ? Items.RED_CANDLE : Items.LIME_CANDLE, text((d > 0 ? "+" : "") + d, d < 0 ? 0xFF6A5A : 0x8FE07A), gray("How much they like each other")), () -> {
				RelationsCommand.feeling(by(), a, b, Math.max(-100, Math.min(100, Pacts.feeling(a, b) + d)));
				told(RelationsCommand.between(a, b).getString());
			});
		}
		put(31, icon(Items.PAPER, text("They " + Pacts.feels(n) + " (" + n + ")", 0xFFFFFF), gray("What they do in the war keeps changing this")), null);
		put(40, icon(held ? Items.LIME_DYE : Items.GRAY_DYE, text(held ? "It stays this way" : "They can change it themselves", held ? 0x8FE07A : 0xD8D0C0), gray("Whether they may end it, or agree on something else")), () -> {
			RelationsCommand.keep(by(), a, b, !held);
			told(RelationsCommand.between(a, b).getString());
		});
	}

	// ---------------------------------------------------------------- setups and history

	private void setups() {
		Who p = who;
		List<Who> on = p != null ? List.of(p) : admin.getEntityWorld().getServer().getPlayerManager().getPlayerList().stream().map(Who::of).toList();
		String name = p != null ? p.name() : on.size() == 1 ? on.get(0).name() : "everybody who is here";
		int i = 0;
		for (var e : Setups.all().entrySet()) {
			if (i >= 45) break;
			boolean always = Setups.builtIn(e.getKey());
			List<Text> l = new ArrayList<>(List.of(wrap(e.getValue().from)));
			l.add(text("Click: put it on " + name, 0x8FE07A));
			if (!always) l.add(text("Shift and click: delete it", 0xFF6A5A));
			put(i, icon(always ? Items.BOOK : Items.ENCHANTED_BOOK, text(e.getKey(), 0xE0C080), l.toArray(Text[]::new)), () -> {
				RelationsCommand.load(by(), e.getKey(), on, minutes);
				told("\"" + e.getKey() + "\" is on " + name + " now" + lasts() + ".");
			});
			if (!always) shifted.put(i, () -> {
				Relations.data().setups.remove(e.getKey());
				Relations.changed();
				told("Deleted \"" + e.getKey() + "\".");
			});
			i++;
		}
		back(p != null ? Page.PLAYER : Page.HOME);
		clock(53);
		if (p != null) put(49, icon(Items.WRITABLE_BOOK, text("Save how it is now", 0x8FE07A), gray("How every faction treats " + p.name())), () -> {
			int k = 1;
			while (Setups.all().containsKey(Setups.clean(p.name()) + "-" + k)) k++;
			String n = Setups.clean(p.name()) + "-" + k;
			Setups.save(n, p);
			admin.sendMessage(Text.literal("Saved as \"" + n + "\". ").append(Text.literal("[Give it another name]").styled(x -> x.withColor(0xFFC46A).withClickEvent(new ClickEvent.SuggestCommand("/relations setup rename " + n + " ")))), false);
		});
	}

	private void history() {
		List<Data.Entry> l = History.newest();
		if (from >= l.size()) from = 0;
		for (int i = 0; i < 45 && from + i < l.size(); i++) {
			Data.Entry e = l.get(from + i);
			List<Text> t = new ArrayList<>(List.of(wrap(e.text)));
			Text first = t.remove(0);
			t.add(gray(e.by + ", " + History.ago(e.at)));
			t.add(e.undone ? gray("Taken back") : e.never ? gray("This cannot be taken back") : text("Click: make it as it was before", 0xFFC46A));
			put(i, icon(e.undone ? Items.GRAY_DYE : e.never ? Items.MAP : Items.PAPER, Text.literal(first.getString()).styled(x -> x.withItalic(false).withColor(e.undone ? 0x9A9284 : 0xFFFFFF)), t.toArray(Text[]::new)), e.undone || e.never ? null : () -> {
				String no = History.undo(e, by());
				told(no != null ? no : "Taken back: " + e.text);
			});
		}
		if (l.isEmpty()) put(22, icon(Items.PAPER, text("Nothing yet", 0xD8D0C0)), null);
		back(Page.HOME);
		if (from + 45 < l.size()) put(53, icon(Items.ARROW, text("Older", 0xFFFFFF)), () -> from += 45);
	}

	// ---------------------------------------------------------------- making something happen

	private void events() {
		put(4, icon(Items.BELL, text("Make something happen", 0xFF9A5A)), null);
		put(19, icon(Items.TORCH, text("Rebellion", 0xFF6A5A), gray("The people of a town rise against whoever has it")), () -> {
			event = Event.REBELLION;
			page = Page.TOWN;
		});
		put(21, icon(Items.GOLDEN_HELMET, text("Coup", 0xFFC46A), gray("Somebody new takes over a faction."), gray("Treaties are off, old friends and old enemies forgotten")), () -> {
			event = Event.COUP;
			page = Page.WHO;
		});
		put(23, icon(Items.WHITE_BANNER, text("A town changes sides", 0x9AD0FF), gray("Without a shot")), () -> {
			event = Event.SWITCH;
			page = Page.TOWN;
		});
		put(25, icon(Items.WHITE_WOOL, text("Surrender", 0xE8E0D0), gray("One faction gives up to another")), () -> {
			event = Event.SURRENDER;
			page = Page.WHO;
		});
		Rebellion now = Rebellion.all().stream().min(java.util.Comparator.comparingDouble(r -> r.site.distance(admin.getX(), admin.getZ()))).orElse(null);
		if (now != null) {
			put(38, icon(Items.LIME_DYE, text("The rebels win", 0x8FE07A), wrap(now.describe())), () -> RebellionCommand.end(admin.getCommandSource(), Rebellion.End.WON));
			put(40, icon(Items.GRAY_DYE, text("Call it off", 0xD8D0C0), wrap(now.describe())), () -> RebellionCommand.end(admin.getCommandSource(), Rebellion.End.OFF));
			put(42, icon(Items.RED_DYE, text("They are put down", 0xFF6A5A), wrap(now.describe())), () -> RebellionCommand.end(admin.getCommandSource(), Rebellion.End.LOST));
		}
		back(Page.HOME);
	}

	private void towns() {
		War war = War.get();
		List<WarMap.Site> l = RebellionCommand.close(admin.getCommandSource(), 44);
		for (int i = 0; i < l.size(); i++) {
			WarMap.Site s = l.get(i);
			Faction o = war.owner(s);
			boolean gone = war.town(s).overrun;
			put(i, icon(gone ? Items.COBWEB : look(o), text(s.name(), RelationsCommand.readable(War.color(o))), gray(s.size().title + ", " + (gone ? "taken by the monsters" : War.title(o))), gray(Math.round(s.distance(admin.getX(), admin.getZ())) + " blocks from here")), gone ? null : () -> {
				town = s;
				page = Page.TO;
			});
		}
		back(Page.EVENTS);
	}

	private void whom() {
		pick(event == Event.COUP ? "Who gets somebody new?" : "Who gives up?", null, f -> {
			if (event == Event.COUP) {
				String no = Events.noCoup(War.get(), f);
				finish(no != null ? no : Events.coup(War.get(), f, by()), no == null);
			} else {
				faction = f;
				page = Page.TO;
			}
		}, Page.EVENTS);
	}

	/** The last question: whose town it is going to be. */
	private void winner() {
		War war = War.get();
		if (event == Event.SURRENDER) {
			pick("To whom do they surrender?", faction, f -> {
				String no = Events.noSurrender(war, faction, f);
				finish(no != null ? no : Events.surrender(war, faction, f, everything, by()), no == null);
			}, Page.WHO);
			put(49, icon(everything ? Items.TNT : Items.WHITE_WOOL, text(everything ? "They give up everything" : "They give up half", everything ? 0xFF6A5A : 0xE8E0D0), everything ? gray("Every town, the capital, too. It is the end of them,") : gray("The towns nearest to the other side, never the capital,"), everything ? gray("and it counts for how the war ends") : gray("and there is a truce afterwards")), () -> everything = !everything);
			return;
		}
		if (event == Event.SWITCH) {
			pick("Who gets " + town.name() + "?", war.owner(town), f -> {
				String no = Events.noSwitch(war, town, f);
				finish(no != null ? no : Events.change(war, town, f, by()), no == null);
			}, Page.TOWN);
			return;
		}
		pick("Who is behind it in " + town.name() + "?", war.owner(town), f -> {
			int ok = RebellionCommand.start(admin.getCommandSource(), town, f.id, new Rebellion.Plan(strength, spreads, 0));
			if (ok > 0) page = null;
		}, Page.TOWN);
		put(48, icon(Items.IRON_SWORD, text("How many: " + strength.title, 0xFFC46A), gray("Small, normal, strong, huge. Click to change it")), () -> strength = Rebellion.Strength.values()[(strength.ordinal() + 1) % 4]);
		put(50, icon(spreads ? Items.FIRE_CHARGE : Items.GRAY_DYE, text(spreads ? "It can spread" : "It stays here", spreads ? 0xFF9A5A : 0xD8D0C0), gray("When they win, towns nearby can rise, too")), () -> spreads = !spreads);
	}

	/** Somebody who makes something happen wants to see it. */
	private void finish(String said, boolean ok) {
		if (ok) {
			told(said);
			page = null;
		} else admin.sendMessage(Text.literal(said).formatted(Formatting.RED), false);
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

	/** Lines that fit beside the mouse. */
	private static Text[] wrap(String s) {
		List<Text> l = new ArrayList<>();
		StringBuilder b = new StringBuilder();
		for (String w : s.split(" ")) {
			if (b.length() > 0 && b.length() + w.length() > 42) {
				l.add(gray(b.toString()));
				b.setLength(0);
			}
			b.append(b.length() > 0 ? " " : "").append(w);
		}
		l.add(gray(b.toString()));
		return l.toArray(Text[]::new);
	}

	private void put(int slot, ItemStack s, Runnable go) {
		shown.setStack(slot, s);
		if (go != null) buttons.put(slot, go);
	}

	private void told(Who p, Faction f) {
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
			Runnable go = type == SlotActionType.QUICK_MOVE && shifted.containsKey(slot) ? shifted.get(slot) : type == SlotActionType.PICKUP || type == SlotActionType.QUICK_MOVE ? buttons.get(slot) : null;
			if (go != null && War.get() != null) {
				go.run();
				admin.getEntityWorld().playSound(null, admin.getX(), admin.getY(), admin.getZ(), SoundEvents.UI_BUTTON_CLICK.value(), SoundCategory.MASTER, 0.25F, 1F);
				if (page == null) {
					admin.closeHandledScreen();
					return;
				}
				draw();
			}
		} else admin.closeHandledScreen(); // no longer an admin
		sendContentUpdates();
		syncState(); // whatever the other side thinks it picked up, it did not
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
