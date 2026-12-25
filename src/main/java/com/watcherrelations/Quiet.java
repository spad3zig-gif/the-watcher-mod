package com.watcherrelations;

import com.doctornowhere.war.Faction;
import com.doctornowhere.war.WarMap;

/** What only the war itself can do. */
public interface Quiet {
	/** Nobody attacks this town for the next few minutes. */
	void watcherRelations$noBattle(int town);

	/** A town belongs to somebody else from now on. */
	void watcherRelations$take(WarMap.Site s, Faction f);

	/** A side without a single town left. */
	void watcherRelations$destroyed(Faction f, Faction by);

	/** Whoever is standing in the town stays where they are, under another flag. @return how many */
	int watcherRelations$coats(WarMap.Site s, Faction f);
}
