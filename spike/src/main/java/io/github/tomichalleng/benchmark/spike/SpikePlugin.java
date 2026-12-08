package io.github.tomichalleng.benchmark.spike;

import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.event.events.BootEvent;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;

/** Throwaway spike: once the server has booted, runs {@link SpikeRun} on its own thread, then shuts the server down. */
public final class SpikePlugin extends JavaPlugin {

    public SpikePlugin(JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        getEventRegistry().register(BootEvent.class, event -> {
            Thread thread = new Thread(new SpikeRun(() -> HytaleServer.get().shutdownServer()), "spike-run");
            thread.start();
        });
    }
}
