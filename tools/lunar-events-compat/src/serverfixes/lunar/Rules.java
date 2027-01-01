package serverfixes.lunar;

import java.util.Set;

/** Pure moon rules, kept free of Minecraft types so they can be tested directly. */
public final class Rules {
    public static final String NS = "lunar_events_compat:";
    public static final String HORDE = NS + "horde_moon";
    public static final String BABY_HORDE = NS + "baby_horde_moon";
    public static final String ENDER = NS + "ender_moon";
    public static final String CHAOS = NS + "chaos_moon";
    public static final Set<String> PEACEFUL = Set.of(NS + "peaceful_moon",
        "enhancedcelestials2defaultlunarevents:harvest_moon", "enhancedcelestials2defaultlunarevents:super_harvest_moon",
        "enhancedcelestials2defaultlunarevents:blue_moon", "enhancedcelestials2defaultlunarevents:super_blue_moon");
    public static final Set<String> HORDE_ZOMBIES = Set.of("minecraft:zombie", "minecraft:husk", "minecraft:drowned",
        "minecraft:zombie_villager", "dungeonsdelight:rotten_zombie", "rottencreatures:burned",
        "rottencreatures:frostbitten", "rottencreatures:swampy", "rottencreatures:undead_miner",
        "rottencreatures:mummy", "rottencreatures:zap", "rottencreatures:glacial_hunter", "rottencreatures:immortal",
        "rottencreatures:dead_beard", "graveyard:ghoul");
    public static final Set<String> HORDE_MUTANTS = Set.of("mutantmonsters:mutant_zombie", "mutantmore:mutant_husk",
        "mutantmore:mutant_frozen_zombie", "mutantmore:mutant_jungle_zombie");
    /** Tagged horde zombies burn at 5:30am (vanilla tick 0 is 6am) and die two seconds later. */
    public static final long HORDE_BURN_TICK = 23500L;
    public static final int HORDE_BURN_SECONDS = 2;
    public static final double BABY_CHANCE = 0.85;
    public static final int SHULKER_MAX_LIGHT = 7;
    /** Chaos: how far a mob looks for something to fight, and how often it re-picks. */
    public static final double CHAOS_RANGE = 16.0;
    public static final int CHAOS_RETARGET_TICKS = 100;
    /** Hostile mobs go for a nearby player this often; otherwise they fight other mobs. */
    public static final float CHAOS_PLAYER_CHANCE = 0.35F;

    /** Fewer monsters spawn on hostile moons, so each one is stronger and a few are far stronger. */
    public static final Set<String> HOSTILE = Set.of(HORDE, BABY_HORDE, ENDER, CHAOS, NS + "super_horde_moon",
        NS + "spider_moon", NS + "skeleton_horde_moon", NS + "super_skeleton_horde_moon", NS + "creeper_moon",
        "enhancedcelestials2defaultlunarevents:blood_moon",
        "enhancedcelestials2defaultlunarevents:super_blood_moon");
    public static final double ELITE_CHANCE = 0.08;

    public static boolean strengthens(String moon, boolean hostile, String type, String spawnType) {
        // Mutants and bosses are strong enough already.
        return moon != null && HOSTILE.contains(moon) && hostile && !type.startsWith("mutant")
            && (spawnType.equals("NATURAL") || spawnType.equals("REINFORCEMENT") || spawnType.equals("EVENT")
                || spawnType.equals("PATROL"));
    }

    private Rules() { }

    public static boolean blocksPeacefulSpawn(String moon, boolean hostile, String spawnType) {
        return moon != null && PEACEFUL.contains(moon) && hostile
            && (spawnType.equals("NATURAL") || spawnType.equals("PATROL"));
    }

    public static boolean buffsHorde(String moon, boolean zombie, String spawnType) {
        return HORDE.equals(moon) && zombie && !spawnType.equals("COMMAND") && !spawnType.equals("SPAWN_EGG");
    }

    /** 5:30am until the next moonrise; covers zombies loaded later in the day too. */
    public static boolean hordeBurnTime(long dayTime) {
        long time = Math.floorMod(dayTime, 24000L);
        return time >= HORDE_BURN_TICK || time < MOON_RISE_TICK;
    }

    public static boolean isHordeZombie(String type, boolean zombie) {
        return zombie || HORDE_ZOMBIES.contains(type) || HORDE_MUTANTS.contains(type);
    }

    /** After 5:30 the horde moon stops bringing zombies that would only burn at once. */
    public static boolean blocksLateHordeSpawn(String moon, boolean hordeZombie, String spawnType, long dayTime) {
        return HORDE.equals(moon) && hordeZombie && hordeBurnTime(dayTime)
            && (spawnType.equals("NATURAL") || spawnType.equals("REINFORCEMENT") || spawnType.equals("EVENT"));
    }

    public static boolean makesBaby(String moon, boolean eligible, String spawnType, double roll) {
        return BABY_HORDE.equals(moon) && eligible && roll < BABY_CHANCE
            && (spawnType.equals("NATURAL") || spawnType.equals("REINFORCEMENT") || spawnType.equals("EVENT"));
    }

    public static boolean blocksEnderShulker(String moon, String spawnType, int light) {
        return ENDER.equals(moon) && spawnType.equals("NATURAL") && light > SHULKER_MAX_LIGHT;
    }

    /** Mobs the Ender Moon brings (build.py ENDER); fresh ones are tagged and removed when the moon is over. */
    public static final Set<String> ENDER_MOBS = Set.of("minecraft:enderman", "minecraft:endermite",
        "minecraft:shulker", "unusualend:undead_enderling", "unusualend:ender_blob", "endergetic:charger_eetle",
        "endergetic:glider_eetle", "alexsmobs:enderiophage", "mutantmonsters:mutant_enderman");
    /** Moon-made spawns; null covers mobs added without finalizeSpawn, such as enderiophages bursting out of a host. */
    public static final Set<String> ENDER_MOON_SPAWNS = Set.of("NATURAL", "REINFORCEMENT", "MOB_SUMMONED", "EVENT");
    public static final int ENDER_WARNING_SECONDS = 60;

    public static boolean tagsEnderMob(String moon, String type, String spawnType) {
        return ENDER.equals(moon) && ENDER_MOBS.contains(type) && (spawnType == null || ENDER_MOON_SPAWNS.contains(spawnType));
    }

    /** Real seconds until the 7am moon set, given how many day ticks pass each second (Better Days varies it). */
    public static double secondsUntilSet(long dayTime, long dayTicksPerSecond) {
        if (dayTicksPerSecond <= 0) return Double.POSITIVE_INFINITY;
        return Math.floorMod(MOON_SET_TICK - dayTime, 24000L) / (double) dayTicksPerSecond;
    }

    public static boolean warnsEnderSet(long dayTime, long dayTicksPerSecond) {
        return secondsUntilSet(dayTime, dayTicksPerSecond) <= ENDER_WARNING_SECONDS;
    }

    public static boolean isChaos(String moon) {
        return CHAOS.equals(moon);
    }

    /** Moons rise at 7pm and set at 7am (vanilla tick 0 is 6am). */
    public static final long MOON_RISE_TICK = 13000L;
    public static final long MOON_SET_TICK = 1000L;
    /** EC2 runs a moon from night_start_time to tick 23999 of its day; this shift makes that end at 7am. */
    public static final long MOON_CLOCK_SHIFT = MOON_SET_TICK;
    /** The night_start_time the overworld dimension settings must use so moons rise at 7pm. */
    public static final long MOON_NIGHT_START = MOON_RISE_TICK - MOON_CLOCK_SHIFT;

    /** Day time as Enhanced Celestials should see it, so its fixed night window runs from 7pm to 7am. */
    public static long moonClock(long dayTime) {
        return Math.max(0L, dayTime - MOON_CLOCK_SHIFT);
    }
}
