package dev.glchd.wrapped.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything one Wrapped (one timeframe) shows. Built by {@link DataAggregator#summarize}. */
public final class WrappedData {
	/** A name with a number, for Top-5 lists and bar charts. */
	public record Entry(String name, double value, String detail) {
		public Entry(String name, double value) {
			this(name, value, "");
		}
	}

	public record WorldInfo(String name, String launcher, double hours, long days, String mode, boolean hardcore, long lastPlayed, String version) {
	}

	public record LauncherInfo(String name, int instances, int worlds, int sessions, double hours) {
	}

	/** 0 = All Time, otherwise the year. */
	public int year;
	public String timeframeLabel = "All Time";

	// discovery (always the whole computer)
	public int launchers;
	public int instances;
	public int worldsFound;
	public List<String> launcherNames = new ArrayList<>();
	public List<LauncherInfo> launcherInfo = new ArrayList<>();

	// time
	public double hoursStats;
	public double hoursLogs;
	public double hours;
	public int sessions;
	public int activeDays;
	public int longestStreak;
	public int peakHour = -1;
	public String peakDay = "";
	public double avgSessionMin;
	public double longestSessionMin;
	public double[] monthMinutes = new double[12];
	public double[] hourMinutes = new double[24];
	public int[] monthShots = new int[12];

	// stats
	public long deaths, mobKills, playerKills, blocksMined, itemsCrafted, itemsUsed, itemsPickedUp, jumps, chestsOpened, trades;
	public long fishCaught, animalsBred, sleeps, damageDealt, damageTaken, enchants;
	public List<Entry> topMined = new ArrayList<>();
	public List<Entry> topKilled = new ArrayList<>();
	public List<Entry> topCrafted = new ArrayList<>();
	public List<Entry> topUsed = new ArrayList<>();
	public List<Entry> topKilledBy = new ArrayList<>();
	public Map<String, Double> distanceKm = new LinkedHashMap<>();
	public double totalKm;

	// worlds, servers, advancements
	public int worldsPlayed;
	public int hardcoreWorlds;
	public List<WorldInfo> topWorlds = new ArrayList<>();
	public List<Entry> serversJoined = new ArrayList<>();
	public List<String> savedServers = new ArrayList<>();
	public List<String> versions = new ArrayList<>();
	public int advancements;
	public String firstAdvancement = "";
	public String latestAdvancement = "";
	public String rarestAdvancement = "";

	// memories, mods
	public int screenshots;
	public List<String> recentShots = new ArrayList<>();
	public int modJars;
	public int uniqueMods;
	public List<Entry> topMods = new ArrayList<>();

	// archetype
	public String archetype = "The Adventurer";
	public String archetypeReason = "";
	public List<String> archetypeBadges = new ArrayList<>();

	/** True when nothing at all was found for this timeframe. */
	public boolean empty() {
		return hours <= 0 && sessions == 0 && blocksMined == 0 && mobKills == 0 && worldsPlayed == 0 && screenshots == 0
			&& advancements == 0 && uniqueMods == 0;
	}

	public String topBlock() {
		return topMined.isEmpty() ? "-" : topMined.get(0).name();
	}

	public String topMob() {
		return topKilled.isEmpty() ? "-" : topKilled.get(0).name();
	}
}
