package com.doctornowhere.campaign;

/** Several squads, or several groups, under one officer. */
public final class Group {
	/** 1 a company, 2 a division. */
	public int level = 1;
	/** Place of the group above it in the army's list, or -1 for the commander. */
	public int parent = -1;
	public int officer = -1;
	public String name = "";
	public Formation formation = Formation.LINE;
	/** He has been told something else and is not doing it. */
	public boolean defiant;
}
