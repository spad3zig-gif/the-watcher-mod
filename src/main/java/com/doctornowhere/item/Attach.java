package com.doctornowhere.item;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;

import java.util.ArrayList;
import java.util.List;

/** What has been fitted to a gun, and how dirty it is. Also the small notes other items carry on them. */
public final class Attach {
	public static final List<String> KINDS = List.of("scope", "red_dot", "ext_mag", "grip", "gun_light", "suppressor");

	private Attach() {}

	public static NbtCompound data(ItemStack s) {
		NbtComponent c = s.get(DataComponentTypes.CUSTOM_DATA);
		return c == null ? new NbtCompound() : c.copyNbt();
	}

	public static void put(ItemStack s, NbtCompound n) {
		s.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(n));
	}

	public static void put(ItemStack s, String key, String value) {
		NbtCompound n = data(s);
		n.putString(key, value);
		put(s, n);
	}

	public static void put(ItemStack s, String key, int value) {
		NbtCompound n = data(s);
		n.putInt(key, value);
		put(s, n);
	}

	public static String text(ItemStack s, String key) {
		return data(s).getString(key, "");
	}

	public static int number(ItemStack s, String key) {
		return data(s).getInt(key, 0);
	}

	public static boolean has(ItemStack s, String part) {
		return !s.isEmpty() && s.get(DataComponentTypes.CUSTOM_DATA) != null && data(s).getInt("fit_" + part, 0) == 1;
	}

	public static List<String> list(ItemStack s) {
		List<String> out = new ArrayList<>();
		for (String k : KINDS) if (has(s, k)) out.add(k);
		return out;
	}

	public static void fit(ItemStack gun, String part) {
		put(gun, "fit_" + part, 1);
	}

	public static int wear(ItemStack s) {
		return s.get(DataComponentTypes.CUSTOM_DATA) == null ? 0 : number(s, "wear");
	}

	/** One shot more. Written every tenth one, so the item is not resent all the time. */
	public static void use(ItemStack s) {
		if (java.util.concurrent.ThreadLocalRandom.current().nextInt(10) == 0) put(s, "wear", Math.min(400, wear(s) + 10));
	}
}
