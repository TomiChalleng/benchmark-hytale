package io.github.tomichalleng.benchmark.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The contract between the agent (inside the server) and the orchestrator (outside).
 * The JSON in this file is the reference for what those files look like.
 */
class JsonFormatTest {

    // ---------- result.json: written by the agent at the end of each run ----------

    private static final String RESULT_JSON = """
            {
              "schemaVersion": 2,
              "scenario": "chunks-generation",
              "hytaleVersion": "0.7.7",
              "javaVersion": "25.0.1",
              "measuredSeconds": 40.0,
              "metrics": [
                {"name": "tick_p95_ms", "group": "Tick", "unit": "ms", "direction": "LOWER_IS_BETTER", "value": 12.5},
                {"name": "ticks_measured", "group": "Tick", "unit": "ticks", "direction": "HIGHER_IS_BETTER", "value": 1200}
              ],
              "notes": ["unclassified systems: com.example.mod.FooSystem"],
              "error": null
            }
            """;

    private static final RunResult RESULT = new RunResult(
            2, "chunks-generation", "0.7.7", "25.0.1", 40.0,
            List.of(new Metric("tick_p95_ms", "Tick", "ms", Direction.LOWER_IS_BETTER, 12.5),
                    new Metric("ticks_measured", "Tick", "ticks", Direction.HIGHER_IS_BETTER, 1200)),
            List.of("unclassified systems: com.example.mod.FooSystem"),
            null);

    @Test
    void readsTheContractResult() throws Exception {
        assertEquals(RESULT, JsonFormat.readResult(RESULT_JSON));
    }

    @Test
    void roundTripKeepsEverything() throws Exception {
        assertEquals(RESULT, JsonFormat.readResult(JsonFormat.write(RESULT)));
    }

    @Test
    void differentSchemaVersionFails() {
        // Version 1, from plan 1, had no notes.
        String json = RESULT_JSON.replace("\"schemaVersion\": 2", "\"schemaVersion\": 1");
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readResult(json));
        assertTrue(e.getMessage().contains("schema version 1"), e.getMessage());
    }

    @Test
    void notesAreRequired() {
        String json = RESULT_JSON.replace("\"notes\": [\"unclassified systems: com.example.mod.FooSystem\"],", "");
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readResult(json));
        assertTrue(e.getMessage().contains("notes"), e.getMessage());
    }

    @Test
    void missingRequiredFieldFailsNamingTheField() {
        String json = RESULT_JSON.replace("\"scenario\": \"chunks-generation\",", "");
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readResult(json));
        assertTrue(e.getMessage().contains("scenario"), e.getMessage());
    }

    @Test
    void unknownFieldsAreIgnored() throws Exception {
        String json = RESULT_JSON.replace("\"error\": null", "\"error\": null, \"fieldFromAFutureVersion\": 3");
        assertEquals(RESULT, JsonFormat.readResult(json));
    }

    @Test
    void resultWithAnErrorIsReadAndExposed() throws Exception {
        String json = RESULT_JSON.replace("\"error\": null", "\"error\": \"tick hook not found\"");
        assertEquals("tick hook not found", JsonFormat.readResult(json).error());
    }

    @Test
    void malformedJsonFailsWithOurException() {
        assertThrows(InvalidFormatException.class, () -> JsonFormat.readResult("{ this is not json"));
    }

    // ---------- scenarios/<name>.json: written by the user and versioned ----------

    private static final String SCENARIO_JSON = """
            {
              "name": "chunks-generation",
              "workload": "chunks-generation",
              "mode": "quick",
              "referenceWorld": "worlds/base",
              "seed": 12345,
              "warmupSeconds": 15,
              "measurementSeconds": 120,
              "runsPerSide": 3,
              "relativeThreshold": 0.05,
              "parameters": {"radius": 8, "inFlight": 8},
              "worldSettings": {"IsGameTimePaused": true, "ForcedWeather": "Zone1_Sunny"},
              "judgedMetrics": ["tick_max_ms"],
              "calibration": "docs/decisions/0007-quick-mode-calibration.md"
            }
            """;

    @Test
    void readsTheContractScenario() throws Exception {
        Scenario expected = new Scenario("chunks-generation", "chunks-generation", "quick", "worlds/base", 12345L,
                15, 120, 3, 0.05, Map.of("radius", 8.0, "inFlight", 8.0),
                Map.of("IsGameTimePaused", true, "ForcedWeather", "Zone1_Sunny"), List.of("tick_max_ms"),
                "docs/decisions/0007-quick-mode-calibration.md");
        assertEquals(expected, JsonFormat.readScenario(SCENARIO_JSON));
    }

    @Test
    void parametersCanBeNumbersOrText() throws Exception {
        // Fake players take their route and mode by name; numbers are always read as doubles.
        String json = SCENARIO_JSON.replace("{\"radius\": 8, \"inFlight\": 8}",
                "{\"players\": 1, \"height\": 120.5, \"route\": \"waypoints\"}");

        Map<String, Object> parameters = JsonFormat.readScenario(json).parameters();

        assertEquals(Map.of("players", 1.0, "height", 120.5, "route", "waypoints"), parameters);
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "null", "[1, 2]", "{\"x\": 1}"})
    void aParameterThatIsNeitherANumberNorTextFailsNamingIt(String jsonValue) {
        String json = SCENARIO_JSON.replace("\"inFlight\": 8}", "\"inFlight\": 8, \"mode\": " + jsonValue + "}");
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readScenario(json));
        assertTrue(e.getMessage().contains("mode"), e.getMessage());
    }

    @Test
    void calibrationIsRequired() {
        // Like every known field: null says "not calibrated", a missing one is a mistake.
        String json = SCENARIO_JSON.replace(",\n  \"calibration\": \"docs/decisions/0007-quick-mode-calibration.md\"", "");
        assertFalse(json.contains("calibration"), json);
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readScenario(json));
        assertTrue(e.getMessage().contains("calibration"), e.getMessage());
    }

    @Test
    void aScenarioWithoutCalibrationIsRead() throws Exception {
        // A new scenario, before its noise test: allowed, and the report says so.
        String json = scenarioWith("calibration", "null");
        assertNull(JsonFormat.readScenario(json).calibration());
    }

    @Test
    void workloadIsRequired() {
        // What the agent runs; the name is free, so one workload can have several scenarios.
        String json = SCENARIO_JSON.replace("  \"workload\": \"chunks-generation\",\n", "");
        assertFalse(json.contains("workload"), json);
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readScenario(json));
        assertTrue(e.getMessage().contains("workload"), e.getMessage());
    }

    @Test
    void judgedMetricsIsRequired() {
        // Like every known field: an empty list says "none", a missing one is a mistake.
        String json = SCENARIO_JSON.replace(",\n  \"judgedMetrics\": [\"tick_max_ms\"]", "");
        assertFalse(json.contains("judgedMetrics"), json);
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readScenario(json));
        assertTrue(e.getMessage().contains("judgedMetrics"), e.getMessage());
    }

    @Test
    void judgedMetricsCannotRepeatAName() {
        String json = SCENARIO_JSON.replace("[\"tick_max_ms\"]", "[\"tick_max_ms\", \"tick_max_ms\"]");
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readScenario(json));
        assertTrue(e.getMessage().contains("judgedMetrics"), e.getMessage());
        assertTrue(e.getMessage().contains("tick_max_ms"), e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"\"", "\" \"", "null"})
    void judgedMetricsCannotHaveAnEmptyName(String name) {
        String json = SCENARIO_JSON.replace("[\"tick_max_ms\"]", "[\"tick_max_ms\", " + name + "]");
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readScenario(json));
        assertTrue(e.getMessage().contains("judgedMetrics"), e.getMessage());
    }

    @Test
    void worldSettingsCannotSetTheSeed() {
        // The seed has its own field; a second one in worldSettings would be ambiguous.
        String json = SCENARIO_JSON.replace("\"IsGameTimePaused\": true", "\"Seed\": 7");
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readScenario(json));
        assertTrue(e.getMessage().contains("worldSettings"), e.getMessage());
        assertTrue(e.getMessage().contains("Seed"), e.getMessage());
    }

    // ---------- universe/worlds/default/config.json: read by the Hytale server ----------

    @Test
    void worldConfigHasTheSeedAndTheSettings() throws Exception {
        String json = JsonFormat.writeWorldConfig(12345L, Map.of("IsGameTimePaused", true, "ForcedWeather", "Zone1_Sunny"));
        Map<?, ?> read = new ObjectMapper().readValue(json, Map.class);
        assertEquals(Map.of("Seed", 12345, "IsGameTimePaused", true, "ForcedWeather", "Zone1_Sunny"), read);
    }

    /** Replaces the value of a numeric or text field of the example scenario. */
    private static String scenarioWith(String field, String jsonValue) {
        return SCENARIO_JSON.replaceFirst("\"" + field + "\": [^,\\n]+", "\"" + field + "\": " + jsonValue);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "runsPerSide        | 2",
        "measurementSeconds | 0",
        "warmupSeconds      | -1",
        "relativeThreshold  | 0",
        "relativeThreshold  | 1",
        "mode               | \"turbo\"",
        "workload           | \"\"",
        "workload           | \" \"",
        "calibration        | \"\"",
        "calibration        | \" \""
    })
    void invalidScenarioFailsNamingTheField(String field, String jsonValue) {
        String json = scenarioWith(field, jsonValue);
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readScenario(json));
        assertTrue(e.getMessage().contains(field), e.getMessage());
    }

    @Test
    void aMatchingWorldConfigHasNoMismatches() throws Exception {
        // As the server saves it: more fields than ours, the seed as a plain number.
        String saved = """
                {"Version": 4, "Seed": 12345, "IsGameTimePaused": true, "ForcedWeather": "Zone1_Sunny",
                 "IsPvpEnabled": false}
                """;
        assertEquals(List.of(), JsonFormat.worldConfigMismatches(saved, 12345L,
                Map.of("IsGameTimePaused", true, "ForcedWeather", "Zone1_Sunny")));
    }

    @Test
    void worldConfigMismatchesNameEachField() throws Exception {
        String saved = """
                {"Seed": 7, "ForcedWeather": "Zone1_Rain"}
                """;
        List<String> mismatches = JsonFormat.worldConfigMismatches(saved, 12345L,
                Map.of("ForcedWeather", "Zone1_Sunny", "IsSpawningNPC", false));
        assertEquals(3, mismatches.size(), mismatches.toString());
        String all = String.join("\n", mismatches);
        assertTrue(all.contains("Seed"), all);
        assertTrue(all.contains("ForcedWeather"), all);
        assertTrue(all.contains("IsSpawningNPC"), all);
    }

    // ---------- conditions.json: written by the orchestrator for each run ----------

    @Test
    void conditionsWithUnavailableValuesRoundTrip() throws Exception {
        var conditions = new MachineConditions("11th Gen Intel(R) Core(TM) i5-11400H @ 2.70GHz", "6.17.9-2-cachyos",
                "performance", null, 3900.0, null, null, true, List.of());
        MachineConditions read = JsonFormat.readConditions(JsonFormat.write(conditions));
        assertEquals(conditions, read);
        assertNull(read.maxTemperatureC());
    }

    @Test
    void kernelVersionIsRequired() throws Exception {
        // Like every known field: null says "could not be read", a missing one is a mistake.
        var conditions = new MachineConditions("cpu", "6.17.9-2-cachyos", "performance", false, null, null, null, true,
                List.of());
        String json = JsonFormat.write(conditions).replaceFirst("\\s*\"kernelVersion\"\\s*:\\s*[^,\\n]*,", "");
        assertFalse(json.contains("kernelVersion"), json);
        var e = assertThrows(InvalidFormatException.class, () -> JsonFormat.readConditions(json));
        assertTrue(e.getMessage().contains("kernelVersion"), e.getMessage());
    }

    // ---------- benchmark-agent.json: written by the orchestrator for the agent ----------

    @Test
    void runConfigRoundTrip() throws Exception {
        var scenario = JsonFormat.readScenario(SCENARIO_JSON);
        var config = new RunConfig(scenario, "/tmp/A-1/result.json", "measure");
        assertEquals(config, JsonFormat.readRunConfig(JsonFormat.write(config)));
    }

    // ---------- comparisons/<name>.json: written by the user, describes A and B ----------

    @Test
    void comparisonRoundTrip() throws Exception {
        // Saved with the results, so a report always says what A and B were.
        var comparison = new ComparisonSpec(
                new ConfigurationSpec("vanilla", "/srv/0.7.7/Server/HytaleServer.jar", "/srv/0.7.7/Assets.zip",
                        List.of(), List.of(), null, List.of("-Xmx4G")),
                new ConfigurationSpec("patched", "/srv/0.7.7/Server/HytaleServer.jar", "/srv/0.7.7/Assets.zip",
                        List.of("/mods/MyMod.jar"), List.of("/early/Patch.jar"), "/srv/0.7.7/Server/Hyinit.jar", List.of()));
        assertEquals(comparison, JsonFormat.readComparison(JsonFormat.write(comparison)));
    }

    @Test
    void readsTheContractComparison() throws Exception {
        String json = """
                {
                  "a": {"name": "vanilla", "serverJar": "~/hytale/HytaleServer.jar", "assets": "~/hytale/Assets.zip",
                        "mods": [], "earlyMods": [], "hyinitJar": null, "jvmArgs": ["-Xmx4G"]},
                  "b": {"name": "patched", "serverJar": "~/hytale/HytaleServer.jar", "assets": "~/hytale/Assets.zip",
                        "mods": ["mods/MyMod.jar"], "earlyMods": [], "hyinitJar": null, "jvmArgs": ["-Xmx4G"]}
                }
                """;
        var expected = new ComparisonSpec(
                new ConfigurationSpec("vanilla", "~/hytale/HytaleServer.jar", "~/hytale/Assets.zip",
                        List.of(), List.of(), null, List.of("-Xmx4G")),
                new ConfigurationSpec("patched", "~/hytale/HytaleServer.jar", "~/hytale/Assets.zip",
                        List.of("mods/MyMod.jar"), List.of(), null, List.of("-Xmx4G")));
        assertEquals(expected, JsonFormat.readComparison(json));
    }
}
