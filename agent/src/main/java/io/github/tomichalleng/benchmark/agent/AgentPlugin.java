package io.github.tomichalleng.benchmark.agent;

import com.hypixel.hytale.common.util.java.ManifestUtil;
import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.event.events.BootEvent;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkCoord;
import io.github.tomichalleng.benchmark.agent.chunks.ChunkWorld;
import java.io.IOException;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * The Hytale plugin. Without {@code -Dbenchmark.config} it does nothing, so it is
 * harmless in a normal server. With it, it runs the scenario once the server has booted.
 */
public final class AgentPlugin extends JavaPlugin {

    public AgentPlugin(JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        Optional<AgentConfig> config;
        try {
            config = AgentConfig.fromSystemProperty();
        } catch (IOException e) {
            // Without a valid configuration there is nowhere to write a result: stop the
            // server at boot, so the orchestrator fails at once and points to server.log.
            getLogger().at(Level.SEVERE).withCause(e).log("benchmark agent: " + e.getMessage());
            getEventRegistry().register(BootEvent.class, event -> stopServer());
            return;
        }
        if (config.isEmpty()) {
            return; // not started by the orchestrator
        }
        SystemScheduler scheduler = new SystemScheduler(error -> {
            getLogger().at(Level.SEVERE).withCause(error).log("benchmark agent: a task failed");
            stopServer();
        });
        String version = Objects.requireNonNullElse(ManifestUtil.getVersion(), "unknown");
        AgentFlow flow = new AgentFlow(config.get(), new HytaleTickSource(), new HytaleWorldProbe(), NOT_YET,
                this::stopServer, scheduler, version);
        getEventRegistry().register(BootEvent.class, event -> flow.onServerBooted());
    }

    /** Placeholder until the server's chunk API is wired in: chunks-generation fails with a clear error. */
    private static final ChunkWorld NOT_YET = new ChunkWorld() {
        @Override
        public CompletableFuture<?> request(ChunkCoord chunk) {
            throw new UnsupportedOperationException("chunks-generation is not wired to the server in this build yet");
        }

        @Override
        public long generatedChunks() {
            throw new UnsupportedOperationException("chunks-generation is not wired to the server in this build yet");
        }
    };

    private void stopServer() {
        HytaleServer.get().shutdownServer();
    }
}
