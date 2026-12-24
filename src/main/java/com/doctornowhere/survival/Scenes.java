package com.doctornowhere.survival;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.network.Net;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.server.network.ServerPlayerEntity;

/** Short films made of the world itself: a path for the camera, a few words, and nobody can hurt you until it is over. */
public final class Scenes {
	/** Builds the message one scene is made of. */
	public static final class Film {
		private final JsonArray keys = new JsonArray(), words = new JsonArray(), sounds = new JsonArray();
		private int end;

		/** The camera is here, looking there, at this tick. */
		public Film at(int tick, double x, double y, double z, double lx, double ly, double lz) {
			double dx = lx - x, dy = ly - y, dz = lz - z;
			JsonArray k = new JsonArray();
			k.add(tick);
			k.add(x);
			k.add(y);
			k.add(z);
			k.add(Math.toDegrees(Math.atan2(dz, dx)) - 90);
			k.add(-Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
			keys.add(k);
			end = Math.max(end, tick);
			return this;
		}

		public Film say(int from, int to, String big, String small) {
			JsonArray k = new JsonArray();
			k.add(from);
			k.add(to);
			k.add(big);
			k.add(small);
			words.add(k);
			end = Math.max(end, to);
			return this;
		}

		public Film sound(int tick, String id) {
			JsonArray k = new JsonArray();
			k.add(tick);
			k.add(id);
			sounds.add(k);
			return this;
		}

		public void play(ServerPlayerEntity p) {
			if (!DnConfig.get().survival.cutscenes) return;
			JsonObject o = new JsonObject();
			o.addProperty("length", end);
			o.add("keys", keys);
			o.add("words", words);
			o.add("sounds", sounds);
			Survival.safeFor(p, end + 20);
			Net.data(p, "scene", o.toString());
		}
	}

	private Scenes() {}

	/** A place for the camera near somebody, pulled in when there is a wall in the way. */
	private static net.minecraft.util.math.Vec3d by(ServerPlayerEntity p, double dx, double dy, double dz) {
		net.minecraft.util.math.Vec3d eye = p.getEyePos(), want = new net.minecraft.util.math.Vec3d(p.getX() + dx, p.getY() + dy, p.getZ() + dz);
		var hit = p.getEntityWorld().raycast(new net.minecraft.world.RaycastContext(eye, want, net.minecraft.world.RaycastContext.ShapeType.VISUAL, net.minecraft.world.RaycastContext.FluidHandling.NONE, p));
		if (hit.getType() == net.minecraft.util.hit.HitResult.Type.MISS) return want;
		net.minecraft.util.math.Vec3d d = hit.getPos().subtract(eye);
		return eye.add(d.multiply(Math.max(0.1, 1 - 0.45 / Math.max(0.5, d.length()))));
	}

	/** Only words, over whatever is happening. */
	public static void text(ServerPlayerEntity p, String big, String small, int ticks) {
		text(p, big, small, ticks, 0xA89E90);
	}

	public static void text(ServerPlayerEntity p, String big, String small, int ticks, int color) {
		JsonObject o = new JsonObject();
		o.addProperty("color", color & 0xFFFFFF);
		o.addProperty("big", big);
		o.addProperty("small", small);
		o.addProperty("ticks", ticks);
		Net.data(p, "words", o.toString());
	}

	/** A slow turn round a big city, seen for the first time. */
	public static void bigCity(ServerPlayerEntity p, WarMap.Site s, int y) {
		double a = Math.atan2(p.getZ() - s.z(), p.getX() - s.x()), r = s.size().radius + 8;
		Film f = new Film();
		for (int i = 0; i <= 5; i++) {
			double b = a + i * 0.16;
			f.at(i * 38, s.x() + Math.cos(b) * (r - i * 4), y + 16 + i * 4, s.z() + Math.sin(b) * (r - i * 4), s.x(), y + 12, s.z());
		}
		f.say(24, 180, s.name(), War.title(War.get().owner(s))).sound(4, "drone").play(p);
	}

	public static void oath(ServerPlayerEntity p, Faction f) {
		String[] words = switch (f) {
			case COLLECTORS -> new String[]{"They take your name first.", "The number is easier to say."};
			case FORSAKEN -> new String[]{"They wash your feet.", "Something in the pit says your name correctly."};
			case FREE_CAMPS -> new String[]{"Somebody hands you a blanket and a bowl.", "Nobody makes a speech."};
			case NINTH_DIVISION -> new String[]{"You raise your right hand.", "The radio says: noted."};
			case LANTERN_GUARD -> new String[]{"They light a lamp and give it to you.", "They count again. The number is right."};
			case SALT_REPUBLIC -> new String[]{"You sign with a pen that weighs too much.", "They weigh you as well."};
			case HOLLOW_CROWN -> new String[]{"You kneel to an empty chair.", "Everybody waits. Then they clap."};
			case VESPER_INSTITUTE -> new String[]{"They take a tooth and a little blood.", "They thank the blood."};
			case IRONMOUTH_UNION -> new String[]{"They hand you a hammer and laugh when you can lift it.", "Under your boots something knocks back."};
			case DROWNED_FLEET -> new String[]{"They hold you under for as long as it takes.", "When you come up they look relieved."};
			case PALE_ROAD -> new String[]{"They show you your place on the map.", "It was already drawn in."};
			case HEARTHLESS -> new String[]{"They set a place for you.", "You eat. You do not ask."};
			case BLACK_ORCHARD -> new String[]{"They give you a seed and show you where.", "The ground is soft there."};
			case ALDER_RANGERS -> new String[]{"They cut a notch in the big tree.", "The tree bleeds a little."};
			case GLASS_EYE -> new String[]{"They show you your file.", "The last page is already typed."};
			default -> new String[]{"Nobody asks you to swear anything.", "They move over and make room."};
		};
		double x = p.getX(), y = p.getY(), z = p.getZ();
		// whichever side of the room has space for it
		double far = 0, turn = 0;
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4, d = by(p, Math.cos(a) * 4, 2.4, Math.sin(a) * 4).distanceTo(p.getEyePos());
			if (d > far) {
				far = d;
				turn = a;
			}
		}
		var one = by(p, Math.cos(turn - 0.35) * 3.8, 2.2, Math.sin(turn - 0.35) * 3.8);
		var two = by(p, Math.cos(turn) * 3.4, 2.1, Math.sin(turn) * 3.4);
		var three = by(p, Math.cos(turn + 0.35) * 4, 2.8, Math.sin(turn + 0.35) * 4);
		new Film().at(0, one.x, one.y, one.z, x, y + 1.4, z).at(110, two.x, two.y, two.z, x, y + 1.5, z).at(240, three.x, three.y, three.z, x, y + 1.3, z)
				.say(14, 110, words[0], "").say(120, 232, words[1], War.title(f)).sound(2, "oath").play(p);
	}

	public static void fallen(ServerPlayerEntity p, WarMap.Site s, Faction by, int y) {
		double a = p.getRandom().nextDouble() * 6.28, r = 30;
		new Film().at(0, s.x() + Math.cos(a) * r, y + 22, s.z() + Math.sin(a) * r, s.x(), y + 4, s.z())
				.at(110, s.x() + Math.cos(a + 0.7) * (r - 8), y + 15, s.z() + Math.sin(a + 0.7) * (r - 8), s.x(), y + 5, s.z())
				.at(220, s.x() + Math.cos(a + 1.1) * (r - 14), y + 26, s.z() + Math.sin(a + 1.1) * (r - 14), s.x(), y + 2, s.z())
				.say(20, 210, s.name() + " has fallen", War.title(by) + " raise their flag").sound(2, "drone").play(p);
	}

	public static void bells(ServerPlayerEntity p) {
		double x = p.getX(), y = p.getY(), z = p.getZ();
		new Film().at(0, x, y + 3, z + 5, x, y + 2, z).at(190, x, y + 22, z + 14, x, y + 4, z)
				.say(16, 96, "The bells are ringing", "Every side has stopped fighting").say(100, 188, "Get inside before dark", "They will walk the roads tonight").sound(4, "bells").sound(90, "bells").play(p);
	}

	public static void eye(ServerPlayerEntity p) {
		double t = (p.getEntityWorld().getTimeOfDay() % 24000 - 18000) / 24000.0 * Math.PI * 2;
		double x = p.getX(), y = p.getY() + 1.6, z = p.getZ(), dx = -Math.sin(t) * 40, dy = Math.cos(t) * 40;
		new Film().at(0, x, y, z, x + 10, y + 3, z).at(70, x, y, z, x + dx, y + Math.max(8, dy), z + 0.1).at(160, x, y + 1, z, x + dx, y + Math.max(8, dy), z + 0.1)
				.say(76, 158, "It is open", "A roof will hide you").sound(60, "eye").play(p);
	}

	public static void heart(ServerPlayerEntity p, double hx, double hy, double hz) {
		new Film().at(0, p.getX(), p.getY() + 1.7, p.getZ(), hx, hy, hz).at(90, hx + 7, hy + 4, hz + 6, hx, hy, hz).at(190, hx - 6, hy + 2, hz + 5, hx, hy, hz)
				.say(20, 180, "The heart", "It has heard you come in").sound(2, "heartbeat").sound(60, "heartbeat").sound(120, "heartbeat").play(p);
	}
}
