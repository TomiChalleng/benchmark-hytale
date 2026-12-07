package io.github.tomichalleng.benchmark.agent;

import io.github.tomichalleng.benchmark.format.JsonFormat;
import io.github.tomichalleng.benchmark.format.RunResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Writes {@code result.json} so that it appears complete or not at all. */
public final class ResultWriter {

    private ResultWriter() {
    }

    /**
     * The orchestrator reads the file as soon as it exists, so it is written to a
     * temporary file next to it and then renamed in one step (like {@code rename(2)}).
     */
    public static void writeAtomically(Path target, RunResult result) throws IOException {
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(temporary, JsonFormat.write(result));
        Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
