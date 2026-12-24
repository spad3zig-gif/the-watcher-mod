package com.doctornowhere.campaign;

import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Base64;

/** A list of soldiers without an object for each of them. In the file it is one short string. */
@JsonAdapter(Roster.Json.class)
public final class Roster {
	private long[] men = new long[10];
	private int n;

	public int size() {
		return n;
	}

	public long get(int i) {
		return men[i];
	}

	public void set(int i, long t) {
		men[i] = t;
	}

	public void add(long t) {
		if (n == men.length) men = Arrays.copyOf(men, n + n / 2 + 4);
		men[n++] = t;
	}

	/** The last one takes the place of whoever leaves. */
	public long remove(int i) {
		long t = men[i];
		men[i] = men[--n];
		return t;
	}

	public int find(int id) {
		for (int i = 0; i < n; i++) if (Trooper.id(men[i]) == id) return i;
		return -1;
	}

	public int fit() {
		int k = 0;
		for (int i = 0; i < n; i++) if (Trooper.wound(men[i]) == 0) k++;
		return k;
	}

	static final class Json extends TypeAdapter<Roster> {
		@Override
		public void write(JsonWriter out, Roster r) throws IOException {
			ByteBuffer b = ByteBuffer.allocate(r.n * 8);
			for (int i = 0; i < r.n; i++) b.putLong(r.men[i]);
			out.value(Base64.getEncoder().encodeToString(b.array()));
		}

		@Override
		public Roster read(JsonReader in) throws IOException {
			Roster r = new Roster();
			try {
				ByteBuffer b = ByteBuffer.wrap(Base64.getDecoder().decode(in.nextString()));
				while (b.remaining() >= 8) r.add(b.getLong());
			} catch (IllegalArgumentException e) {
				return r; // unreadable: an empty squad is better than no campaign
			}
			return r;
		}
	}
}
