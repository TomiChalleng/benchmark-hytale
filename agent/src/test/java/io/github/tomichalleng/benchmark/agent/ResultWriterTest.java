package io.github.tomichalleng.benchmark.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.RunResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The orchestrator reads result.json as soon as it exists, so it must appear complete or not at all. */
class ResultWriterTest {

    @TempDir
    Path temp;

    @Test
    void writesTheResultWithoutLeavingATemporaryFile() throws Exception {
        Path target = temp.resolve("result.json");
        var result = new RunResult(RunResult.SCHEMA_VERSION, "idle", "0.7.7", "25", 60, List.of(), List.of("a note"), null);

        ResultWriter.writeAtomically(target, result);

        assertEquals(result, JsonFormat.readResult(Files.readString(target)));
        assertFalse(Files.exists(temp.resolve("result.json.tmp")));
    }
}
