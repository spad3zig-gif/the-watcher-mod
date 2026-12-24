package com.doctornowhere.survival;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.Talk;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarSave;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Looking yourself over, or a friend who is standing next to you, and doing something about it. The screen shows what is
 * sent from here and asks for things by command; what is really wrong and what is really in the bag is decided here.
 */
public final class Checkup {
	private static final double REACH = 5;

	/** Something being put on somebody. */
	private record Job(UUID who, String kind, int end, int length, Vec3d at) {}

	/** Who has the screen open, and what they were last sent. */
	private static final Map<UUID, String> OPEN = new HashMap<>();
	private static final Map<UUID, Job> JOBS = new HashMap<>();

	private Checkup() {}

	public static void open(ServerPlayerEntity p) {
		if (War.get() == null) return;
		OPEN.put(p.getUuid(), "");
		send(p, true);
	}

	public static void close(ServerPlayerEntity p) {
		OPEN.remove(p.getUuid());
	}

	public static void forget(ServerPlayerEntity p) {
		OPEN.remove(p.getUuid());
		JOBS.remove(p.getUuid());
	}

	public static void clear() {
		OPEN.clear();
		JOBS.clear();
	}

	/** Both hands are on the bandage. */
	public static boolean busy(ServerPlayerEntity p) {
		return JOBS.containsKey(p.getUuid());
	}

	static void second(ServerPlayerEntity p) {
		if (OPEN.containsKey(p.getUuid())) send(p, false);
	}

	private static Item item(String kind) {
		return switch (kind) {
			case "bandage" -> ModItems.BANDAGE;
			case "splint" -> ModItems.SPLINT;
			case "painkillers" -> ModItems.PAINKILLERS;
			case "pliers" -> ModItems.PLIERS;
			default -> null;
		};
	}

	private static int has(ServerPlayerEntity p, String kind) {
		return p.isCreative() ? 64 : p.getInventory().count(item(kind));
	}

	private static boolean reaches(ServerPlayerEntity p, ServerPlayerEntity o) {
		return o == p || o != null && o.isAlive() && !o.isSpectator() && o.getEntityWorld() == p.getEntityWorld() && o.squaredDistanceTo(p) < REACH * REACH;
	}

	private static void send(ServerPlayerEntity p, boolean open) {
		StringBuilder s = new StringBuilder("{\"open\":").append(open);
		Job j = JOBS.get(p.getUuid());
		int left = j == null ? 0 : Math.max(0, j.end - p.getEntityWorld().getServer().getTicks());
		s.append(",\"on\":").append(DnConfig.get().survival.injuries).append(",\"left\":").append(left).append(",\"length\":").append(j == null ? 1 : j.length).append(",\"doing\":").append(Talk.quote(j == null ? "" : j.kind));
		for (String k : new String[]{"bandage", "splint", "painkillers", "pliers"}) s.append(",\"").append(k).append("\":").append(has(p, k));
		s.append(",\"people\":[");
		one(s, p, true);
		int n = 1;
		for (ServerPlayerEntity o : Mc.world(p).getPlayers()) if (o != p && n < 5 && reaches(p, o)) {
			s.append(',');
			one(s, o, false);
			n++;
		}
		String all = s.append("]}").toString();
		if (open || !all.equals(OPEN.get(p.getUuid()))) {
			OPEN.put(p.getUuid(), all);
			Net.data(p, "check", all);
		}
	}

	private static void one(StringBuilder s, ServerPlayerEntity o, boolean me) {
		WarSave.Person w = War.get().person(o);
		s.append(String.format(Locale.ROOT, "{\"id\":%d,\"name\":%s,\"me\":%b,\"health\":%d,\"max\":%d,\"sanity\":%d,\"bleeding\":%b,\"wound\":%b,\"leg\":%b,\"splintLeg\":%b,\"arm\":%b,\"splintArm\":%b,\"ribs\":%b,\"bullets\":%d,\"concussion\":%d,\"numb\":%d,\"marks\":%d,\"down\":%b}",
				o.getId(), Talk.quote(o.getGameProfile().name()), me, (int) Math.ceil(o.getHealth()), (int) o.getMaxHealth(), (int) w.sanity, w.bleeding, w.deepWound, w.brokenLeg, w.splintLeg, w.brokenArm, w.splintArm, w.ribs, w.bullets, w.concussion / 20, w.painkillers / 20, w.marks.size(), Survival.isDown(o)));
	}

	private static void tell(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s), true);
	}

	/** @param line what to use, and the id of whoever it is for */
	public static boolean treat(ServerPlayerEntity p, String line) {
		String[] a = line.trim().split(" ");
		if (War.get() == null || a.length == 0 || item(a[0]) == null || busy(p)) return false;
		String kind = a[0];
		ServerPlayerEntity o = p;
		if (a.length > 1) try {
			o = p.getEntityWorld().getEntityById(Integer.parseInt(a[1])) instanceof ServerPlayerEntity e ? e : null;
		} catch (NumberFormatException e) {
			return false;
		}
		if (o == null || !reaches(p, o)) {
			tell(p, "They are too far away.");
			return false;
		}
		if (Survival.handsBusy(p) || Injuries.inSurgery(p)) {
			tell(p, "You cannot do that right now.");
			return false;
		}
		if (has(p, kind) <= 0) {
			tell(p, "You do not have any left.");
			return false;
		}
		if (kind.equals("pliers")) {
			close(p);
			return Injuries.pliers(p, o);
		}
		if (!Injuries.wants(o, kind)) {
			tell(p, o == p ? "You do not need that." : "They do not need that.");
			return false;
		}
		int length = kind.equals("splint") ? 60 : kind.equals("bandage") ? 36 : 28; // as long as doing it by hand
		length = com.doctornowhere.mission.Skills.treat(p, length);
		Job j = new Job(o.getUuid(), kind, p.getEntityWorld().getServer().getTicks() + length, length, Mc.pos(p));
		JOBS.put(p.getUuid(), j);
		p.stopUsingItem();
		Mc.world(p).playSound(null, p.getX(), p.getY(), p.getZ(), net.minecraft.sound.SoundEvents.ITEM_ARMOR_EQUIP_LEATHER.value(), net.minecraft.sound.SoundCategory.PLAYERS, 0.8F, 0.8F);
		if (OPEN.containsKey(p.getUuid())) send(p, false);
		Roads.later(length, () -> finish(p, j));
		return true;
	}

	private static void finish(ServerPlayerEntity p, Job j) {
		if (JOBS.get(p.getUuid()) != j) return;
		JOBS.remove(p.getUuid());
		ServerPlayerEntity o = p.getEntityWorld().getServer().getPlayerManager().getPlayer(j.who);
		if (!p.isAlive() || Survival.isDown(p) || !reaches(p, o) || Mc.pos(p).squaredDistanceTo(j.at) > 2.2 * 2.2) {
			if (p.isAlive()) tell(p, "You stopped before it was done.");
		} else if (has(p, j.kind) > 0 && Injuries.wants(o, j.kind) && Injuries.treat(p, o, j.kind)) {
			if (!p.isCreative()) for (int i = 0; i < p.getInventory().size(); i++) {
				ItemStack s = p.getInventory().getStack(i);
				if (!s.isOf(item(j.kind))) continue;
				s.decrement(1);
				break;
			}
			if (o != p) {
				tell(p, "Done. " + o.getGameProfile().name() + " will feel that.");
				o.sendMessage(Text.literal(p.getGameProfile().name() + (j.kind.equals("bandage") ? " bandaged you." : j.kind.equals("splint") ? " splinted you." : " gave you something for the pain.")), true);
			}
		}
		if (OPEN.containsKey(p.getUuid())) send(p, false);
	}
}
