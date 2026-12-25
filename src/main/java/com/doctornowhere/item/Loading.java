package com.doctornowhere.item;

import com.doctornowhere.mission.Skill;
import com.doctornowhere.mission.Skills;
import com.doctornowhere.network.Net;
import com.doctornowhere.survival.Survival;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** What is in a gun, and how it gets there. The hands of whoever is doing it are drawn by his own game; the time it takes is kept here. */
public final class Loading {
	/** How a gun is loaded: a magazine, one round after the other, or a single one for every shot. */
	public enum Way { MAGAZINE, ROUNDS, SINGLE }

	private static final class Job {
		int slot, t, at, end;
		boolean loose, done, empty;
	}

	private static final Map<UUID, Job> BUSY = new HashMap<>();

	private Loading() {}

	public static void clear() {
		BUSY.clear();
	}

	/** How many shots are left in it. One that has never been fired is full. */
	public static int in(ItemStack gun) {
		if (!(gun.getItem() instanceof GunItem g)) return 0;
		var n = Attach.data(gun);
		return n.contains("in") ? Math.max(0, n.getInt("in", 0)) : g.kind.holds();
	}

	public static void set(ItemStack gun, int n) {
		Attach.put(gun, "in", n);
	}

	public static boolean busy(PlayerEntity p) {
		return BUSY.containsKey(p.getUuid());
	}

	/** Stops putting shells into a tube, because there is something to shoot at. @return whether it could be stopped */
	static boolean interrupt(ServerPlayerEntity p, GunItem.Kind k, ItemStack gun) {
		if (k.way() != Way.ROUNDS || in(gun) == 0) return false;
		stop(p);
		return true;
	}

	private static void stop(ServerPlayerEntity p) {
		if (BUSY.remove(p.getUuid()) != null) tell(p, "reload_x", 1);
	}

	/** He sees his own hands, and the others see him do it. */
	private static void tell(ServerPlayerEntity p, String what, int ticks) {
		Net.effect(p, what, ticks);
		String json = "{\"id\":" + p.getId() + ",\"t\":" + (what.equals("reload_x") ? 0 : ticks) + "}";
		for (ServerPlayerEntity o : com.doctornowhere.util.Mc.world(p).getPlayers()) if (o.squaredDistanceTo(p) < 64 * 64) Net.data(o, "loading", json);
	}

	/** Whoever stands near hears it, and in a quiet house that may be one too many. */
	static void click(ServerPlayerEntity p, String what, float volume) {
		for (ServerPlayerEntity o : com.doctornowhere.util.Mc.world(p).getPlayers()) if (o.squaredDistanceTo(p) < 18 * 18) Net.sound(o, "load_" + what, p.getEyePos().add(p.getRotationVec(1F).multiply(0.4)), volume, 0.96F + p.getRandom().nextFloat() * 0.08F);
	}

	private static boolean small(GunItem.Kind k) {
		return k == GunItem.Kind.PISTOL || k == GunItem.Kind.STUNNER;
	}

	/** What can be heard of the hands, at the moment they do it. */
	private static void noise(ServerPlayerEntity p, GunItem.Kind k, Job j) {
		int part = (int) (100F * j.t / j.end), was = (int) (100F * (j.t - 1) / j.end);
		switch (k.way()) {
			case MAGAZINE -> {
				if (was < 20 && part >= 20) click(p, small(k) ? "pistol_out" : "out", 0.55F);
				if (was < 52 && part >= 52) click(p, small(k) ? "pistol_in" : "in", 0.6F);
				if (j.loose && part > 30 && part < 50 && j.t % 5 == 0) click(p, "round", 0.4F);
				if (j.empty && was < 76 && part >= 76) click(p, small(k) ? "slide" : k == GunItem.Kind.MACHINE_GUN ? "belt" : "bolt", 0.6F);
			}
			case ROUNDS -> {
				if (was < 50 && part >= 50) click(p, k == GunItem.Kind.REPEATER || k == GunItem.Kind.STUNNER ? "round" : "shell", 0.55F);
			}
			case SINGLE -> {
				if (was < 15 && part >= 15) click(p, "break", 0.5F);
				if (was < 55 && part >= 55) click(p, k == GunItem.Kind.LONG_GLASS ? "sniper" : "in", 0.55F);
			}
		}
	}

	private static int loose(PlayerEntity p, Item what) {
		int n = 0;
		for (int i = 0; i < p.getInventory().size(); i++) if (p.getInventory().getStack(i).isOf(what)) n += p.getInventory().getStack(i).getCount();
		return n;
	}

	private static void take(PlayerEntity p, Item what, int n) {
		for (int i = 0; i < p.getInventory().size() && n > 0; i++) {
			ItemStack s = p.getInventory().getStack(i);
			if (!s.isOf(what)) continue;
			int k = Math.min(n, s.getCount());
			s.decrement(k);
			n -= k;
		}
	}

	/** The fullest magazine he has for it, or null. */
	private static ItemStack magazine(PlayerEntity p, GunItem.Kind k) {
		ItemStack best = null;
		for (int i = 0; i < p.getInventory().size(); i++) {
			ItemStack s = p.getInventory().getStack(i);
			if (s.isOf(k.magazine()) && MagazineItem.rounds(s) > 0 && (best == null || MagazineItem.rounds(s) > MagazineItem.rounds(best))) best = s;
		}
		return best;
	}

	/** @param asked by the player himself, who wants to hear why not */
	public static void begin(ServerPlayerEntity p, boolean asked) {
		ItemStack gun = p.getMainHandStack();
		if (!(gun.getItem() instanceof GunItem g) || busy(p) || !p.isAlive() || Survival.handsBusy(p)) return;
		GunItem.Kind k = g.kind;
		int have = in(gun), of = k.holds();
		if (have >= of) {
			if (asked) p.sendMessage(Text.literal(of == 1 ? "It is loaded." : "It is full.").formatted(Formatting.GRAY), true);
			return;
		}
		boolean free = p.isCreative(), loose = false;
		int n = loose(p, k.ammo());
		if (!free && k.way() == Way.MAGAZINE) {
			ItemStack m = magazine(p, k);
			if (m == null || MagazineItem.rounds(m) <= have) {
				if (n == 0) {
					if (asked || have == 0) p.sendMessage(Text.literal(m != null ? "What is in it is the fullest you have." : "No magazine, and no loose rounds.").formatted(Formatting.GRAY), true);
					return;
				}
				loose = true;
			}
		} else if (!free && n == 0) {
			if (asked || have == 0) p.sendMessage(Text.literal("Nothing left for it.").formatted(Formatting.GRAY), true);
			return;
		}
		p.clearActiveItem();
		Job j = new Job();
		j.slot = p.getInventory().getSelectedSlot();
		j.loose = loose;
		j.empty = have == 0;
		double fast = Skill.SHOOTING.less(p, 0.02) * (Attach.has(gun, "ext_mag") ? 0.72 : 1);
		int ticks = (int) Math.max(6, Math.ceil(k.reload() * fast + (loose ? 3 * Math.min(n, of - have) : 0)));
		j.end = ticks;
		j.at = k.way() == Way.MAGAZINE ? (int) (ticks * 0.56) : (int) (ticks * 0.6);
		BUSY.put(p.getUuid(), j);
		tell(p, "reload_" + (loose ? "loose" : k.way() == Way.MAGAZINE ? have == 0 ? "empty" : "magazine" : k.way() == Way.ROUNDS ? "round" : "single"), ticks);
	}

	public static void tick(MinecraftServer server) {
		if (BUSY.isEmpty()) return;
		for (var e : java.util.List.copyOf(BUSY.entrySet())) {
			ServerPlayerEntity p = server.getPlayerManager().getPlayer(e.getKey());
			Job j = e.getValue();
			ItemStack gun = p == null ? ItemStack.EMPTY : p.getMainHandStack();
			if (p == null || !p.isAlive() || p.isRemoved()) {
				BUSY.remove(e.getKey());
				continue;
			}
			if (p.getInventory().getSelectedSlot() != j.slot || !(gun.getItem() instanceof GunItem g) || Survival.handsBusy(p)) {
				stop(p);
				continue;
			}
			j.t++;
			noise(p, g.kind, j);
			if (!j.done && j.t >= j.at) {
				j.done = true;
				load(p, g.kind, gun, j.loose);
			}
			if (j.t < j.end) continue;
			BUSY.remove(e.getKey());
			if (g.kind.way() == Way.ROUNDS && in(gun) < g.kind.holds()) begin(p, false); // and the next one
		}
	}

	private static void load(ServerPlayerEntity p, GunItem.Kind k, ItemStack gun, boolean loose) {
		int have = in(gun), of = k.holds();
		boolean free = p.isCreative();
		switch (k.way()) {
			case MAGAZINE -> {
				if (free) {
					set(gun, of);
					return;
				}
				if (loose) {
					int n = Math.min(of - have, loose(p, k.ammo()));
					take(p, k.ammo(), n);
					set(gun, have + n);
					return;
				}
				ItemStack m = magazine(p, k);
				if (m == null) return;
				int fresh = MagazineItem.rounds(m), chamber = have > 0 ? 1 : 0; // the one that is already in the barrel stays there
				m.decrement(1);
				MagazineItem.give(p, MagazineItem.with(k.magazine(), have - chamber));
				set(gun, fresh + chamber);
			}
			case ROUNDS, SINGLE -> {
				if (!free) take(p, k.ammo(), 1);
				set(gun, k == GunItem.Kind.FLAMETHROWER ? of : have + 1);
			}
		}
	}
}
