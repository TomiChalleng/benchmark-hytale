package io.github.tomichalleng.benchmark.agent.systems;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Class names are real systems of the stable server (0.7.7). */
class SubsystemGroupsTest {

    private static final String HYTALE = "com.hypixel.hytale.";

    @Test
    void npcSystemsAreAi() {
        assertEquals("ai", SubsystemGroups.groupOf(HYTALE + "server.npc.systems.SteeringSystem"));
        assertEquals("ai", SubsystemGroups.groupOf(HYTALE + "server.npc.systems.RoleSystems$Inner"));
        assertEquals("ai", SubsystemGroups.groupOf(HYTALE + "server.flock.FlockSystems"));
    }

    @Test
    void aSystemOfEachGroupIsClassified() {
        assertEquals("physics", SubsystemGroups.groupOf(HYTALE + "server.core.modules.physics.systems.GenericVelocityInstructionSystem"));
        assertEquals("chunks", SubsystemGroups.groupOf(HYTALE + "server.core.universe.world.storage.component.ChunkUnloadingSystem"));
        assertEquals("network", SubsystemGroups.groupOf(HYTALE + "server.core.modules.entity.tracker.EntityTrackerSystems$SendPackets"));
        assertEquals("entities", SubsystemGroups.groupOf(HYTALE + "server.core.modules.entity.item.ItemMergeSystem"));
        assertEquals("other", SubsystemGroups.groupOf(HYTALE + "server.core.modules.time.TimeSystem"));
        assertTrue(SubsystemGroups.isKnown(HYTALE + "server.core.modules.time.TimeSystem"));
    }

    @Test
    void theMostSpecificEntryWins() {
        // modules.entity is "entities", but this one system of it sends packets.
        assertEquals("network", SubsystemGroups.groupOf(HYTALE + "server.core.modules.entity.player.NetworkTickSystem"));
        assertEquals("entities", SubsystemGroups.groupOf(HYTALE + "server.core.modules.entity.player.PlayerSystems$Inner"));
    }

    @Test
    void anUnknownSystemGoesToOther() {
        assertEquals("other", SubsystemGroups.groupOf("com.example.mod.FooSystem"));
        assertFalse(SubsystemGroups.isKnown("com.example.mod.FooSystem"));
    }

    @Test
    void anEntryMatchesOnlyWholeNames() {
        assertFalse(SubsystemGroups.isKnown(HYTALE + "server.npcextra.FooSystem"));
        // Not NetworkTickSystem: it falls back to its package's group.
        assertEquals("entities", SubsystemGroups.groupOf(HYTALE + "server.core.modules.entity.player.NetworkTickSystemExtra"));
    }

    @Test
    void theGroupsAreTheDesignOnes() {
        assertEquals(java.util.List.of("ai", "physics", "chunks", "network", "entities", "other"), SubsystemGroups.GROUPS);
    }
}
