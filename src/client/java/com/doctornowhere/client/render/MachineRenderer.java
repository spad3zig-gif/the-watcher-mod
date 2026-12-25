package com.doctornowhere.client.render;

import com.doctornowhere.DoctorNowhereMod;
import com.doctornowhere.client.model.CreatureMesh;
import com.doctornowhere.client.world.ClientWar;
import com.doctornowhere.entity.ShellEntity;
import com.doctornowhere.entity.VehicleEntity;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

import java.util.HashMap;
import java.util.Map;

/** Tanks, aircraft, trucks and guns, and what they fire. */
public final class MachineRenderer {
	private MachineRenderer() {}

	private static final Map<String, CreatureMesh> MESHES = new HashMap<>();

	public static class State extends EntityRenderState {
		VehicleEntity.Kind kind = VehicleEntity.Kind.TANK;
		int color;
		float yaw, pitch, turret, barrel, spin, broken;
		boolean falling, inside;
	}

	public static class Vehicle extends EntityRenderer<VehicleEntity, State> {
		public Vehicle(EntityRendererFactory.Context ctx) {
			super(ctx);
			shadowRadius = 1.2F;
		}

		@Override
		public State createRenderState() {
			return new State();
		}

		@Override
		public void updateRenderState(VehicleEntity e, State s, float tick) {
			super.updateRenderState(e, s, tick);
			s.kind = e.kind();
			s.color = ClientWar.color(e.faction());
			s.yaw = e.getYaw(tick);
			s.pitch = e.getPitch(tick);
			s.turret = e.turret();
			s.barrel = e.barrel();
			s.spin = MathHelper.lerp(tick, e.lastSpin, e.spin);
			s.falling = e.falling();
			var mc = net.minecraft.client.MinecraftClient.getInstance();
			s.inside = s.kind == VehicleEntity.Kind.HELICOPTER && mc.player != null && mc.player.getVehicle() == e && mc.options.getPerspective().isFirstPerson();
			s.broken = 1 - MathHelper.clamp(e.health() / e.kind().health, 0, 1);
		}

		@Override
		protected boolean canBeCulled(VehicleEntity e) {
			return e.kind() != VehicleEntity.Kind.WARSHIP && e.kind() != VehicleEntity.Kind.TRAIN && !e.kind().rails();
		}

		@Override
		public void render(State s, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
			if (s.inside) return; // through the glass
			boolean dead = s.kind.dead();
			String name = s.kind == VehicleEntity.Kind.PARKED || s.kind == VehicleEntity.Kind.HULK_TANK ? "tank" : s.kind == VehicleEntity.Kind.HULK ? "truck" : s.kind.name().toLowerCase(java.util.Locale.ROOT);
			CreatureMesh m = MESHES.computeIfAbsent(name, n -> CreatureMesh.load("vehicles/" + n));
			m.rest();
			float t = s.age, swing = MathHelper.wrapDegrees(s.yaw - s.turret) * MathHelper.RADIANS_PER_DEGREE;
			m.turn("turret", 0, swing, 0);
			m.turn("barrel", dead ? 0.24F : -s.barrel * MathHelper.RADIANS_PER_DEGREE, 0, 0);
			boolean air = s.kind == VehicleEntity.Kind.HELICOPTER || s.kind == VehicleEntity.Kind.PLANE;
			float turn = s.spin * MathHelper.RADIANS_PER_DEGREE;
			if (s.kind == VehicleEntity.Kind.HELICOPTER) m.turn("rotor", 0, turn, 0);
			else m.turn("rotor", 0, 0, turn);
			m.turn("tail", turn * 1.6F, 0, 0);
			if (s.kind == VehicleEntity.Kind.HANDCAR) m.turn("barrel", 0.32F * MathHelper.sin(s.spin * 0.021F), 0, 0);
			float small = Pace.small(s.squaredDistanceToCamera);
			CreatureMesh.Shape shape = m.shape(small);
			float[] bent = m.bend(shape);
			int light = s.light, scorched = dead ? 158 : (int) (255 * (1 - s.broken * 0.45F)), grey = 0xFF000000 | scorched << 16 | scorched << 8 | scorched;
			// the side's color, faded by weather
			int r = mix(s.color >> 16 & 255, scorched), g = mix(s.color >> 8 & 255, scorched), b = mix(s.color & 255, scorched);
			int paint = 0xFF000000 | r << 16 | g << 8 | b;
			Identifier texture = DoctorNowhereMod.id("textures/entity/vehicles/" + name + ".png");
			matrices.push();
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - s.yaw));
			if (s.kind.rails() && s.falling) { // off the line, and leaning
				float over = Math.min(1, s.age / 14F), roll = s.barrel * over;
				matrices.translate(0, 0.55F * Math.min(1, Math.abs(roll) / 70F), 0);
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(roll));
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(roll * 0.12F));
			} else if (dead) { // over on its side, or down on one axle
				float side = Math.min(1.1F, Math.abs(s.barrel) / 90F * 1.1F);
				matrices.translate(0, side - (Math.abs(s.barrel) < 30 ? 0.12F : 0), 0);
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(s.barrel));
			} else if (air) {
				matrices.translate(0, 1.2F, 0);
				matrices.multiply(RotationAxis.NEGATIVE_X.rotationDegrees(s.pitch + (s.falling ? 12 : 0)));
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(s.falling ? t * 9 : 3 * MathHelper.sin(t * 0.05F)));
				matrices.translate(0, -1.2F, 0);
			} else if (s.kind == VehicleEntity.Kind.WARSHIP) {
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(1.6F * MathHelper.sin(t * 0.03F)));
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(1.0F * MathHelper.sin(t * 0.023F)));
			} else if (s.pitch != 0) matrices.multiply(RotationAxis.NEGATIVE_X.rotationDegrees(s.pitch));
			var layer = RenderLayers.entityCutoutNoCull(texture);
			queue.submitCustom(matrices, layer, (entry, to) -> {
				m.draw(shape, bent, 1, 0, small, entry, to, grey, light, OverlayTexture.DEFAULT_UV);
				m.draw(shape, bent, 2, 0, small, entry, to, paint, light, OverlayTexture.DEFAULT_UV);
			});
			matrices.pop();
			super.render(s, matrices, queue, camera);
		}

		private static int mix(int c, int worn) {
			return Math.min(255, (int) ((c * 0.72F + 92) * worn / 255F));
		}
	}

	public static class ShellState extends EntityRenderState {
		ShellEntity.Kind kind = ShellEntity.Kind.TANK;
		float yaw, pitch;
	}

	public static class Shell extends EntityRenderer<ShellEntity, ShellState> {
		private static final Identifier TEXTURE = DoctorNowhereMod.id("textures/entity/shell.png");

		public Shell(EntityRendererFactory.Context ctx) {
			super(ctx);
		}

		@Override
		public ShellState createRenderState() {
			return new ShellState();
		}

		@Override
		public void updateRenderState(ShellEntity e, ShellState s, float tick) {
			super.updateRenderState(e, s, tick);
			s.kind = e.kind();
			s.yaw = e.getYaw(tick);
			s.pitch = e.getPitch(tick);
		}

		@Override
		public void render(ShellState s, MatrixStack matrices, OrderedRenderCommandQueue queue, CameraRenderState camera) {
			boolean glow = s.kind == ShellEntity.Kind.FLARE || s.kind == ShellEntity.Kind.MOLOTOV;
			float r = switch (s.kind) {
				case BOMB -> 0.24F;
				case TANK -> 0.10F;
				case ROCKET -> 0.09F;
				case MORTAR -> 0.12F;
				default -> 0.08F;
			}, l = s.kind == ShellEntity.Kind.BOMB ? 0.62F : s.kind == ShellEntity.Kind.ROCKET ? 0.45F : glow ? 0.1F : 0.3F;
			int light = glow ? 15728880 : s.light, row = s.kind == ShellEntity.Kind.FLARE ? 3 : s.kind == ShellEntity.Kind.MOLOTOV ? 2 : s.kind == ShellEntity.Kind.GAS ? 1 : 0;
			matrices.push();
			matrices.translate(0, 0.1F, 0);
			matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180 - s.yaw));
			matrices.multiply(RotationAxis.NEGATIVE_X.rotationDegrees(s.pitch));
			queue.submitCustom(matrices, RenderLayers.entityCutoutNoCull(TEXTURE), (entry, to) -> {
				int n = 8;
				for (int i = 0; i < n; i++) {
					float a = MathHelper.TAU * i / n, b = MathHelper.TAU * (i + 1) / n;
					ring(entry, to, a, b, r * 0.85F, l, r, 0, 0F, 0.5F, row, light);
					ring(entry, to, a, b, r, 0, 0.01F, -l * 1.25F, 0.5F, 1F, row, light);
				}
			});
			matrices.pop();
			super.render(s, matrices, queue, camera);
		}

		private static void ring(MatrixStack.Entry e, VertexConsumer to, float a, float b, float r1, float z1, float r2, float z2, float u1, float u2, int row, int light) {
			float v1 = row / 4F + 0.02F, v2 = (row + 1) / 4F - 0.02F;
			vertex(e, to, a, r1, z1, u1, v1, light);
			vertex(e, to, b, r1, z1, u1, v2, light);
			vertex(e, to, b, r2, z2, u2, v2, light);
			vertex(e, to, a, r2, z2, u2, v1, light);
		}

		private static void vertex(MatrixStack.Entry e, VertexConsumer to, float a, float r, float z, float u, float v, int light) {
			float c = MathHelper.cos(a), d = MathHelper.sin(a);
			to.vertex(e, c * r, d * r, z).color(0xFFFFFFFF).texture(u, v).overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, c, d, 0);
		}
	}
}
