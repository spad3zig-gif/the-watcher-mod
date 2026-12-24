package com.watcherbattles;

import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Ballistics;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.War;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Soldiers against the things outside. They shoot at whatever they can see of them, it hits back, and now and then they win. */
public final class Hunters {
	/** What a monster takes from an army, for every point The Watcher would have it take. */
	private static final float HARDER = 2.5F;
	/** The ones that have been shot at, and how long until each of them may strike again. */
	private static final Map<WatcherEntity, Integer> HUNTED = new HashMap<>();
	/** Since the game was started. For the tests. */
	public static int kills;

	private Hunters() {}

	static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, source, amount) -> {
			if (e instanceof WatcherEntity m && BattlesMod.settings().soldiersHuntMonsters && (source.getAttacker() instanceof SoldierEntity || source.getAttacker() instanceof VehicleEntity)) {
				HUNTED.putIfAbsent(m, 0);
				m.setHealth(Math.max(amount + 1, m.getHealth() - amount * (HARDER - 1))); // the shot itself does the rest
			}
			return true;
		});
	}

	/** One that everybody can see. The others are only in somebody's head. */
	public static boolean real(WatcherEntity m) {
		if (!m.isAlive() || m.isVanishing() || m.isPeering() || !(m.getEntityWorld() instanceof ServerWorld w)) return false;
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(m) < 96 * 96 && !m.canBeSpectated(p)) return false;
		return true;
	}

	static void clear() {
		HUNTED.clear();
	}

	static void tick(MinecraftServer server) {
		if (HUNTED.isEmpty() || server.getTicks() % 5 != 0) return;
		for (Iterator<Map.Entry<WatcherEntity, Integer>> it = HUNTED.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			WatcherEntity m = e.getKey();
			if (m.isVanishing() || m.isRemoved() || !m.isAlive() || !(m.getEntityWorld() instanceof ServerWorld w)) {
				it.remove();
				continue;
			}
			if (m.isHunting()) continue; // The Watcher sees to it while it hunts
			if (e.getValue() > 0) {
				e.setValue(e.getValue() - 1);
				continue;
			}
			for (LivingEntity l : War.combatants(w)) if (l instanceof SoldierEntity s && s.isAlive() && s.faction() != Faction.FORSAKEN && s.squaredDistanceTo(m) < 7) {
				Ballistics.maul(w, s, m, 22);
				e.setValue(3);
				break;
			}
		}
	}

	public static void killed(ServerWorld w, WatcherEntity m, Entity by) {
		Faction f = by instanceof SoldierEntity s ? s.faction() : by instanceof VehicleEntity v ? v.faction() : null;
		if (f == null) return;
		kills++;
		HUNTED.remove(m);
		var at = Mc.pos(m);
		for (ServerPlayerEntity p : w.getPlayers()) if (p.squaredDistanceTo(m) < 90 * 90) p.sendMessage(Text.literal(War.title(f) + " killed it.").formatted(Formatting.GOLD), false);
		m.dropStack(w, new ItemStack(ModItems.NEST_PIECE));
		int n = 0;
		for (LivingEntity l : War.combatants(w)) if (n < 2 && l instanceof SoldierEntity s && s.isAlive() && s.faction() == f && s.squaredDistanceTo(at) < 40 * 40 && s.stance() != SoldierEntity.DOWN) Roads.later(20 + 70 * n++, () -> {
			if (s.isAlive()) s.say("win", 1.7F);
		});
	}
}
