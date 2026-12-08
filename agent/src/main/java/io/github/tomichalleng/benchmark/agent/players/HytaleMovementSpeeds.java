package io.github.tomichalleng.benchmark.agent.players;

import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementConfig;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import io.github.tomichalleng.benchmark.agent.TickSourceErrors;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The default world's player speeds: the movement configuration its gameplay configuration names
 * ({@code GameplayConfig.getPlayerConfig().getMovementConfigIndex()}), as {@code MovementManager}
 * reads it for every player.
 */
public final class HytaleMovementSpeeds {

    private static final long READ_TIMEOUT_SECONDS = 10;

    private HytaleMovementSpeeds() {
    }

    /** @throws IllegalStateException saying why the speeds cannot be read */
    public static MovementSpeeds read() {
        World world;
        try {
            world = Universe.get().getWorld(World.DEFAULT);
        } catch (RuntimeException | LinkageError e) {
            throw new IllegalStateException(TickSourceErrors.describe(e), e);
        }
        if (world == null) {
            throw new IllegalStateException("world '" + World.DEFAULT + "' not found");
        }
        try {
            return CompletableFuture.supplyAsync(() -> {
                int index = world.getGameplayConfig().getPlayerConfig().getMovementConfigIndex();
                MovementConfig config = MovementConfig.getAssetMap().getAsset(index);
                if (config == null) {
                    throw new IllegalStateException("no movement configuration at index " + index);
                }
                return MovementSpeeds.of(config.getBaseSpeed(), config.getForwardRunSpeedMultiplier(),
                        config.getForwardSprintSpeedMultiplier(), config.getHorizontalFlySpeed());
            }, world).get(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new IllegalStateException("the world thread did not answer within " + READ_TIMEOUT_SECONDS + " s", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("reading the movement speeds failed: "
                    + TickSourceErrors.describe(e.getCause()), e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while reading the movement speeds", e);
        } catch (RuntimeException | LinkageError e) {
            throw new IllegalStateException(TickSourceErrors.describe(e), e);
        }
    }
}
