package io.github.tomichalleng.benchmark.agent.systems;

import java.util.List;
import java.util.Map;

/**
 * Which subsystem each of the server's systems belongs to (plan 2 design, 5.3).
 *
 * <p>The table was built by reading the systems of the stable server (0.7.7). Each entry is a
 * package or a class; the longest entry that matches a whole part of the class name wins, so a
 * class can be taken out of its package's group. A system that matches no entry goes to
 * {@code other}, and the probe lists it in the result's notes, so the table can be kept up to date.
 */
public final class SubsystemGroups {

    /** The groups, in report order. */
    public static final List<String> GROUPS = List.of("ai", "physics", "chunks", "network", "entities", "other");

    private static final String HYTALE = "com.hypixel.hytale.";
    private static final String PLAYER = "server.core.modules.entity.player.";

    private static final Map<String, String> TABLE = Map.ofEntries(
            // ai: creatures' behaviour, their flocks, their paths and their spawning.
            entry("server.npc", "ai"),
            entry("server.flock", "ai"),
            entry("server.spawning", "ai"),
            entry("builtin.npccombatactionevaluator", "ai"),
            entry("builtin.path", "ai"),
            // physics: velocities, collisions, knockback and projectiles.
            entry("server.core.modules.physics", "physics"),
            entry("server.core.modules.collision", "physics"),
            entry("server.core.modules.entity.hitboxcollision", "physics"),
            entry("server.core.modules.entity.repulsion", "physics"),
            entry("server.core.modules.projectile", "physics"),
            entry("server.core.modules.entity.LegacyProjectileSystems", "physics"),
            entry("server.core.entity.knockback", "physics"),
            entry(PLAYER + "KnockbackPredictionSystems", "physics"),
            // chunks: loading, saving, unloading and generating chunks, and the blocks in them.
            entry("server.core.universe.world.chunk", "chunks"),
            entry("server.core.universe.world.storage", "chunks"),
            entry("server.core.universe.world.system.WorldPregenerateSystem", "chunks"),
            entry("server.worldgen", "chunks"),
            entry("server.core.modules.block", "chunks"),
            entry("server.core.modules.blockhealth", "chunks"),
            entry("server.core.modules.blockanimation", "chunks"),
            entry("builtin.blocktick", "chunks"),
            entry("builtin.fluid", "chunks"),
            // network: what each player is sent (chunks, entities, inventory, time) and the connection.
            entry(PLAYER + "NetworkTickSystem", "network"),
            entry(PLAYER + "PlayerConnectionFlushSystem", "network"),
            entry(PLAYER + "PlayerPingSystem", "network"),
            entry(PLAYER + "PlayerChunkTrackerSystems", "network"),
            entry(PLAYER + "ChunkTracker", "network"),
            entry(PLAYER + "PlayerSendInventorySystem", "network"),
            entry("server.core.modules.entity.tracker", "network"),
            entry("server.core.modules.serverplayerlist", "network"),
            entry("server.core.modules.time.TimePacketSystem", "network"),
            // entities: every other entity system, items and players included (the items scenario
            // judges this group, design 5.7).
            entry("server.core.modules.entity", "entities"),
            entry("server.core.entity", "entities"),
            entry("server.core.modules.entitystats", "entities"),
            entry("server.core.modules.entityui", "entities"),
            entry("server.core.modules.interaction", "entities"),
            entry("server.core.universe.system", "entities"),
            entry("server.core.inventory", "entities"),
            entry("builtin.mounts", "entities"),
            // other, known: the ECS engine itself, game time, migrations and the gameplay plugins.
            entry("component", "other"),
            entry("server.core.modules.time", "other"),
            entry("server.core.modules.migrations", "other"),
            entry("server.core.universe.system.WorldConfigSaveSystem", "other"),
            entry("builtin", "other"));

    private SubsystemGroups() {
    }

    private static Map.Entry<String, String> entry(String nameAfterHytale, String group) {
        return Map.entry(HYTALE + nameAfterHytale, group);
    }

    /** The group of a system, by its class name ({@code Class.getName()}); {@code other} if unknown. */
    public static String groupOf(String systemClassName) {
        String entry = longestEntry(systemClassName);
        return entry == null ? "other" : TABLE.get(entry);
    }

    /** Whether the table has an entry for this system; unknown ones are listed in the notes. */
    public static boolean isKnown(String systemClassName) {
        return longestEntry(systemClassName) != null;
    }

    private static String longestEntry(String className) {
        String best = null;
        for (String entry : TABLE.keySet()) {
            if (matches(className, entry) && (best == null || entry.length() > best.length())) {
                best = entry;
            }
        }
        return best;
    }

    /** The entry is the whole name, or a whole package or class at its start (followed by '.' or '$'). */
    private static boolean matches(String className, String entry) {
        if (!className.startsWith(entry)) {
            return false;
        }
        if (className.length() == entry.length()) {
            return true;
        }
        char next = className.charAt(entry.length());
        return next == '.' || next == '$';
    }
}
