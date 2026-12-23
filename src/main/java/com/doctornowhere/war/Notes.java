package com.doctornowhere.war;

import com.doctornowhere.entity.Voices;
import com.doctornowhere.item.Attach;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.google.gson.JsonObject;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Forty pieces of the truth, spread over every side. Nobody explains it. The first twelve are tapes. */
public final class Notes {
	private static final String[] TAPES = {"one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve"};
	private static final String[][] PAPERS = {
			{"Shift log, Shaft Thirteen", "Day 1: warm stone at four hundred feet.\nDay 2: warmer.\nDay 3: Pell put his ear to it and would not take it away.\nDay 4: Pell says it counts."},
			{"From a child's exercise book", "My town is on a hill. The hill breathes when Mum is asleep. I told Teacher. Teacher said hills do not breathe. Then she put her hand on the floor and went home."},
			{"Order 0", "TO ALL FIFTEEN COMMANDS. Begin.\n\nThere is no signature. The ink is not ink."},
			{"Vesper memo", "Please stop referring to the sample as 'he'. Please stop saying goodnight to it. It has started to say it first."},
			{"Lamp count, winter", "411\n411\n411\n412\n412\n\nWe did not hang it. It is the brightest one."},
			{"Letter, unsent", "Dear Anna, the Division is well. We have not been relieved. I asked the radio when and it said your name."},
			{"Ledger of the Salt Republic", "Sold: 40 rifles to the Crown. Sold: 40 rifles to those fighting the Crown. Sold: one mirror to a man with no reflection. He paid with a tooth. The tooth is still growing."},
			{"Court record", "The King was asked whether he was dead. The King did not say no."},
			{"Route card, Pale Road", "Left at the burned mill. Right at the lake. Left where the road looks at you. We have never needed to steer that last one."},
			{"Collector intake form", "NAME: withheld\nREASON: none given\nDESTINATION: down\nRETURNED: see other form\n\nThere is no other form."},
			{"Found in a coat", "They do not hate us. I think that is the worst part. They step around the ones who are asleep."},
			{"Orchard diary", "Planted Henry under row nine. Best apples in years. In August the tree had his hands."},
			{"Ranger's notch book", "Six new trees by the creek. All facing the camp. Trees do not have a front. These do."},
			{"Glass Eye file, yours", "Subject will read this standing up. Subject will look behind them now. Subject will tell nobody."},
			{"Hymn, Forsaken", "It was here before the hill,\nit was here before the stone,\nwe have only kept it still,\nwe have never been alone."},
			{"Ship's log, Meridian", "Calm. No wind. All ships moving. All ships moving toward the same place. Nobody at any wheel."},
			{"Recipe card", "Take what is offered. Say their name. Salt. Do not use anything that has been near a nest. It keeps moving, and then you do."},
			{"Map, scribbled", "Every nest marked with a dot. Somebody has joined them up. It is a hand. We live in the palm."},
			{"Marriage banns", "To be joined: Thomas Wells, soldier, and Ruth Avery, teacher. Crossed out. Under it: 'joined'."},
			{"Radio operator's pad", "The empty channel is not empty. If you slow it down it is breathing. If you slow it down more it is somebody reading our names in order."},
			{"Telegram", "DO NOT WIN STOP IT FEEDS EITHER WAY STOP"},
			{"Doctor Ash, last page", "I asked what it wanted. It showed me the war, all of it, from above, and I understood that it was only fidgeting."},
			{"Scratched on a cell wall", "third night third night third night\nit is not a pit it is a mouth it is not a mouth it is an ear"},
			{"School photograph", "On the back: all present. There are twenty-two children on the register. There are twenty-three in the picture."},
			{"Engineer's report", "The tunnels were found, not dug. We only widened them. They are the right size for something lying down."},
			{"Prayer, Hollow Crown", "Let him not stand up. Let him not stand up. Let him not stand up."},
			{"Newspaper, first day of the war", "FIFTEEN NATIONS DEFEND THEMSELVES. In smaller print: nobody could say from whom."},
			{"Your own handwriting", "You have been here before. You found all of these. You put them back so you would have something to do."}};

	public static final int COUNT = TAPES.length + PAPERS.length;

	private Notes() {}

	public static ItemStack item(int n) {
		boolean tape = n < TAPES.length;
		ItemStack s = new ItemStack(tape ? ModItems.TAPE : ModItems.NOTE);
		Attach.put(s, "n", n + 1);
		s.set(DataComponentTypes.CUSTOM_NAME, Text.literal(tape ? "Tape " + TAPES[n] : PAPERS[n - TAPES.length][0]).styled(x -> x.withItalic(false)));
		return s;
	}

	public static void read(ServerPlayerEntity p, ItemStack s) {
		if (Attach.text(s, "kind").equals("plans")) {
			p.sendMessage(Text.literal("Troops, times and gates. An official on the other side would pay for this.").formatted(Formatting.GRAY), true);
			return;
		}
		if (Attach.text(s, "kind").equals("ruin")) {
			Ruins.Kind k = Ruins.Kind.values()[Math.floorMod(Attach.number(s, "n"), Ruins.Kind.values().length)];
			JsonObject o = new JsonObject();
			o.addProperty("title", k.noteTitle);
			o.addProperty("text", k.note);
			Net.data(p, "note", o.toString());
			return;
		}
		int n = Attach.number(s, "n") - 1;
		if (n < 0 || n >= COUNT) {
			p.sendMessage(Text.literal("Blank.").formatted(Formatting.GRAY), true);
			return;
		}
		War war = War.get();
		int have = 0;
		if (war != null) {
			var w = war.person(p);
			boolean fresh = w.notes.add(n);
			have = w.notes.size();
			if (fresh && have == COUNT) {
				p.sendMessage(Text.literal("The mark on your map is gone. It is not on the map any more.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
				w.markDistance = 0;
			}
		}
		JsonObject o = new JsonObject();
		if (n < TAPES.length) {
			o.addProperty("title", "Tape " + TAPES[n]);
			o.addProperty("text", "(playing)");
			Voices.play(p, "tape." + TAPES[n], p.getEyePos(), 1F);
		} else {
			o.addProperty("title", PAPERS[n - TAPES.length][0]);
			o.addProperty("text", PAPERS[n - TAPES.length][1]);
		}
		o.addProperty("have", have);
		o.addProperty("all", COUNT);
		Net.data(p, "note", o.toString());
	}
}
