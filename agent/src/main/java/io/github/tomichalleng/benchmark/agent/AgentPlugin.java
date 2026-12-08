package io.github.tomichalleng.benchmark.agent;

import com.hypixel.hytale.common.util.java.ManifestUtil;
import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.event.events.BootEvent;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import io.github.tomichalleng.benchmark.agent.gc.GcProbe;
import io.github.tomichalleng.benchmark.agent.gc.JmxGcSource;
import io.github.tomichalleng.benchmark.agent.memory.JmxMemorySource;
import io.github.tomichalleng.benchmark.agent.memory.MemoryProbe;
import io.github.tomichalleng.benchmark.agent.players.HytalePlayerServer;
import io.github.tomichalleng.benchmark.agent.probe.WindowProbe;
import io.github.tomichalleng.benchmark.agent.systems.JmxGcPauses;
import io.github.tomichalleng.benchmark.agent.systems.SystemTimingsProbe;
import io.github.tomichalleng.benchmark.agent.threads.JmxThreadCpu;
import io.github.tomichalleng.benchmark.agent.threads.ThreadCpuProbe;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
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
        // The probes, in the order their metrics appear in the result.
        List<WindowProbe> probes = List.of(
                new GcProbe(new JmxGcSource()),
                new SystemTimingsProbe(new HytaleSystemTimings(), new JmxGcPauses()),
                new ThreadCpuProbe(new JmxThreadCpu(), scheduler),
                new MemoryProbe(new JmxMemorySource()));
        AgentFlow flow = new AgentFlow(config.get(), new HytaleTickSource(), probes, new HytaleWorldProbe(),
                new HytaleChunkWorld(), new HytalePlayerServer(), this::stopServer, scheduler, version);
        getEventRegistry().register(BootEvent.class, event -> flow.onServerBooted());
    }

    private void stopServer() {
        HytaleServer.get().shutdownServer();
    }
}
