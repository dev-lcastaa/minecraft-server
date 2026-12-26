package serverfixes.overhaul;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

/** config/pack_overhaul_compat-common.toml */
final class PackConfig {
    static final ForgeConfigSpec SPEC;
    static final ForgeConfigSpec.BooleanValue OTHER_PLAYERS_DOGS;
    static final ForgeConfigSpec.IntValue BACKROOMS_GENERATION;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        OTHER_PLAYERS_DOGS = builder.comment("Allow players to carry each other's Doggy Talents dogs with Carry On.")
            .define("carryOtherPlayersDogs", true);
        BACKROOMS_GENERATION = builder.comment(
                "Raise this number to reset every Backrooms level at the next server start.",
                "The old levels are moved to <world>/backrooms-backups and new layouts are generated.")
            .defineInRange("backroomsGeneration", 0, 0, Integer.MAX_VALUE);
        SPEC = builder.build();
    }

    private PackConfig() { }

    static void register() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, SPEC);
    }
}
