package io.github.tomichalleng.benchmark.format;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads and writes the benchmark's JSON files.
 *
 * <p>Contract rules:
 * <ul>
 *   <li>Unknown fields are ignored, so the agent and the orchestrator can evolve separately.</li>
 *   <li>Every field of each record must be present in the JSON (optional ones as {@code null}).</li>
 *   <li>Any problem is reported with {@link InvalidFormatException}, never with a Jackson exception.</li>
 * </ul>
 */
public final class JsonFormat {

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES)
            .build();

    private JsonFormat() {
    }

    public static String write(RunResult result) {
        return toJson(result);
    }

    public static String write(MachineConditions conditions) {
        return toJson(conditions);
    }

    public static String write(RunConfig config) {
        return toJson(config);
    }

    public static RunResult readResult(String json) throws InvalidFormatException {
        RunResult result = fromJson(json, RunResult.class, "result");
        if (result.schemaVersion() != RunResult.SCHEMA_VERSION) {
            throw new InvalidFormatException("schema version " + result.schemaVersion()
                    + " is not supported (expected " + RunResult.SCHEMA_VERSION + ")");
        }
        return result;
    }

    public static MachineConditions readConditions(String json) throws InvalidFormatException {
        return fromJson(json, MachineConditions.class, "conditions");
    }

    public static Scenario readScenario(String json) throws InvalidFormatException {
        return fromJson(json, Scenario.class, "scenario");
    }

    public static RunConfig readRunConfig(String json) throws InvalidFormatException {
        return fromJson(json, RunConfig.class, "run config");
    }

    /**
     * The {@code config.json} of a new Hytale world: the seed and the scenario's world
     * settings (decision 0002, Q3 and Q12). The settings go in name order, so the file
     * is always the same.
     */
    public static String writeWorldConfig(long seed, Map<String, Object> worldSettings) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("Seed", seed);
        config.putAll(new TreeMap<>(worldSettings));
        return toJson(config);
    }

    public static ComparisonSpec readComparison(String json) throws InvalidFormatException {
        return fromJson(json, ComparisonSpec.class, "comparison");
    }

    private static String toJson(Object value) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
        } catch (JsonProcessingException e) {
            // Our records can always be converted to JSON: if this happens, it is a programming error.
            throw new IllegalStateException("could not convert to JSON: " + value, e);
        }
    }

    private static <T> T fromJson(String json, Class<T> type, String what) throws InvalidFormatException {
        try {
            return MAPPER.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new InvalidFormatException("invalid " + what + ": " + e.getOriginalMessage(), e);
        }
    }
}
