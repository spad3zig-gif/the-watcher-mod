package com.doctornowhere.client.model;

import com.doctornowhere.client.render.CreatureRenderState;
import com.doctornowhere.entity.Creature;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.util.math.MathHelper;

/** Procedural animation on top of the generated geometry. */
public class CreatureModel extends EntityModel<CreatureRenderState> {
	private static final String[] SWARM_LEGS = {"left_front_leg", "right_mid_leg", "left_rear_leg", "right_front_leg", "left_mid_leg", "right_rear_leg"};

	private final Creature creature;
	private final ModelPart body;
	private final ModelPart head;
	private final ModelPart[] limbs; // left arm, right arm, left leg, right leg (or six swarm legs)
	private final ModelPart[] lowers;

	public CreatureModel(ModelPart root, Creature creature) {
		super(root);
		this.creature = creature;
		if (creature == Creature.HOLLOW_SWARM) {
			body = root.getChild("thorax");
			head = body.getChild("neck").getChild("head");
			limbs = new ModelPart[6];
			lowers = new ModelPart[6];
			for (int i = 0; i < 6; i++) {
				limbs[i] = body.getChild(SWARM_LEGS[i]);
				lowers[i] = limbs[i].getChild(SWARM_LEGS[i] + "_lower");
			}
		} else {
			body = root.getChild("body");
			head = body.hasChild("neck") ? body.getChild("neck").getChild("head") : body.getChild("head");
			limbs = new ModelPart[]{body.getChild("left_arm"), body.getChild("right_arm"), root.getChild("left_leg"), root.getChild("right_leg")};
			lowers = new ModelPart[]{limbs[0].getChild("left_arm_lower"), limbs[1].getChild("right_arm_lower"), limbs[2].getChild("left_leg_lower"), limbs[3].getChild("right_leg_lower")};
		}
	}

	@Override
	public void setAngles(CreatureRenderState s) {
		super.setAngles(s);
		float t = s.age + s.offset;
		float walk = s.limbSwingAnimationProgress;
		float amount = Math.min(1, s.limbSwingAmplitude);
		head.yaw += s.relativeHeadYaw * MathHelper.RADIANS_PER_DEGREE;
		head.pitch += s.pitch * MathHelper.RADIANS_PER_DEGREE;
		float appear = 1 - s.fade;
		switch (creature) {
			case PALE_WITNESS -> {
				// Still, except that the head is slowly tipping over, and now and then snaps upright.
				float tilt = (t % 170) / 170F;
				head.roll += tilt < 0.95F ? tilt * 0.38F : (1 - tilt) * 7.6F;
				stride(walk * 0.5F, amount * 0.7F);
				limbs[0].pitch -= appear * 0.9F;
				limbs[1].pitch -= appear * 0.9F;
			}
			case HOLLOW_SWARM -> {
				float idle = MathHelper.sin(t * 0.9F) * 0.02F;
				for (int i = 0; i < 6; i++) {
					float phase = walk * 1.6F + (i % 2) * MathHelper.PI + i;
					limbs[i].yaw += MathHelper.sin(phase) * 0.55F * amount;
					limbs[i].roll += (Math.max(0, MathHelper.cos(phase)) * 0.35F * amount + idle) * (SWARM_LEGS[i].startsWith("left") ? 1 : -1);
				}
				head.getChild("mandible_left").yaw += MathHelper.sin(t * 1.3F) * 0.25F;
				head.getChild("mandible_right").yaw -= MathHelper.sin(t * 1.3F) * 0.25F;
				head.getChild("left_antenna").pitch += MathHelper.sin(t * 0.37F) * 0.25F;
				head.getChild("right_antenna").pitch += MathHelper.sin(t * 0.41F + 2) * 0.25F;
				body.getChild("abdomen").pitch += MathHelper.sin(t * 0.25F) * 0.07F;
			}
			case THE_REMNANT -> {
				body.pitch += MathHelper.sin(t * 0.045F) * 0.04F + appear * 0.5F;
				body.roll += MathHelper.sin(t * 0.031F) * 0.03F;
				head.pitch += 0.12F + appear * 0.6F;
				stride(walk * 0.7F, amount * 0.6F);
			}
			case SKYBOUND -> {
				body.roll += MathHelper.sin(t * 0.028F) * 0.035F;
				body.pitch += MathHelper.sin(t * 0.021F) * 0.03F;
				stride(walk * 0.32F, amount * 0.85F);
				limbs[0].roll -= 0.03F + MathHelper.sin(t * 0.03F) * 0.03F;
				limbs[1].roll += 0.03F + MathHelper.sin(t * 0.027F) * 0.03F;
			}
			case DAYSTAR -> {
				float shiver = (int) (t / 9) % 11 == 0 ? MathHelper.sin(t * 2.4F) * 0.05F : 0;
				head.roll += shiver;
				float open = MathHelper.sin(t * 0.04F) * 0.06F;
				limbs[0].roll -= open + appear * 0.8F;
				limbs[1].roll += open + appear * 0.8F;
				stride(walk * 0.6F, amount * 0.5F);
			}
		}
	}

	private void stride(float phase, float amount) {
		for (int side = 0; side < 2; side++) {
			float swing = MathHelper.cos(phase + side * MathHelper.PI);
			limbs[2 + side].pitch += swing * amount;
			lowers[2 + side].pitch += Math.max(0, -MathHelper.sin(phase + side * MathHelper.PI)) * amount * 0.9F;
			limbs[side].pitch -= swing * amount * 0.6F;
		}
	}
}
