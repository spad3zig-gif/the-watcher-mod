package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/** Who has changed what, and how it was before, so that it can be taken back. */
public final class History {
	private static final int KEPT = 150;

	private History() {}

	static Data.Entry begin(String by) {
		Data.Entry e = new Data.Entry();
		e.by = by;
		return e;
	}

	static void pair(Data.Entry e, Who w, Faction f) {
		e.pairs.add(Relations.before(w, f));
	}

	static void person(Data.Entry e, Who w) {
		WarSave.Person p = War.get().save.person(w.id());
		Data.Belonged b = new Data.Belonged();
		b.who = w.key();
		b.faction = p.faction;
		b.joined = p.joined;
		b.deserterUntil = p.deserterUntil;
		e.people.add(b);
	}

	static void town(Data.Entry e, WarMap.Site s, Faction to) {
		Data.Town t = new Data.Town();
		t.id = s.id();
		t.was = War.get().owner(s).id;
		t.now = to.id;
		e.towns.add(t);
	}

	static void done(Data.Entry e, String text) {
		List<Data.Entry> l = Relations.data().history;
		e.at = System.currentTimeMillis();
		e.text = text;
		e.number = l.isEmpty() ? 1 : l.get(l.size() - 1).number + 1;
		l.add(e);
		while (l.size() > KEPT) l.remove(0);
		Relations.changed();
	}

	/** Something that nobody can take back. */
	static void note(String by, String text) {
		Data.Entry e = begin(by);
		e.never = true;
		done(e, text);
	}

	static Data.Entry byNumber(int n) {
		for (Data.Entry e : Relations.data().history) if (e.number == n) return e;
		return null;
	}

	/** The last thing that can still be taken back. One after the other, this goes further and further back. */
	static Data.Entry last() {
		List<Data.Entry> l = Relations.data().history;
		for (int i = l.size() - 1; i >= 0; i--) if (!l.get(i).never && !l.get(i).undone && !l.get(i).back) return l.get(i);
		return null;
	}

	/** @return what is in the way, or null when it is as it was before */
	static String undo(Data.Entry e, String by) {
		War war = War.get();
		if (e == null) return "There is nothing to take back.";
		if (e.never) return "That cannot be taken back: " + e.text;
		if (e.undone) return "That has already been taken back.";
		Data.Entry back = begin(by); // so that taking it back can be taken back
		back.back = true;
		for (Data.Pair p : e.pairs) {
			Who w = new Who(UUID.fromString(p.who), "");
			Faction f = Faction.byId(p.faction);
			if (f == null) continue;
			pair(back, w, f);
			Relations.forgetClock(p.who, p.faction);
			Relations.restore(p);
			Relations.tell(p.who, f);
		}
		for (Data.Belonged b : e.people) {
			person(back, new Who(UUID.fromString(b.who), ""));
			WarSave.Person p = war.save.person(UUID.fromString(b.who));
			p.faction = b.faction;
			p.joined = b.joined;
			p.deserterUntil = b.deserterUntil;
		}
		for (Data.Pact p : e.pacts) {
			back.pacts.add(Pacts.before(Faction.byId(p.a), Faction.byId(p.b)));
			Pacts.restore(p);
		}
		for (var l : e.leaders.entrySet()) {
			back.leaders.put(l.getKey(), Relations.data().leaders.getOrDefault(l.getKey(), ""));
			if (l.getValue().isEmpty()) Relations.data().leaders.remove(l.getKey());
			else Relations.data().leaders.put(l.getKey(), l.getValue());
		}
		int gone = 0;
		for (Data.Town t : e.towns) {
			WarMap.Site s = war.map.byId(t.id);
			if (s == null || !war.owner(s).id.equals(t.now) || war.battles.containsKey(t.id) || Rebellion.at(t.id) != null) {
				gone++; // the war has gone on since
				continue;
			}
			town(back, s, Faction.byId(t.was));
			Events.hand(war, s, Faction.byId(t.was));
		}
		e.undone = true;
		done(back, "Took back: " + e.text + (gone > 0 ? " (" + gone + " towns have changed hands since, and stay as they are)" : ""));
		return null;
	}

	/** Newest first. */
	static List<Data.Entry> newest() {
		List<Data.Entry> l = new ArrayList<>(Relations.data().history);
		java.util.Collections.reverse(l);
		return l;
	}

	static String ago(long at) {
		long s = Math.max(0, System.currentTimeMillis() - at) / 1000;
		return s < 60 ? "just now" : s < 3600 ? s / 60 + " min ago" : s < 86400 ? s / 3600 + " h ago" : s / 86400 + " days ago";
	}
}
