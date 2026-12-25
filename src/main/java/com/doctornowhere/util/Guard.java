package com.doctornowhere.util;

import com.doctornowhere.DoctorNowhereMod;

import java.util.HashMap;
import java.util.Map;

/** A scare that goes wrong is skipped and written to the log. It must never take somebody's world down with it. */
public final class Guard {
	private static final Map<String, Long> LAST = new HashMap<>();

	private Guard() {}

	/** Everything that went wrong since the game started. */
	public static java.util.Set<String> failed() {
		return java.util.Set.copyOf(LAST.keySet());
	}

	/** @return false if it failed */
	public static boolean run(String what, Runnable r) {
		try {
			r.run();
			return true;
		} catch (RuntimeException e) {
			long now = System.currentTimeMillis();
			Long last = LAST.get(what);
			if (last == null || now - last > 60_000) { // not every tick
				LAST.put(what, now);
				DoctorNowhereMod.LOGGER.error("The {} failed and was skipped", what, e);
			}
			return false;
		}
	}
}
