package com.doctornowhere.client.world;

import com.doctornowhere.client.DoctorNowhereClient;
import com.doctornowhere.entity.VehicleEntity;
import com.doctornowhere.network.Net;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;

import java.util.HashMap;
import java.util.Map;

/** What a train sounds like follows from how far it has gone: four strokes to a turn of the wheels, and a click at every joint. */
public final class Trains {
	private static final Map<Integer, double[]> GONE = new HashMap<>();
	private static final double STROKE = 1.35, JOINT = 7.4;

	private Trains() {}

	public static void tick(MinecraftClient mc) {
		if (mc.world == null || mc.player == null) {
			GONE.clear();
			return;
		}
		if (mc.isPaused()) return;
		for (Entity e : mc.world.getEntities()) {
			if (!(e instanceof VehicleEntity v) || !v.kind().rails() || v.falling() || v.squaredDistanceTo(mc.player) > 110 * 110) continue;
			double[] g = GONE.computeIfAbsent(v.getId(), k -> new double[]{0, 0, v.getX(), v.getZ()});
			double d = Math.min(1.4, Math.hypot(v.getX() - g[2], v.getZ() - g[3]));
			g[2] = v.getX();
			g[3] = v.getZ();
			if (d < 0.004) continue;
			if (v.kind() == VehicleEntity.Kind.LOCO) {
				g[0] += d;
				if (g[0] >= STROKE) {
					g[0] %= STROKE;
					// slow and heavy when it pulls away, light and quick when it runs
					DoctorNowhereClient.play(new Net.SoundPayload("train_chuff", v.getX(), v.getY() + 2.6, v.getZ(), (float) (2.6 - Math.min(1.1, d * 1.8)), (float) (0.82 + Math.min(0.3, d * 0.5))));
				}
			}
			g[1] += d;
			if (g[1] >= JOINT) {
				g[1] %= JOINT;
				if (v.squaredDistanceTo(mc.player) < 34 * 34) DoctorNowhereClient.play(new Net.SoundPayload("train_rattle", v.getX(), v.getY() + 0.3, v.getZ(), 0.55F, (float) (0.8 + Math.min(0.6, d))));
			}
		}
		if (mc.world.getTime() % 200 == 0) GONE.keySet().removeIf(i -> mc.world.getEntityById(i) == null);
	}
}
