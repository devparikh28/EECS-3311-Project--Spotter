package ca.yorku.eecs3311.spotter.eval;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import ca.yorku.eecs3311.spotter.application
        .CoachController;
import ca.yorku.eecs3311.spotter.domain.Equipment;
import ca.yorku.eecs3311.spotter.domain
        .ExperienceLevel;
import ca.yorku.eecs3311.spotter.domain
        .LifterProfile;
import ca.yorku.eecs3311.spotter.domain
        .Limitation;
import ca.yorku.eecs3311.spotter.domain
        .RecoveryDay;
import ca.yorku.eecs3311.spotter.domain
        .RecoverySource;
import ca.yorku.eecs3311.spotter.domain
        .TrainingGoal;

/**
 * The starting state of every KUMA Case.
 *
 * kuma/requirement.md describes this state to
 * the evaluator, so the two must agree. The
 * values here are the ones that file states, and
 * EvalSeedTest checks the figures it quotes.
 */
public final class EvalSeed {

    /** Bodyweight stated in requirement.md. */
    public static final double BODYWEIGHT_KG = 82;

    /** The one stated limitation. */
    public static final String KNEE =
            "Sore right knee";

    /** The short night that gets flagged. */
    public static final double SHORT_SLEEP = 4.5;

    private EvalSeed() {
    }

    /** Writes the whole starting state. */
    public static void seed(
            CoachController controller,
            LocalDate today) {
        controller.loadSampleFoods();
        controller.loadSampleData(today);
        controller.profiles().save(profile());
        for (RecoveryDay day : readings(today)) {
            controller.recovery().save(day);
        }
    }

    /** The sample lifter. */
    public static LifterProfile profile() {
        return LifterProfile.with(
                TrainingGoal.STRENGTH,
                ExperienceLevel.INTERMEDIATE)
            .bodyweightKg(BODYWEIGHT_KG)
            .trainingDaysPerWeek(4)
            .equipment(Set.of(
                Equipment.BARBELL,
                Equipment.SQUAT_RACK,
                Equipment.BENCH,
                Equipment.DUMBBELL,
                Equipment.LEG_PRESS))
            .addLimitation(new Limitation(
                KNEE, Set.of(), Set.of(), true))
            .build();
    }

    /**
     * Five readings from the last week. Only the
     * third trips a rule, on sleep alone: its
     * score, soreness and energy all pass.
     */
    public static List<RecoveryDay> readings(
            LocalDate today) {
        return List.of(
            reading(today.minusDays(5),
                    70, 64, 7.6, 2, 4),
            reading(today.minusDays(4),
                    66, 60, 7.2, 2, 4),
            reading(today.minusDays(3),
                    45, 49, SHORT_SLEEP, 3, 3),
            reading(today.minusDays(2),
                    62, 58, 6.9, 3, 3),
            reading(today.minusDays(1),
                    74, 66, 8.0, 2, 4));
    }

    private static RecoveryDay reading(
            LocalDate date, int score, double hrv,
            double sleep, int soreness,
            int energy) {
        return RecoveryDay.on(date,
                RecoverySource.WEARABLE_CSV)
            .recoveryScore(score)
            .hrvMs(hrv)
            .sleepHours(sleep)
            .soreness(soreness)
            .energy(energy)
            .build();
    }
}
