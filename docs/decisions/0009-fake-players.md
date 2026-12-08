# 0009: Fake players through a fake connection

- **Date:** 2026-12-08
- **Status:** feasibility confirmed by a throwaway spike on the user's laptop (server 0.7.7); decided by the user to start plan 2 with it. Plan 2 builds the real fake player, with tests.
- **Source:** stable branch of the server source (`release`, decision 0002). Paths are relative to `HytaleServer/`. This note cites class and method names only.

## Context

Design risk 1: can fake players that load chunks be created through the plugin API? Decision 0002 (Q6) found that it "looks feasible"; nobody had tried. Plan 2 needs players for the `network`, `chunks-loading`, `ai` and `entities` scenarios and for the combined ones, so the user chose to answer the question with a spike before designing plan 2 (option A, 2026-12-08). Yardstick and Meterstick, the research benchmarks for Minecraft-like games, are also built around emulated players (`docs/research/how-established-benchmarks-work.md`, [5][6]).

## How a real player joins (stable server)

- `Universe.addPlayer(ChannelConnection, String language, ProtocolVersion, PlayerAuthentication, int viewRadiusChunks)` (`CoreServer/.../server/core/universe/Universe.java`) does the whole join: it creates the `GamePacketHandler`, the `PlayerRef` and `ChunkTracker` components, loads the player's data, dispatches `PlayerConnectEvent` and calls `World.addPlayer`.
- `ChannelConnection` (`Protocol/.../protocol/io/ChannelConnection.java`) is an interface. Its `setupAuxiliaryChannels` registers one connection per extra `NetworkChannel` (`Chunks`, `WorldMap`, `Voice`); `setChannelHandler` gives it the `ConnectionHandler` whose `handle(ToServerPacket)` takes what the client sends.
- The client must do its part: `World.addPositionedPlayer` waits up to 30 s for `ClientReady` with `readyForChunks` (after the server's `JoinWorld`); then the player waits for `ClientReady` with `readyForGameplay`, after which the server sends a `ClientTeleport` that the client must acknowledge with a `ClientMovement` carrying a `TeleportAck` and the same position (`GamePacketHandler.handle(ClientReady)`, `handle(ClientMovement)`, `TeleportAckTracker`).
- Movement is client-authoritative: `GamePacketHandler.handle(ClientMovement)` queues the client's absolute position as `PlayerInput.AbsoluteMovement` after basic checks (safe position and direction); there are no movement-speed checks.
- `PacketHandler.write` sends most packets as a `CachedPacket` (`Protocol/.../protocol/CachedPacket.java`): the packet is serialized at once and `getPacketType()` keeps its original class. Generated packet classes have static readers over the serialized bytes (for example `ClientTeleport.getTeleportId(MemorySegment)`).
- The chunk send rate depends on the client's address (`ChunkTracker.setDefaultMaxSectionsPerSecond`, `PacketHandler.isLocalConnection` and `isLANConnection`): 2560 sections per second for a local client, 1280 on a LAN, 360 otherwise.
- The protocol version a client must present is `ProtocolSettings.PROTOCOL_CRC`.

## The spike

A plugin, built only against the public API, added fake players with `Universe.addPlayer` and a `ChannelConnection` of its own that answered like a client: `ClientReady` for chunks when `JoinWorld` arrived, `ClientReady` for gameplay once the join completed, an acknowledgement for each `ClientTeleport`, and then one `ClientMovement` with an absolute position every 33 ms, flying in a straight line 40 blocks above the spawn point. It presented a public test address (TEST-NET-3), so the server treated it as a player on the internet. World `chunks-generation-all-on` (everything on), on tmpfs, `-Xms8G -Xmx8G`; the laptop was not prepared (one run, figures indicative only).

| Phase | Ticks (mean / p95 / max) | Ticks per second | Chunks generated | Entities | World idle |
|---|---|---|---|---|---|
| No players, 20 s | 0.57 / 0.75 / 52.6 ms | 30.7 | 0 | 1 | yes |
| 1 player standing, 20 s (right after joining) | 27.1 / 121.6 / 269.2 ms | 22.5 | 544 | 223 | no |
| 1 player flying at 20 blocks/s, 60 s | 12.7 / 23.1 / 170.4 ms | 29.5 | 999 | 346 | no |
| 10 players flying apart at 20 blocks/s, 60 s | 98.8 / 186.6 / 485.0 ms | 10.1 | 3361 | 1633 | no |
| Players removed, 10 s | 28.7 / 76.5 / 260.8 ms | 24.5 | 479 | 2 | yes |

Answers:

1. **Join:** every fake player reached gameplay without a disconnect. The first join took 4.2 s (the terrain around the spawn point was generated); nine more took 132 ms together.
2. **Movement and chunks:** the server took the client's positions (it kept the flying height; its position trailed the client's by 1-2 blocks). One player flying for 60 s was sent 481 chunk columns (`SetColumn`) while the server generated 999: it generates beyond what it sends.
3. **Idle mode:** the world leaves idle mode with a player and returns to it when the last one leaves (decision 0002, Q10).
4. **Packets and bytes:** counted per type at no cost, since most packets arrive already serialized. One flying player received about 2.4 MB/s before compression, two thirds of it `SetChunk`. Compressed sizes are not available at this level (compression happens in the network layer).
5. **Cost:** players make ticks 20 to 200 times heavier than an empty world, mostly through chunk generation and creatures. Ten players flying apart at 20 blocks/s overloaded the laptop (about 10 ticks per second): a stress test, not a benchmark load. The send-rate limit (360 sections per second per player) was never reached.
6. **Creatures:** they spawn and are simulated around the players (1 → 1633 entities).
7. **Leaving:** `Universe.removePlayer` removes them cleanly; the server shuts down with exit code 0.

Two problems of the spike itself, fixed during it: the server's console reads standard input, so a server started outside the terminal's foreground (under `timeout`) was stopped by the system before booting (the orchestrator gives it no terminal, so it is not affected); and the first fake client did not recognize `JoinWorld` because it arrived as a `CachedPacket`.

## Decision

1. Fake players are built in plan 2 as a `ChannelConnection` that plays the client's side of the protocol, joined with `Universe.addPlayer`. No Mixin.
2. A scenario with players states how many, how they move, their view radius and the kind of address (which sets the server's chunk send rate). Their load is calibrated like `inFlight` was (note 0008): the spike's 10 players at 20 blocks/s saturate the laptop.
3. Packets and bytes per type, before compression, are measured from what the fake connection receives.
4. The spike's code stays on the branch `spike-fake-players` as a reference until the real fake player exists; then the branch is deleted.

## Cost if wrong

- The fake client skips what a real client does on its side (asset download, physics, answering `Ping`), so the server's work for a real player may differ slightly; it does all of the server's own work, including serializing every packet.
- If a server update changes the join protocol, the fake player stops working; like the tick source, it must fail with a clear error, never measure something else.
