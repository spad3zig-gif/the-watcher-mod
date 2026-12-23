package com.doctornowhere.survival;

import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorContext;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.UseItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.WarSave;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

/** What a mind makes up when nobody has spoken to it for a while. Always strangers, never anybody you know. */
final class Illness {
	private Illness() {}

	static void trouble(ServerPlayerEntity p, WarSave.Person w) {
		if (w.sanity >= 75) return;
		Random r = p.getRandom();
		HorrorContext x = new HorrorContext(HorrorDirector.get(), p, HorrorDirector.get().data(p));
		int rare = w.sanity < 25 ? 22 : w.sanity < 50 ? 45 : 90;
		if (r.nextInt(rare) != 0) return;
		boolean seesTrue = UseItems.Camcorder.on(p);
		Vec3d behind = Mc.around(p, 180 + r.nextInt(80) - 40, 5 + r.nextInt(6)).add(0, 1, 0);
		int k = r.nextInt(w.sanity < 25 ? 8 : w.sanity < 50 ? 6 : 3);
		switch (k) {
			case 0 -> Net.sound(p, "whisper", behind, 0.8F, 1F);
			case 1 -> Net.effect(p, "figure", 26);
			case 2 -> Net.sound(p, "breath", behind, 0.7F, 0.9F);
			case 3 -> { // steps that keep time with yours
				for (int i = 0; i < 5; i++) {
					Vec3d at = behind.lerp(Mc.pos(p), i * 0.12);
					x.later(i * 7 + 1, () -> Net.sound(p, "step", at, 1F, 0.9F));
				}
			}
			case 4 -> { // pain with nothing behind it
				Net.sound(p, "minecraft:entity.player.hurt", p.getEyePos(), 1F, 1F);
				Net.effect(p, "blood", 60);
				Net.effect(p, "shake", 6);
			}
			case 5 -> Net.sound(p, r.nextBoolean() ? "minecraft:entity.cow.ambient" : "minecraft:entity.villager.ambient", behind, 1F, 0.45F);
			default -> {
				if (seesTrue) return;
				Creature[] c = {Creature.THE_TENANT, Creature.PALE_WITNESS, Creature.THE_REMNANT};
				WatcherEntity m = x.spawn(c[r.nextInt(c.length)], 9, 20, r.nextInt(360), 30, w.sanity <= 0 ? WatcherEntity.Mode.HUNT : WatcherEntity.Mode.GLIMPSE, w.sanity <= 0 ? 40 : 12, false);
				if (m != null && !Mc.world(p).getEntitiesByClass(WolfEntity.class, p.getBoundingBox().expand(14), d -> d.isOwner(p)).isEmpty()) m.addCommandTag("imagined");
			}
		}
	}
}
