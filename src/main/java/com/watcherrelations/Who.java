package com.watcherrelations;

import com.doctornowhere.war.War;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Somebody who plays here, whether they are here just now or not. */
public record Who(UUID id, String name) {
	public static Who of(ServerPlayerEntity p) {
		return new Who(p.getUuid(), p.getGameProfile().name());
	}

	public String key() {
		return id.toString();
	}

	/** @return null while they are away */
	public ServerPlayerEntity here() {
		MinecraftServer s = War.get() == null ? null : War.get().server;
		return s == null ? null : s.getPlayerManager().getPlayer(id);
	}

	/** The war only knows people who have been in this world. */
	public boolean known() {
		return War.get() != null && (here() != null || War.get().save.people.containsKey(key()));
	}

	/** Those who are here first, and then everybody else who has ever been. */
	public static List<Who> all() {
		List<Who> l = new ArrayList<>(), away = new ArrayList<>();
		War war = War.get();
		if (war == null) return l;
		for (ServerPlayerEntity p : war.server.getPlayerManager().getPlayerList()) l.add(of(p));
		for (String k : war.save.people.keySet()) {
			if (l.stream().anyMatch(w -> w.key().equals(k))) continue;
			try {
				UUID id = UUID.fromString(k);
				String n = Relations.data().names.get(k);
				if (n == null) n = war.server.getApiServices().nameToIdCache().getByUuid(id).map(e -> e.name()).orElse(null);
				if (n != null) away.add(new Who(id, n));
			} catch (IllegalArgumentException e) { // not somebody
				RelationsMod.LOGGER.debug("Not a player: {}", k);
			}
		}
		away.sort(Comparator.comparing(w -> w.name.toLowerCase(java.util.Locale.ROOT)));
		l.addAll(away);
		return l;
	}

	public static Who byName(String name) {
		for (Who w : all()) if (w.name.equalsIgnoreCase(name)) return w;
		return null;
	}
}
