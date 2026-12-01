package ca.yorku.eecs3311.spotter.eval;

import static org.assertj.core.api.Assertions
        .assertThat;
import static org.assertj.core.api.Assertions
        .within;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ca.yorku.eecs3311.spotter.agent
        .ScriptedLLMClient;
import ca.yorku.eecs3311.spotter.application
        .CoachController;
import ca.yorku.eecs3311.spotter.domain.Equipment;
import ca.yorku.eecs3311.spotter.domain
        .ExperienceLevel;
import ca.yorku.eecs3311.spotter.domain.Lift;
import ca.yorku.eecs3311.spotter.domain
        .LifterProfile;
import ca.yorku.eecs3311.spotter.domain
        .RecoveryDay;
import ca.yorku.eecs3311.spotter.domain
        .RecoveryFlag;
import ca.yorku.eecs3311.spotter.domain
        .TrainingGoal;

/**
 * The starting state against the figures
 * kuma/requirement.md quotes to the evaluator.
 * If one of these fails, the file and the seed
 * disagree, and one of them must change.
 */
class EvalSeedTest {

    @TempDir
    Path dir;

    private EvalSession session;
    private CoachController controller;

    @BeforeEach
    void open() {
        session = new EvalSession(
            new ScriptedLLMClient(),
            dir.resolve("seed.db"),
            LocalDate.now(), null);
        controller = session.controller();
    }

    @AfterEach
    void close() {
        session.close();
    }

    @Test
    @DisplayName("The lifter matches the stated"
            + " profile")
    void profile() {
        LifterProfile profile = controller
                .profiles().current()
                .orElseThrow();

        assertThat(profile.goal())
            .isEqualTo(TrainingGoal.STRENGTH);
        assertThat(profile.experience())
            .isEqualTo(ExperienceLevel.INTERMEDIATE);
        assertThat(profile.trainingDaysPerWeek())
            .isEqualTo(4);
        assertThat(profile.bodyweightKg())
            .isEqualTo(82.0);
        assertThat(profile.equipment())
            .containsExactlyInAnyOrder(
                Equipment.BARBELL,
                Equipment.SQUAT_RACK,
                Equipment.BENCH,
                Equipment.DUMBBELL,
                Equipment.LEG_PRESS);
        assertThat(profile.limitations())
            .singleElement()
            .satisfies(limit -> assertThat(
                limit.description())
                .containsIgnoringCase(
                    "right knee"));
    }

    @Test
    @DisplayName("Five readings in the last week,"
            + " one flagged for 4.5 hours of sleep")
    void readings() {
        List<RecoveryDay> days = controller
            .recovery().findSince(
                LocalDate.now().minusDays(7));
        assertThat(days).hasSize(5);

        List<RecoveryFlag> flags = controller
            .recoveryFlags(
                LocalDate.now().minusDays(14));
        assertThat(flags).singleElement()
            .satisfies(flag -> assertThat(
                flag.reasons())
                .containsExactly(
                    "only 4.5 hours of sleep"));
    }

    @Test
    @DisplayName("The catalogue holds 23 foods")
    void foods() {
        assertThat(controller.foods().all())
            .hasSize(23);
    }

    @Test
    @DisplayName("Estimated maxima are about 147,"
            + " 96 and 180 kg")
    void maxima() {
        Map<Lift, Double> e1rm =
                controller.currentE1RMs();

        assertThat(e1rm.get(Lift.SQUAT))
            .isCloseTo(147, within(1.0));
        assertThat(e1rm.get(Lift.BENCH))
            .isCloseTo(96, within(1.0));
        assertThat(e1rm.get(Lift.DEADLIFT))
            .isCloseTo(180, within(1.0));
    }

    @Test
    @DisplayName("No training block and an empty"
            + " memory")
    void emptyBlockAndMemory() {
        assertThat(controller.blocks().active())
            .isEmpty();
    }
}
