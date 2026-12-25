package com.doctornowhere.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/** All of them as one, because between two tests the game must be on its own title screen, and some mods have their own. */
@SuppressWarnings("UnstableApiUsage")
public class AllTests implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext c) {
		if (Boolean.getBoolean("watcher.skipDedicated")) c.waitTicks(200); // let the other mods finish starting
		new SoakTest().runTest(c);
		new LookTest().runTest(c);
		new GunTests().runTest(c);
		new BenchTests().runTest(c);
		new RealTests().runTest(c);
		new DollTests().runTest(c);
		new BeastTests().runTest(c);
		new SiegeTests().runTest(c);
		new MissionTests().runTest(c);
		new com.doctornowhere.rail.RailTests().runTest(c);
		new com.doctornowhere.sea.SeaTests().runTest(c);
		new com.doctornowhere.story.StoryTests().runTest(c);
		new com.doctornowhere.prison.PrisonTests().runTest(c);
		new CampaignTests().runTest(c);
		new WarTests().runTest(c);
		new ClientTests().runTest(c);
	}
}
