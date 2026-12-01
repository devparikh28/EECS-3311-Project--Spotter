package ca.yorku.eecs3311.spotter.agent.tools;

import static org.assertj.core.api.Assertions
        .assertThat;
import static org.assertj.core.api.Assertions
        .assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ca.yorku.eecs3311.spotter.domain.Lift;
import ca.yorku.eecs3311.spotter.domain
        .ProgressionStrategy;
import ca.yorku.eecs3311.spotter.domain.Range;

/**
 * Tests for the tool that tells an agent what
 * load is acceptable before it proposes one.
 *
 * It takes text arguments from a model, so the
 * cases that matter are the malformed ones.
 */
class LoadRangeToolTest {

    private static final ProgressionStrategy FIXED =
        new ProgressionStrategy() {
            public Range loadRange(double e1rm,
                    int reps, double rpe,
                    int week) {
                return new Range(100, 120);
            }
            public String describe() {
                return "fixed";
            }
            public String name() {
                return "fixed";
            }
        };

    private static LoadRangeTool tool() {
        return new LoadRangeTool(FIXED,
                Map.of(Lift.SQUAT, 150.0));
    }

    private static Map<String, String> args(
            String lift, String reps,
            String rpe, String week) {
        Map<String, String> map = new HashMap<>();
        map.put("lift", lift);
        map.put("reps", reps);
        map.put("rpe", rpe);
        map.put("week", week);
        return map;
    }

    @Test
    @DisplayName("A progression is required")
    void requiresStrategy() {
        assertThatThrownBy(() ->
                new LoadRangeTool(null, Map.of()))
            .isInstanceOf(
                IllegalArgumentException.class);
    }

    @Test
    @DisplayName("It is called allowed_load and"
            + " describes its four parameters")
    void schemaDescribesParameters() {
        assertThat(tool().name())
            .isEqualTo("allowed_load");
        assertThat(tool().schema().parameters())
            .containsKeys("lift", "reps", "rpe",
                    "week");
    }

    @Test
    @DisplayName("A valid request returns the range"
            + " and a target near its midpoint")
    void validRequest() {
        String result = tool().execute(
            args("squat", "5", "8", "2"));

        assertThat(result)
            .contains("between 100.0 and 120.0")
            .contains("Aim near 110.0");
    }

    @Test
    @DisplayName("The lift name is not case or"
            + " space sensitive")
    void liftIsForgiving() {
        assertThat(tool().execute(
                args(" SQuat ", "5", "8", "1")))
            .contains("between 100.0 and 120.0");
    }

    @Test
    @DisplayName("An accessory is not a competition"
            + " lift and gets a clear answer")
    void accessoryIsRefused() {
        assertThat(tool().execute(
                args("leg press", "5", "8", "1")))
            .contains("not squat, bench or"
                    + " deadlift");
    }

    @Test
    @DisplayName("A missing lift argument is handled")
    void missingLift() {
        assertThat(tool().execute(Map.of()))
            .contains("not squat, bench or"
                    + " deadlift");
    }

    @Test
    @DisplayName("Null arguments ask for the inputs")
    void nullArguments() {
        assertThat(tool().execute(null))
            .contains("Give a lift");
    }

    @Test
    @DisplayName("A lift with no estimated maximum"
            + " has no checked range")
    void noEstimatedMaximum() {
        assertThat(tool().execute(
                args("bench", "5", "8", "1")))
            .contains("no estimated maximum")
            .contains("BENCH");
    }

    @Test
    @DisplayName("A zero estimated maximum is treated"
            + " as missing")
    void zeroEstimatedMaximum() {
        LoadRangeTool zero = new LoadRangeTool(
            FIXED, Map.of(Lift.SQUAT, 0.0));

        assertThat(zero.execute(
                args("squat", "5", "8", "1")))
            .contains("no estimated maximum");
    }

    @Test
    @DisplayName("Unreadable numbers fall back to"
            + " defaults instead of failing")
    void badNumbersUseDefaults() {
        String result = tool().execute(
            args("squat", "five", "hard", "x"));

        assertThat(result)
            .contains("5 reps at RPE 8.0 in week"
                    + " 1");
    }

    @Test
    @DisplayName("A strategy that rejects the"
            + " combination is reported as text")
    void strategyRefusalBecomesText() {
        ProgressionStrategy refusing =
            new ProgressionStrategy() {
                public Range loadRange(double e,
                        int r, double p, int w) {
                    throw new
                      IllegalArgumentException(
                        "RPE is off the chart");
                }
                public String describe() {
                    return "refusing";
                }
                public String name() {
                    return "refusing";
                }
            };
        LoadRangeTool refusingTool =
            new LoadRangeTool(refusing,
                Map.of(Lift.SQUAT, 150.0));

        assertThat(refusingTool.execute(
                args("squat", "5", "11", "1")))
            .contains("no acceptable range")
            .contains("RPE is off the chart");
    }
}
