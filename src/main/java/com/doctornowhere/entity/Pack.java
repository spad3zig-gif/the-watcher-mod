package com.doctornowhere.entity;

import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.util.Mc;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;

/** Several that hunt together: one lets itself be seen and heard, two go round the sides, and the last one is already where you are running to. */
public final class Pack {
	private final List<WatcherEntity> all = new ArrayList<>();
	private final List<WatcherEntity> striking = new ArrayList<>();
	/** Nobody holds back any more. */
	boolean loose;
	private double front = Double.NaN;

	public void add(WatcherEntity m) {
		if (m.instinct() == null) return;
		all.add(m);
		m.instinct().pack = this;
	}

	public int alive() {
		all.removeIf(m -> m.isRemoved() || !m.isAlive() || m.instinct() == null || m.instinct().leavingNow());
		return all.size();
	}

	public List<WatcherEntity> members() {
		alive();
		return List.copyOf(all);
	}

	int role(WatcherEntity m) {
		return Math.max(0, all.indexOf(m));
	}

	/** What one of them knows, all of them know. */
	void onto(LivingEntity prey, Vec3d last) {
		if (last != null) for (WatcherEntity m : all) if (m.instinct() != null && (m.instinct().prey() != prey || m.instinct().awareness() < 65) && !m.instinct().leavingNow()) m.instinct().onto(prey, 70, 2);
	}

	Vec3d place(WatcherEntity m, LivingEntity prey) {
		int i = role(m), n = Math.max(1, all.size());
		if (Double.isNaN(front)) front = Math.atan2(all.get(0).getZ() - prey.getZ(), all.get(0).getX() - prey.getX());
		double off = i == 0 ? 0 : i == 3 ? Math.PI : (i % 2 == 1 ? 1 : -1) * (n == 2 ? 2.6 : 1.9), r = i == 0 ? 17 : i == 3 ? 20 : 12;
		return Mc.pos(prey).add(Math.cos(front + off) * r, 0, Math.sin(front + off) * r);
	}

	/** Where to go next to get there: round the outside, not past the one they are after. */
	Vec3d way(WatcherEntity m, LivingEntity prey) {
		Vec3d at = place(m, prey);
		double now = Math.atan2(m.getZ() - prey.getZ(), m.getX() - prey.getX()), then = Math.atan2(at.z - prey.getZ(), at.x - prey.getX()), left = Math.IEEEremainder(then - now, Math.PI * 2);
		if (Math.abs(left) < 0.75) return at;
		double a = now + Math.signum(left) * 0.75, r = 19;
		return Mc.pos(prey).add(Math.cos(a) * r, 0, Math.sin(a) * r);
	}

	boolean ready() {
		for (WatcherEntity m : all) {
			LivingEntity p = m.instinct().prey();
			if (p == null || Math.sqrt(m.squaredDistanceTo(place(m, p))) > 5.5) return false;
		}
		return true;
	}

	/** Two at a time. The others wait for a gap. */
	boolean may(WatcherEntity m) {
		striking.removeIf(s -> s.isRemoved() || !s.isAlive() || s.instinct() == null || s.instinct().state() != Instinct.State.WINDUP && s.instinct().state() != Instinct.State.STRIKE);
		return striking.contains(m) || striking.size() < 2;
	}

	void strikes(WatcherEntity m) {
		striking.add(m);
	}

	void struck(WatcherEntity m) {
		striking.remove(m);
	}

	void answer(WatcherEntity caller) {
		int k = 0;
		for (WatcherEntity m : all) if (m != caller) HorrorDirector.get().later(m.targetId() == null ? m.getUuid() : m.targetId(), 24 + 14 * k++, () -> {
			if (m.isAlive() && !m.isRemoved()) m.noise(m.creature.sound, 1.2F, 1.05F, 70);
		});
	}

	void died(WatcherEntity m) {
		loose = true;
		for (WatcherEntity o : List.copyOf(all)) if (o != m && o.instinct() != null) o.instinct().lost(m);
		all.remove(m);
	}

	void leaves(WatcherEntity m) {
		all.remove(m);
	}
}
