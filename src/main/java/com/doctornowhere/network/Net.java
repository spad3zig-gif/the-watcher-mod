package com.doctornowhere.network;

import com.doctornowhere.DoctorNowhereMod;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Vec3d;

/** Server to client only. Clients cannot send the mod anything, so they cannot trigger or fake events. */
public final class Net {
	private Net() {}

	public record SoundPayload(String sound, double x, double y, double z, float volume, float pitch) implements CustomPayload {
		public static final CustomPayload.Id<SoundPayload> ID = new CustomPayload.Id<>(DoctorNowhereMod.id("sound"));
		public static final PacketCodec<RegistryByteBuf, SoundPayload> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, SoundPayload::sound, PacketCodecs.DOUBLE, SoundPayload::x, PacketCodecs.DOUBLE, SoundPayload::y,
				PacketCodecs.DOUBLE, SoundPayload::z, PacketCodecs.FLOAT, SoundPayload::volume, PacketCodecs.FLOAT, SoundPayload::pitch, SoundPayload::new);

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId() {
			return ID;
		}
	}

	public record EffectPayload(String effect, int ticks) implements CustomPayload {
		public static final CustomPayload.Id<EffectPayload> ID = new CustomPayload.Id<>(DoctorNowhereMod.id("effect"));
		public static final PacketCodec<RegistryByteBuf, EffectPayload> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, EffectPayload::effect, PacketCodecs.VAR_INT, EffectPayload::ticks, EffectPayload::new);

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId() {
			return ID;
		}
	}

	/** Anything with a shape: a map, a conversation, a scene. The text is JSON. */
	public record DataPayload(String kind, String json) implements CustomPayload {
		public static final CustomPayload.Id<DataPayload> ID = new CustomPayload.Id<>(DoctorNowhereMod.id("data"));
		public static final PacketCodec<RegistryByteBuf, DataPayload> CODEC = PacketCodec.tuple(PacketCodecs.STRING, DataPayload::kind, PacketCodecs.string(262144), DataPayload::json, DataPayload::new);

		@Override
		public CustomPayload.Id<? extends CustomPayload> getId() {
			return ID;
		}
	}

	public static void registerPayloads() {
		PayloadTypeRegistry.playS2C().register(DataPayload.ID, DataPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(SoundPayload.ID, SoundPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(EffectPayload.ID, EffectPayload.CODEC);
	}

	/** @param sound a key from the mod's sounds.json, or a full id such as minecraft:block.chest.open */
	public static void sound(ServerPlayerEntity p, String sound, Vec3d at, float volume, float pitch) {
		if (com.doctornowhere.war.Sky.lost(p) && at.squaredDistanceTo(p.getEyePos()) > 100) { // fog carries it round behind you
			Vec3d d = at.subtract(p.getEyePos());
			at = p.getEyePos().add(d.rotateY((float) (Math.floorMod(p.getUuid().hashCode() + p.age / 160 * 7919, 200) / 100.0 - 1) * 2.4F));
		}
		if (ServerPlayNetworking.canSend(p, SoundPayload.ID)) ServerPlayNetworking.send(p, new SoundPayload(sound, at.x, at.y, at.z, volume, pitch));
	}

	public static void data(ServerPlayerEntity p, String kind, String json) {
		if (ServerPlayNetworking.canSend(p, DataPayload.ID)) ServerPlayNetworking.send(p, new DataPayload(kind, json));
	}

	/** effect: static, vignette, burn, blood, dark, silence, clear, scare_&lt;face&gt;, desk_&lt;trick&gt; */
	public static void effect(ServerPlayerEntity p, String effect, int ticks) {
		if (ServerPlayNetworking.canSend(p, EffectPayload.ID)) ServerPlayNetworking.send(p, new EffectPayload(effect, ticks));
	}
}
