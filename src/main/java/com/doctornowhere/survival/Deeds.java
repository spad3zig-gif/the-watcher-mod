package com.doctornowhere.survival;

import com.doctornowhere.config.DnConfig;
import com.doctornowhere.dream.CultLayout;
import com.doctornowhere.entity.Creature;
import com.doctornowhere.entity.SoldierEntity;
import com.doctornowhere.entity.SoldierEntity.Role;
import com.doctornowhere.entity.WatcherEntity;
import com.doctornowhere.event.HorrorDirector;
import com.doctornowhere.item.ModItems;
import com.doctornowhere.network.Net;
import com.doctornowhere.util.Mc;
import com.doctornowhere.war.Blast;
import com.doctornowhere.war.Faction;
import com.doctornowhere.war.Roads;
import com.doctornowhere.war.Sky;
import com.doctornowhere.war.TownPlan;
import com.doctornowhere.war.War;
import com.doctornowhere.war.WarMap;
import com.doctornowhere.war.WarSave;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SnowBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Things done quietly, by players and to them: a cut wire, a spoiled barrel, somebody walking behind you all the way home. */
public final class Deeds {
	private static final class Shadow {
		UUID who;
		int left = 240;
	}

	private static final class Rite {
		final List<UUID> singers = new ArrayList<>();
		Vec3d at;
		int seconds;
	}

	private static final Map<UUID, Shadow> SHADOWS = new HashMap<>();
	private static final Map<BlockPos, Rite> RITES = new HashMap<>();
	private static final Map<BlockPos, Long> SUNG = new HashMap<>();
	private static final Map<UUID, Integer> LAST = new HashMap<>();

	private Deeds() {}

	public static void clear() {
		SHADOWS.clear();
		RITES.clear();
		SUNG.clear();
		LAST.clear();
	}

	private static void say(ServerPlayerEntity p, String s) {
		p.sendMessage(Text.literal(s).formatted(Formatting.GRAY, Formatting.ITALIC), true);
	}

	// ---------------------------------------------------------------- against a town

	/** Shears on the radio, something bad in the food, a charge at the gate. @return true if it was one of these */
	public static boolean used(ServerPlayerEntity p, BlockPos at, ItemStack held) {
		War war = War.get();
		if (war == null || p.getEntityWorld() != war.world || held.isEmpty()) return false;
		WarMap.Site s = war.map.near(at.getX(), at.getZ(), 2);
		if (s == null || war.town(s).overrun) return false;
		BlockState b = war.world.getBlockState(at);
		WarSave.Town t = war.town(s);
		TownPlan.Lot lot = null;
		for (TownPlan.Lot l : TownPlan.of(s).lots) if (at.getX() >= l.x0() && at.getX() <= l.x1() && at.getZ() >= l.z0() && at.getZ() <= l.z1()) lot = l;
		if (held.isOf(Items.SHEARS) && lot != null && lot.kind() == TownPlan.Kind.RADIO && (b.isOf(Blocks.JUKEBOX) || b.isOf(Blocks.OBSERVER) || b.isOf(Blocks.NOTE_BLOCK))) {
			if (t.silentUntil > war.day()) {
				say(p, "It is already dead.");
				return true;
			}
			t.silentUntil = war.day() + 3;
			held.damage(4, p);
			war.world.playSound(null, at, net.minecraft.sound.SoundEvents.ENTITY_SHEEP_SHEAR, net.minecraft.sound.SoundCategory.BLOCKS, 1F, 0.7F);
			war.world.spawnParticles(net.minecraft.particle.ParticleTypes.ELECTRIC_SPARK, at.getX() + 0.5, at.getY() + 0.8, at.getZ() + 0.5, 20, 0.3, 0.3, 0.3, 0.1);
			say(p, "The hum stops. Nobody will be able to call for help from here.");
			war.news(s.name() + " has stopped answering.");
			war.caught(p);
			return true;
		}
		boolean foul = held.isOf(Items.FERMENTED_SPIDER_EYE) || held.isOf(Items.PUFFERFISH) || held.isOf(Items.POISONOUS_POTATO) || held.isOf(Items.SPIDER_EYE);
		if (foul && lot != null && (b.isOf(Blocks.BARREL) || b.isOf(Blocks.SMOKER) || b.isOf(Blocks.WATER_CAULDRON) || b.isOf(Blocks.CAULDRON)) && (lot.kind() == TownPlan.Kind.INN || lot.kind() == TownPlan.Kind.MARKET || lot.kind() == TownPlan.Kind.BARRACKS || lot.kind() == TownPlan.Kind.HALL)) {
			if (t.poisoned) {
				say(p, "Somebody has been here before you. It was you.");
				return true;
			}
			held.decrement(1);
			t.poisoned = true;
			war.world.spawnParticles(net.minecraft.particle.ParticleTypes.ITEM_SLIME, at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 8, 0.2, 0.1, 0.2, 0);
			say(p, "You stir it in. Tonight the whole wall eats from this.");
			war.caught(p);
			return true;
		}
		if (held.isOf(ModItems.CHARGE) && s.size() != WarMap.Size.VILLAGE) {
			double d = s.distance(at.getX() + 0.5, at.getZ() + 0.5);
			int dx = at.getX() - s.x() - 8, dz = at.getZ() - s.z() - 8;
			if (d < s.size().radius - 5 || Math.min(Math.abs(dx), Math.abs(dz)) > 5) return false;
			held.decrement(1);
			t.gate = true;
			say(p, "Eight seconds.");
			for (int i = 0; i < 8; i++) Roads.later(i * 20, () -> war.world.playSound(null, at, net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), net.minecraft.sound.SoundCategory.BLOCKS, 1.5F, 1.6F));
			Roads.later(160, () -> {
				Blast.at(war.world, p, Vec3d.ofCenter(at), 4F, true, false);
				war.outrage(p, war.owner(s), 600);
				war.news("The gate of " + s.name() + " has been blown open from the inside.");
			});
			return true;
		}
		return false;
	}

	/** Before a battle: what has been done to the ones on the wall. @return how much of their health they have left */
	public static float weaken(War war, WarMap.Site s) {
		WarSave.Town t = war.town(s);
		if (!t.poisoned) return 1F;
		t.poisoned = false;
		return 0.55F;
	}

	// ---------------------------------------------------------------- the bars of the cell

	/** Two nights of work, if you have two nights. */
	public static boolean bars(ServerPlayerEntity p, BlockPos at) {
		WarSave.Person me = War.get().person(p);
		if (!me.captive) return false;
		int now = p.age;
		if (now - LAST.getOrDefault(p.getUuid(), -100) < 5) return true;
		LAST.put(p.getUuid(), now);
		if (me.barsNight == me.captiveNights + 1 && me.bars >= 30 * (me.captiveNights + 1)) {
			say(p, "It moves a little. Your hands are done for tonight.");
			return true;
		}
		me.barsNight = me.captiveNights + 1;
		me.bars++;
		Net.sound(p, "minecraft:block.chain.hit", Vec3d.ofCenter(at), 0.6F, 0.7F + me.bars * 0.01F);
		if (me.bars % 10 == 0) say(p, me.bars >= 50 ? "One more. One more." : me.bars >= 30 ? "The whole bar turns now." : "Dust comes out of the stone.");
		if (me.bars < 60) return true;
		me.bars = 0;
		ServerWorld w = Mc.world(p);
		List<BlockPos> gone = new ArrayList<>();
		for (int k = 0; k < 2; k++) {
			BlockPos b = new BlockPos(at.getX(), CultLayout.FLOOR + k, at.getZ());
			if (w.getBlockState(b).isOf(Blocks.IRON_BARS)) {
				gone.add(b);
				w.setBlockState(b, Blocks.AIR.getDefaultState());
			}
		}
		BlockState bar = Blocks.IRON_BARS.getDefaultState().with(net.minecraft.state.property.Properties.NORTH, true).with(net.minecraft.state.property.Properties.SOUTH, true);
		Roads.later(20 * 240, () -> gone.forEach(b -> w.setBlockState(b, bar)));
		say(p, "It comes away in your hands. Do not drop it.");
		return true;
	}

	// ---------------------------------------------------------------- walked home

	/** Leaving a town late in the day. Now and then one of them goes the same way. */
	public static void left(ServerPlayerEntity p, War war, WarMap.Site from) {
		if (from == null || war.world.isDay() && war.world.getTimeOfDay() % 24000 < 10500 || p.isCreative()) return;
		if (p.getRandom().nextInt(9) == 0) follow(p, war, from);
	}

	public static boolean follow(ServerPlayerEntity p, War war, WarMap.Site from) {
		WarSave.Person me = war.person(p);
		if (!DnConfig.get().survival.cultCaptures || !DnConfig.get().survival.takenFromBed || "forsaken".equals(me.faction) || war.owner(from) == Faction.FORSAKEN || war.town(from).overrun || SHADOWS.containsKey(p.getUuid())) return false;
		var at = Mc.standNear(war.world, Mc.around(p, 180, 26), 2F);
		if (at.isEmpty()) return false;
		SoldierEntity e = SoldierEntity.spawn(war.world, at.get(), war.owner(from), Role.CIVILIAN, -1);
		if (e == null) return false;
		e.addCommandTag("followed");
		Shadow s = new Shadow();
		s.who = e.getUuid();
		SHADOWS.put(p.getUuid(), s);
		return true;
	}

	private static void shadow(ServerPlayerEntity p, War war) {
		Shadow s = SHADOWS.get(p.getUuid());
		if (s == null) return;
		if (!(war.world.getEntity(s.who) instanceof SoldierEntity e) || !e.isAlive()) {
			SHADOWS.remove(p.getUuid());
			return;
		}
		Vec3d d = Mc.pos(e).subtract(Mc.pos(p));
		boolean watched = d.normalize().dotProduct(p.getRotationVec(1F)) > 0.75 && p.canSee(e);
		if (watched) { // only somebody out for a walk
			e.orders = null;
			e.getNavigation().stop();
			Vec3d away = Mc.pos(e).add(d.normalize().multiply(8));
			e.getLookControl().lookAt(away.x, away.y + 1.5, away.z);
		} else if (d.length() > 20) e.orders = Mc.pos(p).add(d.normalize().multiply(17));
		else e.orders = null;
		boolean home = false;
		for (var h : HorrorDirector.get().data(p).homes) if (h.dimension.equals(p.getEntityWorld().getRegistryKey().getValue().toString()) && p.squaredDistanceTo(h.x, h.y, h.z) < 26 * 26) home = true;
		if (home && s.left > 12) {
			WarSave.Person me = war.person(p);
			me.doorMarks = Math.max(1, me.doorMarks);
			s.left = 12;
			p.sendMessage(Text.literal("Somebody stops at the edge of the light, counts your windows, and goes back the way they came.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
		}
		if (--s.left <= 0 && !watched || d.length() > 90) {
			e.discard();
			SHADOWS.remove(p.getUuid());
		}
	}

	// ---------------------------------------------------------------- shrines

	/** The shrine standing in this chunk, away from any town, or null. */
	public static BlockPos shrineIn(WarMap map, int cx, int cz) {
		long h = WarMap.mix(map.seed + 58, cx, cz);
		if (Math.floorMod(h, 300) != 0) return null;
		int x = (cx << 4) + 8, z = (cz << 4) + 8;
		return WarMap.wild(x, z) || map.near(x, z, 60) != null ? null : new BlockPos(x, 0, z);
	}

	private static Vec3d shrineNear(ServerPlayerEntity p, War war) {
		int cx = p.getBlockX() >> 4, cz = p.getBlockZ() >> 4;
		for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) {
			BlockPos b = shrineIn(war.map, cx + i, cz + j);
			if (b != null) return new Vec3d(b.getX() + 0.5, war.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, b.getX() + 3, b.getZ() + 3), b.getZ() + 0.5);
		}
		WarMap.Site s = war.map.near(p.getX(), p.getZ(), 0);
		if (s == null || s.home() != Faction.FORSAKEN || war.town(s).overrun) return null;
		TownPlan.Lot l = TownPlan.of(s).first(TownPlan.Kind.LANDMARK);
		return l == null || Math.hypot(l.cx() - p.getX(), l.cz() - p.getZ()) > 48 ? null : new Vec3d(l.cx() + 0.5, war.map.height(war.world, s), l.cz() + 0.5);
	}

	public static boolean sing(ServerPlayerEntity p, War war, Vec3d at) {
		BlockPos k = BlockPos.ofFloored(at);
		if (RITES.containsKey(k)) return false;
		Rite r = new Rite();
		r.at = at;
		for (int i = 0; i < 6; i++) {
			double a = Math.PI * 2 * i / 6 + 0.3;
			var q = Mc.standNear(war.world, at.add(Math.cos(a) * 4.6, 0, Math.sin(a) * 4.6), 2F);
			if (q.isEmpty()) continue;
			SoldierEntity e = SoldierEntity.spawn(war.world, q.get(), Faction.FORSAKEN, i == 0 ? Role.MILITIA : Role.CIVILIAN, -1);
			if (e == null) continue;
			e.stance(SoldierEntity.HELD);
			e.setYaw(Mc.yawTo(q.get(), at));
			e.setHeadYaw(e.getYaw());
			e.setBodyYaw(e.getYaw());
			r.singers.add(e.getUuid());
		}
		if (r.singers.size() < 3) return false;
		RITES.put(k, r);
		SUNG.put(k, war.day());
		p.sendMessage(Text.literal("Singing, somewhere close. More voices than there should be.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
		return true;
	}

	private static void rites(War war) {
		RITES.entrySet().removeIf(q -> {
			Rite r = q.getValue();
			r.seconds++;
			int left = 0;
			for (UUID u : r.singers) if (war.world.getEntity(u) instanceof SoldierEntity e && e.isAlive() && e.stance() != SoldierEntity.DOWN) left++;
			List<ServerPlayerEntity> near = war.world.getPlayers(p -> p.squaredDistanceTo(r.at) < 70 * 70);
			if (near.isEmpty()) {
				end(war, r, 0);
				return true;
			}
			if (r.seconds % 9 == 1) for (ServerPlayerEntity p : near) Net.sound(p, "chant", r.at.add(0, 1.5, 0), 3F, 0.95F);
			war.world.spawnParticles(net.minecraft.particle.ParticleTypes.SOUL_FIRE_FLAME, r.at.x, r.at.y + 1 + r.seconds * 0.05, r.at.z, 4, 0.8, 0.4, 0.8, 0.01);
			if (left < 3) {
				for (ServerPlayerEntity p : near) {
					p.sendMessage(Text.literal("The song stops in the middle of a word.").formatted(Formatting.GRAY, Formatting.ITALIC), false);
					Survival.sanity(p, 6);
				}
				end(war, r, 100);
				return true;
			}
			if (r.seconds < 55) return false;
			ServerPlayerEntity p = near.get(war.world.getRandom().nextInt(near.size()));
			boolean ours = "forsaken".equals(war.person(p).faction);
			Creature[] c = {Creature.PALE_WITNESS, Creature.THE_STITCHER, Creature.THE_CHOIR, Creature.THE_TENANT, Creature.THE_MOURNER, Creature.SKYBOUND};
			HorrorDirector.get().spawn(p, c[p.getRandom().nextInt(c.length)], r.at, ours ? WatcherEntity.Mode.WATCH : WatcherEntity.Mode.HUNT, 20 * 60, true);
			for (ServerPlayerEntity o : near) {
				Net.sound(o, "forsaken_horn", r.at, 4F, 0.8F);
				o.sendMessage(Text.literal(ours ? "It bows to you. It has never bowed before." : "They stop singing, because it is here.").formatted(Formatting.DARK_RED, Formatting.ITALIC), false);
			}
			if (ours) {
				war.standing(p, Faction.FORSAKEN, 8);
				if (!p.giveItemStack(new ItemStack(ModItems.NEST_PIECE))) p.dropItem(new ItemStack(ModItems.NEST_PIECE), false);
			}
			end(war, r, 60);
			return true;
		});
	}

	private static void end(War war, Rite r, int in) {
		for (UUID u : r.singers) if (war.world.getEntity(u) instanceof SoldierEntity e) {
			e.stance(SoldierEntity.NORMAL);
			if (in == 0) e.discard();
			else Roads.later(20 * in, e::discard);
		}
	}

	// ---------------------------------------------------------------- snow

	/** Somebody walked here. Now and then they stopped in the middle of the field. */
	public static boolean tracks(ServerPlayerEntity p, ServerWorld w) {
		double a = p.getRandom().nextDouble() * Math.PI * 2, turn = (p.getRandom().nextDouble() - 0.5) * 0.12;
		Vec3d at = Mc.around(p, p.getRandom().nextInt(120) - 60, 14 + p.getRandom().nextInt(8));
		int made = 0, n = 10 + p.getRandom().nextInt(14);
		for (int i = 0; i < n; i++) {
			a += turn;
			at = at.add(Math.cos(a) * 1.5, 0, Math.sin(a) * 1.5);
			double side = i % 2 == 0 ? 0.6 : -0.6;
			int x = (int) Math.floor(at.x - Math.sin(a) * side), z = (int) Math.floor(at.z + Math.cos(a) * side);
			if (!w.isChunkLoaded(x >> 4, z >> 4)) break;
			int y = w.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, x, z);
			for (int k = 1; k >= -1; k--) {
				BlockPos b = new BlockPos(x, y + k, z);
				BlockState s = w.getBlockState(b);
				if (!s.isOf(Blocks.SNOW)) continue;
				w.setBlockState(b, s.get(SnowBlock.LAYERS) > 1 ? s.with(SnowBlock.LAYERS, s.get(SnowBlock.LAYERS) - 1) : Blocks.AIR.getDefaultState(), net.minecraft.block.Block.NOTIFY_LISTENERS);
				made++;
				break;
			}
		}
		return made > 4;
	}

	/** Every second for each player, and once for everybody. */
	public static void second(War war) {
		rites(war);
		boolean night = war.world.isNight();
		for (ServerPlayerEntity p : war.world.getPlayers()) {
			if (p.isSpectator() || !p.isAlive() || war.save.waiting) continue;
			shadow(p, war);
			if (p.isCreative()) continue;
			if (night && !war.truce() && p.getRandom().nextInt(20) == 0) {
				Vec3d at = shrineNear(p, war);
				if (at != null && SUNG.getOrDefault(BlockPos.ofFloored(at), -9L) < war.day()) sing(p, war, at);
			}
			if (Mc.isOutside(p) && p.getRandom().nextInt(war.winter() ? 150 : 700) == 0) tracks(p, war.world);
			if (Sky.now(war).equals("ash") && Mc.isOutside(p) && p.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD).isEmpty() && p.age % 400 < 20) {
				p.addExhaustion(3F);
				if (p.getHealth() > 6) p.damage(war.world, war.world.getDamageSources().dryOut(), 1F);
				Net.sound(p, "breath", p.getEyePos(), 0.8F, 1.1F);
				say(p, "It gets into your lungs. Cover your head.");
			}
		}
	}
}
