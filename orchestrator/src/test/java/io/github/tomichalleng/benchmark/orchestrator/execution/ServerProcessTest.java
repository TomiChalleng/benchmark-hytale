package io.github.tomichalleng.benchmark.orchestrator.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.tomichalleng.benchmark.orchestrator.FakeServer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Starting a server, waiting for its result and stopping it. The tests use
 * {@link FakeServer}, which behaves like the real server but takes no time to boot.
 */
class ServerProcessTest {

    private static final String JSON = "{\"fake\": true}";

    @TempDir
    Path temp;

    private Path runDir;

    @BeforeEach
    void createRunDirectory() throws Exception {
        runDir = Files.createDirectory(temp.resolve("A-1"));
    }

    @Test
    void normalResult() throws Exception {
        try (ServerProcess server = ServerProcess.launch(FakeServer.command("write", JSON), runDir)) {
            Path result = server.awaitResult(Duration.ofSeconds(20));
            assertEquals(runDir.resolve("result.json"), result);
            assertEquals(JSON, Files.readString(result));
            assertFalse(server.handle().isAlive());
        }
    }

    @Test
    void missingResultAbortsWithTheLogPath() throws Exception {
        try (ServerProcess server = ServerProcess.launch(FakeServer.command("fail"), runDir)) {
            var e = assertThrows(RunFailedException.class, () -> server.awaitResult(Duration.ofSeconds(20)));
            assertTrue(e.getMessage().contains("A-1"), e.getMessage());
            assertTrue(e.getMessage().contains("code 3"), e.getMessage());
            assertTrue(e.getMessage().contains(runDir.resolve("server.log").toString()), e.getMessage());
        }
        // The server's output went to the log.
        assertTrue(Files.readString(runDir.resolve("server.log")).contains("fake server failing on purpose"));
    }

    @Test
    void timeoutKillsTheProcess() throws Exception {
        try (ServerProcess server = ServerProcess.launch(FakeServer.command("hang"), runDir)) {
            var e = assertThrows(RunFailedException.class, () -> server.awaitResult(Duration.ofSeconds(2)));
            assertTrue(e.getMessage().contains("timed out"), e.getMessage());
            assertFalse(server.handle().isAlive());
        }
    }

    @Test
    void resultThenHangIsStoppedAfterTheGracePeriod() throws Exception {
        try (ServerProcess server = ServerProcess.launch(FakeServer.command("write-and-hang", JSON), runDir)) {
            Path result = server.awaitResult(Duration.ofSeconds(20), Duration.ofSeconds(1));
            assertEquals(JSON, Files.readString(result));
            assertFalse(server.handle().isAlive());
        }
    }

    @Test
    void exitCodeIsKnownWhenTheServerEndsByItself() throws Exception {
        try (ServerProcess server = ServerProcess.launch(FakeServer.command("write-and-exit", "5", JSON), runDir)) {
            server.awaitResult(Duration.ofSeconds(20));
            assertEquals(OptionalInt.of(5), server.exitCode());
        }
    }

    @Test
    void exitCodeIsUnknownWhenTheServerHadToBeStopped() throws Exception {
        // We cut it off: it may have been in the middle of saving the world.
        try (ServerProcess server = ServerProcess.launch(FakeServer.command("write-and-hang", JSON), runDir)) {
            server.awaitResult(Duration.ofSeconds(20), Duration.ofSeconds(1));
            assertEquals(OptionalInt.empty(), server.exitCode());
        }
    }

    @Test
    void closeKillsTheProcessAndItsChildren() throws Exception {
        ServerProcess server = ServerProcess.launch(FakeServer.command("child-hang"), runDir);
        List<ProcessHandle> children = waitForChildren(server);
        server.close();
        assertFalse(server.handle().isAlive());
        for (ProcessHandle child : children) {
            assertFalse(child.isAlive(), "child " + child.pid() + " is still alive");
        }
    }

    /** The child appears shortly after the fake server starts. */
    private static List<ProcessHandle> waitForChildren(ServerProcess server) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            List<ProcessHandle> children = server.handle().descendants().toList();
            if (!children.isEmpty()) {
                return children;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("the fake server did not start its child");
    }
}
