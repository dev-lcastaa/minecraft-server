import serverfixes.lunar.Rules;

class BehaviorTest {
    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }

    public static void main(String[] args) {
        check(Rules.blocksPeacefulSpawn(Rules.NS + "peaceful_moon", true, "NATURAL"), "Peaceful blocks natural hostiles");
        check(Rules.blocksPeacefulSpawn("enhancedcelestials2defaultlunarevents:harvest_moon", true, "PATROL"), "Harvest blocks patrols");
        check(!Rules.blocksPeacefulSpawn(Rules.NS + "peaceful_moon", true, "SPAWNER"), "Spawners still work");
        check(!Rules.blocksPeacefulSpawn(Rules.NS + "peaceful_moon", false, "NATURAL"), "Animals still spawn");
        check(!Rules.blocksPeacefulSpawn(null, true, "NATURAL"), "No moon, no blocking");
        check(Rules.buffsHorde(Rules.HORDE, true, "NATURAL") && !Rules.buffsHorde(Rules.HORDE, true, "SPAWN_EGG"), "Horde buffs");
        check(Rules.makesBaby(Rules.BABY_HORDE, true, "NATURAL", 0.5) && !Rules.makesBaby(Rules.BABY_HORDE, true, "NATURAL", 0.9),
            "Baby Horde 85%");
        check(Rules.blocksEnderShulker(Rules.ENDER, "NATURAL", 12) && !Rules.blocksEnderShulker(Rules.ENDER, "NATURAL", 3),
            "Ender shulkers only in the dark");
        check(Rules.isChaos(Rules.CHAOS) && !Rules.isChaos(Rules.HORDE), "Chaos detection");
        String phage = "alexsmobs:enderiophage";
        check(Rules.tagsEnderMob(Rules.ENDER, phage, "NATURAL") && Rules.tagsEnderMob(Rules.ENDER, phage, null),
            "Ender Moon spawns and phage offspring are tagged");
        check(!Rules.tagsEnderMob(Rules.ENDER, phage, "SPAWN_EGG") && !Rules.tagsEnderMob(Rules.HORDE, phage, "NATURAL")
            && !Rules.tagsEnderMob(Rules.ENDER, "minecraft:zombie", "NATURAL"), "Only Ender Moon ender mobs are tagged");
        check(!Rules.warnsEnderSet(10 * 24000L + 18000, 7) && !Rules.warnsEnderSet(11 * 24000L + 1000 - 500, 7)
            && Rules.warnsEnderSet(11 * 24000L + 1000 - 400, 7), "Warns a real minute before the 7am set");
        check(!Rules.warnsEnderSet(24000L + 1000, 0), "Frozen time never warns");
        check(Rules.CHAOS_PLAYER_CHANCE < 0.5F, "Chaos mobs mostly fight each other");
        long day = 10 * 24000L;
        long start = Rules.MOON_NIGHT_START, end = 23999L;
        check(Rules.moonClock(day + 12999) < day + start, "No moon before 7pm");
        check(Rules.moonClock(day + 13000) == day + start, "Moon rises at 7pm");
        check(Rules.moonClock(day + 18000) > day + start, "Moon at midnight");
        check(Rules.moonClock(day + 24999) == day + end, "Moon still up at 6:59am");
        check(Rules.moonClock(day + 25000) == day + 24000, "Moon set at 7am, next day's schedule");
        check(Rules.moonClock(day + 6000) < day + start, "No moon at noon");
        check(Rules.moonClock(500) == 0, "World start never goes negative");
        check(!Rules.hordeBurnTime(day + 23499) && Rules.hordeBurnTime(day + 23500) && Rules.hordeBurnTime(day + 6000)
            && !Rules.hordeBurnTime(day + 13000) && !Rules.hordeBurnTime(day + 18000), "Horde burns from 5:30am");
        check(Rules.isHordeZombie("mutantmore:mutant_frozen_zombie", false) && Rules.isHordeZombie("x:y", true)
            && !Rules.isHordeZombie("minecraft:skeleton", false), "What counts as a horde zombie");
        check(Rules.blocksLateHordeSpawn(Rules.HORDE, true, "NATURAL", day + 23600)
            && !Rules.blocksLateHordeSpawn(Rules.HORDE, true, "SPAWN_EGG", day + 23600)
            && !Rules.blocksLateHordeSpawn(Rules.HORDE, true, "NATURAL", day + 18000)
            && !Rules.blocksLateHordeSpawn(Rules.CHAOS, true, "NATURAL", day + 23600), "No new horde zombies after 5:30");
        System.out.println("Lunar rules behave as specified");
    }
}
