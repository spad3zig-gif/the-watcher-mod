package com.doctornowhere.campaign;

/** Up to ten people. The best of them leads it. */
public final class Squad {
	public int id;
	/** Which command group it answers to, by place in the army's list, or -1 for the commander himself. */
	public int group = -1;
	public Roster men = new Roster();
	public Formation formation = Formation.COLUMN;
	public float morale = 72;
	public boolean reserve;
	/** Steps until people who ran can be put back in line. */
	public int broken;
	/** Standing on the ground somewhere where a player can see them. */
	public transient boolean shown;

	public int size() {
		return men.size();
	}

	/** Whoever has seen the most. */
	public long leader() {
		long best = 0;
		int most = -1;
		for (int i = 0; i < men.size(); i++) {
			long t = men.get(i);
			int k = Trooper.rank(t) * 300 + Trooper.xp(t) + Trooper.skill(t);
			if (Trooper.wound(t) == 0 && k > most) {
				most = k;
				best = t;
			}
		}
		return best;
	}

	double power() {
		double p = 0;
		for (int i = 0; i < men.size(); i++) if (Trooper.wound(men.get(i)) == 0) p += Trooper.worth(men.get(i));
		return p;
	}
}
