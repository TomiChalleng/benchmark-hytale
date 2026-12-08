package io.github.tomichalleng.benchmark.agent.players;

/**
 * A player's speeds, in blocks per second, from the world's movement configuration
 * ({@code MovementConfig}): running and sprinting are its {@code BaseSpeed} times the forward
 * multipliers, flying is its {@code HorizontalFlySpeed}.
 */
public record MovementSpeeds(double run, double sprint, double fly) {

    public static MovementSpeeds of(double baseSpeed, double forwardRunMultiplier, double forwardSprintMultiplier,
            double horizontalFlySpeed) {
        return new MovementSpeeds(baseSpeed * forwardRunMultiplier, baseSpeed * forwardSprintMultiplier,
                horizontalFlySpeed);
    }

    /**
     * @param mode {@code run}, {@code sprint} or {@code fly}
     * @throws IllegalArgumentException for any other mode
     */
    public double of(String mode) {
        return switch (mode) {
            case "run" -> run;
            case "sprint" -> sprint;
            case "fly" -> fly;
            default -> throw new IllegalArgumentException("unknown movement mode '" + mode + "': run, sprint or fly");
        };
    }
}
