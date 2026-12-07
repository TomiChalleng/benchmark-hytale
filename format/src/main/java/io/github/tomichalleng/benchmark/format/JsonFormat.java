package io.github.tomichalleng.benchmark.format;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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

    public static String write(ComparisonSpec comparison) {
        return toJson(comparison);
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

    /**
     * Compares a world's {@code config.json}, as the server saved it, with the seed and the
     * world settings a scenario expects. Fields the scenario does not mention are ignored.
     *
     * @return one line per field that differs or is missing, in name order; empty if it matches
     */
    public static List<String> worldConfigMismatches(String configJson, long seed, Map<String, Object> worldSettings)
            throws InvalidFormatException {
        JsonNode saved;
        try {
            saved = MAPPER.readTree(configJson);
        } catch (JsonProcessingException e) {
            throw new InvalidFormatException("invalid world config: " + e.getOriginalMessage(), e);
        }
        Map<String, Object> expected = new TreeMap<>(worldSettings);
        expected.put("Seed", seed);
        List<String> mismatches = new ArrayList<>();
        expected.forEach((field, value) -> {
            JsonNode want = MAPPER.valueToTree(value);
            JsonNode have = saved.get(field);
            if (have == null) {
                mismatches.add(field + " is missing (the scenario expects " + want + ")");
            } else if (!sameValue(have, want)) {
                mismatches.add(field + " is " + have + " in the world, but the scenario expects " + want);
            }
        });
        return List.copyOf(mismatches);
    }

    /** Like {@code equals}, but 7 and 7L (or 7.0) count as the same number. */
    private static boolean sameValue(JsonNode a, JsonNode b) {
        if (a.isNumber() && b.isNumber()) {
            return a.decimalValue().compareTo(b.decimalValue()) == 0;
        }
        return a.equals(b);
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
