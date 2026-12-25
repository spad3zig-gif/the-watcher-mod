package com.doctornowhere.block;

import com.doctornowhere.DoctorNowhereMod;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.util.math.Direction;

import java.util.function.Function;

public final class ModBlocks {
	public static final Block WALLPAPER = dream("dream_wallpaper", 0);
	public static final Block CARPET = dream("dream_carpet", 0, BlockSoundGroup.WOOL);
	public static final Block CEILING = dream("dream_ceiling", 0);
	public static final Block LAMP = dream("dream_lamp", 15);
	public static final Block LAMP_OFF = dream("dream_lamp_off", 0);
	public static final Block TILE = dream("dream_tile", 0);
	public static final Block SKY = dream("dream_sky", 13);
	public static final Block TURF = dream("dream_turf", 0, BlockSoundGroup.GRASS);
	public static final Block FLESH = dream("flesh", 0, BlockSoundGroup.SLIME);
	public static final Block FLESH_EYE = dream("flesh_eye", 5, BlockSoundGroup.SLIME);
	/** The only way to leave on foot. */
	public static final Block WAY_OUT = register("way_out", WayOutBlock::new, AbstractBlock.Settings.create().strength(-1F, 3600000F).luminance(s -> 15).dropsNothing().noCollision());
	public static final Block BLOOD = register("blood", StainBlock::new, stain(BlockSoundGroup.HONEY));
	public static final Block REMAINS = register("remains", StainBlock::new, stain(BlockSoundGroup.SLIME));
	public static final Block BLOOD_WALL = register("blood_wall", StainBlock.Wall::new, stain(BlockSoundGroup.HONEY));

	/** Strands hanging from a ceiling or a branch. */
	public static final Block HANGING = register("hanging", StainBlock::new, stain(BlockSoundGroup.SLIME));
	/** A pale hand print on the outside of a window. No blood. */
	public static final Block PRINT = register("print", StainBlock.Wall::new, stain(BlockSoundGroup.GLASS));

	/** A tear in the world, seen by one player. */
	public static final Block RIFT = register("rift", StainBlock.Wall::new, stain(BlockSoundGroup.AMETHYST_BLOCK).luminance(s -> 11));

	// ---- the war
	public static final Block TUNNEL_HATCH = register("tunnel_hatch", WarBlocks.TrainBell::new, hard(3F, BlockSoundGroup.METAL).nonOpaque());
	public static final Block TOWN_BOARD = register("town_board", WarBlocks.Board::new, hard(2F, BlockSoundGroup.WOOD));
	public static final Block GUN_NEST = register("gun_nest", WarBlocks.GunNest::new, hard(4F, BlockSoundGroup.METAL).nonOpaque());
	public static final Block CULT_DOOR = register("cult_door", WarBlocks.CultDoor::new, hard(-1F, BlockSoundGroup.STONE).noCollision().luminance(s -> 5));
	public static final Block PAYPHONE = register("payphone", WarBlocks.Payphone::new, hard(3F, BlockSoundGroup.METAL).nonOpaque().luminance(s -> 6));
	public static final Block OLD_RADIO = register("old_radio", WarBlocks.Radio::new, hard(1.5F, BlockSoundGroup.WOOD).nonOpaque().luminance(s -> s.get(net.minecraft.state.property.Properties.LIT) ? 4 : 0));
	public static final Block BARBED_WIRE = register("barbed_wire", WarBlocks.Wire::new, hard(2F, BlockSoundGroup.CHAIN).noCollision().nonOpaque());
	public static final Block LANDMINE = register("landmine", WarBlocks.Mine::new, hard(1F, BlockSoundGroup.METAL).noCollision().nonOpaque());
	public static final Block BEAR_TRAP = register("bear_trap", WarBlocks.Trap::new, hard(1F, BlockSoundGroup.METAL).noCollision().nonOpaque());
	public static final Block GENERATOR = register("generator", WarBlocks.Generator::new, hard(3F, BlockSoundGroup.METAL).ticksRandomly().nonOpaque());
	public static final Block FLOODLIGHT = register("floodlight", WarBlocks.Floodlight::new, hard(1.5F, BlockSoundGroup.METAL).nonOpaque().luminance(s -> s.get(net.minecraft.state.property.Properties.LIT) ? 15 : 0));
	public static final Block ALARM_BELL = register("alarm_bell", WarBlocks.Alarm::new, hard(2F, BlockSoundGroup.METAL).nonOpaque());
	public static final Block BOARDS = register("boards", WarBlocks.Boards::new, hard(3F, BlockSoundGroup.WOOD).nonOpaque());
	public static final Block SANDBAGS = register("sandbags", Block::new, hard(2F, BlockSoundGroup.SAND));
	public static final Block NEST_FLESH = register("nest_flesh", WarBlocks.NestFlesh::new, hard(1.2F, BlockSoundGroup.SLIME));
	public static final Block NEST_HEART = register("nest_heart", WarBlocks.NestHeart::new, hard(18F, BlockSoundGroup.SLIME).luminance(s -> 6));

	/** Railway track. */
	public static final Block TRACK = register("track", TrackBlock::new, hard(2.5F, BlockSoundGroup.METAL).nonOpaque().pistonBehavior(PistonBehavior.BLOCK));

	private static AbstractBlock.Settings hard(float hardness, BlockSoundGroup sound) {
		return AbstractBlock.Settings.create().strength(hardness, hardness < 0 ? 3600000F : hardness * 2).sounds(sound);
	}

	/** Those of them that can be carried. */
	public static void registerItems(java.util.List<net.minecraft.item.Item> all) {
		for (Block b : new Block[]{SANDBAGS, BARBED_WIRE, LANDMINE, BEAR_TRAP, GENERATOR, FLOODLIGHT, ALARM_BELL, BOARDS, GUN_NEST, PAYPHONE, OLD_RADIO, TOWN_BOARD, NEST_FLESH}) {
			RegistryKey<net.minecraft.item.Item> key = RegistryKey.of(RegistryKeys.ITEM, Registries.BLOCK.getId(b));
			all.add(Registry.register(Registries.ITEM, key, new net.minecraft.item.BlockItem(b, new net.minecraft.item.Item.Settings().registryKey(key).useBlockPrefixedTranslationKey())));
		}
	}

	private ModBlocks() {}

	/** Loading the class registers everything; this just makes sure that happens at the right moment. */
	public static void register() {
		DoctorNowhereMod.LOGGER.debug("Blocks ready: {}", BLOOD);
	}

	public static BlockState blood(int variant) {
		return BLOOD.getDefaultState().with(StainBlock.VARIANT, variant & 3);
	}

	public static BlockState remains(int variant) {
		return REMAINS.getDefaultState().with(StainBlock.VARIANT, variant & 3);
	}

	/** @param away the direction the mark faces: out of the wall it is on. 0-3 are prints and splashes, 4-7 are words. */
	public static BlockState bloodWall(Direction away, int variant) {
		return BLOOD_WALL.getDefaultState().with(StainBlock.Wall.FACING, away).with(StainBlock.Wall.MARK, variant & 7);
	}

	public static BlockState hanging(int variant) {
		return HANGING.getDefaultState().with(StainBlock.VARIANT, variant & 3);
	}

	public static BlockState rift(Direction facing, int half) {
		return RIFT.getDefaultState().with(StainBlock.Wall.FACING, facing).with(StainBlock.Wall.MARK, half & 1);
	}

	public static BlockState print(Direction away, int variant) {
		return PRINT.getDefaultState().with(StainBlock.Wall.FACING, away).with(StainBlock.Wall.MARK, variant & 7);
	}

	private static AbstractBlock.Settings stain(BlockSoundGroup sound) {
		return AbstractBlock.Settings.create().breakInstantly().noCollision().nonOpaque().replaceable().dropsNothing().sounds(sound).pistonBehavior(PistonBehavior.DESTROY);
	}

	private static Block dream(String id, int light) {
		return dream(id, light, BlockSoundGroup.STONE);
	}

	private static Block dream(String id, int light, BlockSoundGroup sound) {
		return register(id, Block::new, AbstractBlock.Settings.create().strength(-1F, 3600000F).dropsNothing().luminance(s -> light).sounds(sound).allowsSpawning((s, w, p, t) -> false));
	}

	private static Block register(String id, Function<AbstractBlock.Settings, Block> make, AbstractBlock.Settings settings) {
		RegistryKey<Block> key = RegistryKey.of(RegistryKeys.BLOCK, DoctorNowhereMod.id(id));
		return Registry.register(Registries.BLOCK, key, make.apply(settings.registryKey(key)));
	}
}
