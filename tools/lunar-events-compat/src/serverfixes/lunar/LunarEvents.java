package serverfixes.lunar;

import dev.corgitaco.enhancedcelestials2core.EnhancedCelestials;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server-side gameplay for lunar_events_compat moons that the Enhanced Celestials 2 datapack format cannot express.
 * Compiled against SRG-named Minecraft so every vanilla call is checked at build time.
 */
@Mod("lunar_events_compat")
public final class LunarEvents {
    /** Older builds only tagged shulkers; both tags still leave with the moon. */
    static final String SHULKER_TAG = "lunar_events_compat.ender_moon_shulker";
    static final String ENDER_TAG = "lunar_events_compat.ender_moon_mob";
    static final String HORDE_TAG = "lunar_events_compat.horde_zombie";
    static final Map<Entity, Long> HORDE_DEATHS = new WeakHashMap<>();
    static final UUID HEALTH_ID = UUID.fromString("5d1c7a52-5f0e-4a8e-9a43-6f2b0c1e7a01");
    static final UUID ARMOR_ID = UUID.fromString("5d1c7a52-5f0e-4a8e-9a43-6f2b0c1e7a02");
    static final UUID TOUGHNESS_ID = UUID.fromString("5d1c7a52-5f0e-4a8e-9a43-6f2b0c1e7a03");
    static final UUID DAMAGE_ID = UUID.fromString("5d1c7a52-5f0e-4a8e-9a43-6f2b0c1e7a04");
    static final UUID ELITE_HEALTH_ID = UUID.fromString("5d1c7a52-5f0e-4a8e-9a43-6f2b0c1e7a05");
    static final UUID ELITE_SPEED_ID = UUID.fromString("5d1c7a52-5f0e-4a8e-9a43-6f2b0c1e7a06");
    static final UUID ELITE_KNOCKBACK_ID = UUID.fromString("5d1c7a52-5f0e-4a8e-9a43-6f2b0c1e7a07");
    private static final float MAX_STRENGTHENED_HEALTH = 100.0F;
    static final Map<Level, String> MOONS = new WeakHashMap<>();
    static final Map<Level, EnderState> ENDER_STATES = new WeakHashMap<>();

    static final class EnderState {
        String moon = "";
        long lastDayTime = -1;
        boolean warned;
        long cleanupAt = -1;
    }

    public LunarEvents() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    /** Current lunar event id or null; refreshed once a second per level. */
    public static String moon(Level level) {
        if (level == null || level.m_5776_()) return null;
        String id = MOONS.get(level);
        if (id == null) {
            id = lookup(level);
            MOONS.put(level, id);
        }
        return id.isEmpty() ? null : id;
    }

    static String lookup(Level level) {
        try {
            return EnhancedCelestials.lunarForecastWorldData(level)
                .flatMap(forecast -> forecast.currentLunarEventHolder().m_203543_())
                .map(key -> key.m_135782_().toString())
                .orElse("");
        } catch (RuntimeException e) {
            return "";
        }
    }

    static String typeId(Entity entity) {
        return String.valueOf(EntityType.m_20613_(entity.m_6095_()));
    }

    @SubscribeEvent
    public void onLevelTick(TickEvent.LevelTickEvent event) {
        Level level = event.level;
        if (event.phase != TickEvent.Phase.END || level.m_5776_()) return;
        long time = level.m_46467_();
        if (time % 10 == 0 && level instanceof ServerLevel server) burnHorde(server, time);
        if (time % 20 != 0) return;
        String moon = lookup(level);
        MOONS.put(level, moon);
        if (level instanceof ServerLevel server) trackEnderMoon(server, moon, time);
    }

    /** At 5:30am every horde zombie bursts into flames, then dies two seconds later. */
    static void burnHorde(ServerLevel level, long time) {
        if (!Rules.hordeBurnTime(level.m_46468_())) return;
        List<Mob> burning = new ArrayList<>();
        for (Entity entity : level.m_8583_())
            if (entity instanceof Mob mob && mob.m_6084_() && mob.m_19880_().contains(HORDE_TAG)) burning.add(mob);
        for (Mob mob : burning) {
            Long death = HORDE_DEATHS.get(mob);
            if (death == null) {
                HORDE_DEATHS.put(mob, time + Rules.HORDE_BURN_SECONDS * 20L);
                mob.m_20254_(Rules.HORDE_BURN_SECONDS);
            } else if (time >= death) {
                // Still alight when it dies, so mutant zombies cannot get back up.
                mob.m_20254_(Rules.HORDE_BURN_SECONDS * 5);
                mob.m_6074_();
            }
        }
    }

    /** Warns a minute before the Ender Moon sets, then sends every mob it brought back to the void. */
    static void trackEnderMoon(ServerLevel level, String moon, long time) {
        EnderState state = ENDER_STATES.computeIfAbsent(level, key -> new EnderState());
        long dayTime = level.m_46468_();
        boolean ender = Rules.ENDER.equals(moon);
        if (ender) {
            long rate = state.lastDayTime < 0 ? 0 : dayTime - state.lastDayTime;
            if (!state.warned && rate > 0 && rate < 1000 && Rules.warnsEnderSet(dayTime, rate)) {
                warn(level);
                state.warned = true;
            }
        } else if (Rules.ENDER.equals(state.moon)) {
            // A moon cut short (/time set, /ec commands) still gets its full minute of warning.
            if (!state.warned) warn(level);
            state.cleanupAt = state.warned ? time : time + Rules.ENDER_WARNING_SECONDS * 20L;
            state.warned = false;
        }
        state.moon = moon;
        state.lastDayTime = dayTime;
        if (state.cleanupAt >= 0 && time >= state.cleanupAt && !ender) {
            state.cleanupAt = -1;
            List<Entity> leaving = new ArrayList<>();
            for (Entity entity : level.m_8583_()) if (isEnderMoonMob(entity)) leaving.add(entity);
            leaving.forEach(Entity::m_146870_);
        }
    }

    static void warn(ServerLevel level) {
        Component message = Component.m_237113_("The Ender Moon is fading... its creatures return to the void in "
            + Rules.ENDER_WARNING_SECONDS + " seconds.").m_130940_(ChatFormatting.DARK_PURPLE);
        for (ServerPlayer player : level.m_6907_()) player.m_213846_(message);
    }

    static boolean isEnderMoonMob(Entity entity) {
        return entity.m_19880_().contains(ENDER_TAG) || entity.m_19880_().contains(SHULKER_TAG);
    }

    @SubscribeEvent
    public void onFinalizeSpawn(MobSpawnEvent.FinalizeSpawn event) {
        Mob mob = event.getEntity();
        Level level = mob.m_9236_();
        String moon = moon(level);
        if (moon == null) return;
        String spawnType = event.getSpawnType().name();
        if (Rules.blocksPeacefulSpawn(moon, mob instanceof Enemy, spawnType)) {
            event.setSpawnCancelled(true);
            return;
        }
        if (Rules.blocksLateHordeSpawn(moon, Rules.isHordeZombie(typeId(mob), mob instanceof Zombie), spawnType,
                level.m_46468_())) {
            event.setSpawnCancelled(true);
            return;
        }
        // Horde zombies get their own health buff below; elites still stack on top of it.
        if (Rules.strengthens(moon, mob instanceof Enemy, typeId(mob), spawnType)
                && mob.m_21233_() <= MAX_STRENGTHENED_HEALTH) {
            strengthen(mob, moon, mob.m_217043_().m_188500_() < Rules.ELITE_CHANCE);
        }
        if (Rules.buffsHorde(moon, mob instanceof Zombie || Rules.HORDE_ZOMBIES.contains(typeId(mob)), spawnType)) {
            buffHordeZombie(mob);
        } else if (Rules.makesBaby(moon, mob instanceof Enemy || mob instanceof AgeableMob, spawnType,
                mob.m_217043_().m_188500_())) {
            mob.m_6863_(true);
        } else if (mob instanceof Shulker && Rules.blocksEnderShulker(moon, spawnType, level.m_46803_(mob.m_20183_()))) {
            event.setSpawnCancelled(true);
        }
    }

    static void strengthen(Mob mob, String moon, boolean elite) {
        AttributeModifier.Operation base = AttributeModifier.Operation.MULTIPLY_BASE;
        boolean horde = Rules.HORDE.equals(moon) && mob instanceof Zombie;
        if (!horde) {
            addModifier(mob, Attributes.f_22276_, HEALTH_ID, "Moon health", Rules.BABY_HORDE.equals(moon) ? 0.5 : 1.0, base);
            addModifier(mob, Attributes.f_22284_, ARMOR_ID, "Moon armor", 4.0, AttributeModifier.Operation.ADDITION);
        }
        addModifier(mob, Attributes.f_22281_, DAMAGE_ID, "Moon damage", elite ? 1.0 : 0.35, base);
        if (elite) {
            addModifier(mob, Attributes.f_22276_, ELITE_HEALTH_ID, "Elite health", 2.0, base);
            addModifier(mob, Attributes.f_22279_, ELITE_SPEED_ID, "Elite speed", 0.15, base);
            addModifier(mob, Attributes.f_22278_, ELITE_KNOCKBACK_ID, "Elite knockback resistance", 0.6,
                AttributeModifier.Operation.ADDITION);
            // The glow marks an elite without naming it, which would stop it despawning and brawling.
            mob.m_7292_(new MobEffectInstance(MobEffects.f_19619_, -1, 0, false, false));
        }
        mob.m_21153_(mob.m_21233_());
    }

    static void buffHordeZombie(Mob mob) {
        addModifier(mob, Attributes.f_22276_, HEALTH_ID, "Horde Moon health", 1.0, AttributeModifier.Operation.MULTIPLY_BASE);
        addModifier(mob, Attributes.f_22284_, ARMOR_ID, "Horde Moon armor", 6.0, AttributeModifier.Operation.ADDITION);
        addModifier(mob, Attributes.f_22285_, TOUGHNESS_ID, "Horde Moon toughness", 2.0, AttributeModifier.Operation.ADDITION);
        mob.m_21153_(mob.m_21233_());
    }

    static void addModifier(Mob mob, Attribute attribute, UUID id, String name, double amount, AttributeModifier.Operation op) {
        AttributeInstance instance = mob.m_21051_(attribute);
        if (instance != null && instance.m_22111_(id) == null)
            instance.m_22125_(new AttributeModifier(id, name, amount, op));
    }

    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        Level level = event.getLevel();
        if (level.m_5776_() || !(event.getEntity() instanceof Mob mob)) return;
        // Ender Moon mobs in unloaded chunks (many never despawn) leave as soon as their chunk loads again.
        boolean ender = Rules.ENDER.equals(moon(level));
        if (!ender && isEnderMoonMob(mob)) {
            event.setCanceled(true);
            return;
        }
        if (ender && !event.loadedFromDisk() && !mob.m_8077_() && Rules.tagsEnderMob(Rules.ENDER, typeId(mob),
                mob.getSpawnType() == null ? null : mob.getSpawnType().name()))
            mob.m_20049_(ENDER_TAG);
        // Every zombie that arrives during a horde night is marked; named ones are someone's pets.
        if (Rules.HORDE.equals(moon(level)) && !event.loadedFromDisk() && !mob.m_8077_()
                && Rules.isHordeZombie(typeId(mob), mob instanceof Zombie))
            mob.m_20049_(HORDE_TAG);
        if (!canBrawl(mob)) return;
        mob.f_21346_.m_25352_(0, new ChaosTargetGoal(mob));
        // Mobs with no attack of their own (most animals) get a simple melee so every mob can fight.
        if (mob instanceof PathfinderMob pathfinder && !hasOwnAttack(mob) && !brainDriven(mob))
            mob.f_21345_.m_25352_(0, new ChaosBrawlGoal(pathfinder));
    }

    // Victims hit back at whatever hurt them, even mobs that normally never retaliate.
    @SubscribeEvent
    public void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof Mob victim) || !(event.getSource().m_7639_() instanceof LivingEntity attacker)) return;
        if (attacker == victim || victim.m_9236_().m_5776_() || !Rules.isChaos(moon(victim.m_9236_()))) return;
        if (!canBrawl(victim) || !isValidVictim(attacker)) return;
        LivingEntity current = victim.m_5448_();
        if (current == null || !current.m_6084_() || current instanceof Player) setChaosTarget(victim, attacker);
    }

    /** Mobs that may start fights: not pets, villagers, player-built golems or named mobs. */
    static boolean canBrawl(Mob mob) {
        if (!mob.m_6084_() || mob.m_21525_() || mob.m_8077_() || mob instanceof Npc) return false;
        if (mob instanceof OwnableEntity owned && owned.m_21805_() != null) return false;
        return !(mob instanceof AbstractGolem) || (mob instanceof IronGolem golem && !golem.m_28876_());
    }

    static boolean isValidVictim(LivingEntity entity) {
        if (!entity.m_6084_()) return false;
        if (entity instanceof Player player) return !player.m_7500_() && !player.m_5833_();
        return entity instanceof Mob mob && canBrawl(mob);
    }

    static boolean hasOwnAttack(Mob mob) {
        if (mob instanceof RangedAttackMob) return true;
        for (WrappedGoal wrapped : mob.f_21345_.m_148105_()) {
            Object goal = wrapped.m_26015_();
            if (goal instanceof MeleeAttackGoal || goal instanceof RangedAttackGoal || goal instanceof RangedBowAttackGoal
                || goal instanceof RangedCrossbowAttackGoal || goal instanceof ChaosBrawlGoal) return true;
        }
        return false;
    }

    /** Brain-AI mobs (piglins, hoglins, frogs...) move through their brain, not goals. */
    static boolean brainDriven(Mob mob) {
        return mob.m_6274_().m_21876_(MemoryModuleType.f_26370_, MemoryStatus.REGISTERED);
    }

    /** Nearest fight for this mob: usually another mob, sometimes a nearby player. */
    static LivingEntity pickVictim(Mob mob) {
        List<LivingEntity> nearby = mob.m_9236_().m_6443_(LivingEntity.class, mob.m_20191_().m_82400_(Rules.CHAOS_RANGE),
            other -> other != mob && isValidVictim(other) && mob.m_6779_(other));
        LivingEntity nearestPlayer = null, nearestMob = null;
        Comparator<LivingEntity> byDistance = Comparator.comparingDouble(mob::m_20280_);
        for (LivingEntity other : nearby) {
            if (other instanceof Player) {
                if (nearestPlayer == null || byDistance.compare(other, nearestPlayer) < 0) nearestPlayer = other;
            } else if (nearestMob == null || byDistance.compare(other, nearestMob) < 0) {
                nearestMob = other;
            }
        }
        if (nearestPlayer != null && (nearestMob == null || mob.m_217043_().m_188501_() < Rules.CHAOS_PLAYER_CHANCE))
            return nearestPlayer;
        return nearestMob;
    }

    static void setChaosTarget(Mob mob, LivingEntity victim) {
        mob.m_6710_(victim);
        if (mob.m_6274_().m_21876_(MemoryModuleType.f_26372_, MemoryStatus.REGISTERED))
            mob.m_6274_().m_21879_(MemoryModuleType.f_26372_, victim);
        if (mob instanceof NeutralMob neutral) {
            neutral.m_6925_(victim.m_20148_());
            neutral.m_6825_();
        }
    }
}
