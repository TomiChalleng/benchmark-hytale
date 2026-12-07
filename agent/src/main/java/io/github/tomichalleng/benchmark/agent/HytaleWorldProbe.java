package io.github.tomichalleng.benchmark.agent;

import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import java.util.OptionalLong;

/** Reads the default world's seed from the server (decision 0002, Q3). */
public final class HytaleWorldProbe implements WorldProbe {

    @Override
    public OptionalLong defaultWorldSeed() {
        World world = Universe.get().getWorld(World.DEFAULT);
        return world == null ? OptionalLong.empty() : OptionalLong.of(world.getWorldConfig().getSeed());
    }
}
