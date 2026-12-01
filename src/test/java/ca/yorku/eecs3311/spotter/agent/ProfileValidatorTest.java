package ca.yorku.eecs3311.spotter.agent;

import static org.assertj.core.api.Assertions
        .assertThat;

import java.time.LocalDate;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import ca.yorku.eecs3311.spotter.domain.Equipment;
import ca.yorku.eecs3311.spotter.domain
        .ExperienceLevel;
import ca.yorku.eecs3311.spotter.domain
        .ProfileDraft;
import ca.yorku.eecs3311.spotter.domain
        .TrainingGoal;

/**
 * Tests for the onboarding gate: what a profile
 * read out of free text must satisfy before the
 * app accepts it.
 */
class ProfileValidatorTest {

    private static final LocalDate TODAY =
        LocalDate.of(2026, 11, 1);

    private final ProfileValidator validator =
        new ProfileValidator();

    private static ProfileDraft complete() {
        return new ProfileDraft()
            .bodyweightKg(82.0)
            .goal(TrainingGoal.STRENGTH)
            .experience(
                ExperienceLevel.INTERMEDIATE)
            .trainingDaysPerWeek(4)
            .addEquipment(Equipment.BARBELL);
    }

    @Test
    @DisplayName("A complete, sensible draft is"
            + " accepted")
    void acceptsCompleteDraft() {
        assertThat(validator.validate(
                complete(), TODAY)).isEmpty();
    }

    @Test
    @DisplayName("A missing draft is refused")
    void refusesNullDraft() {
        assertThat(validator.validate(null, TODAY))
            .hasValueSatisfying(reason ->
                assertThat(reason).contains(
                    "No profile"));
    }

    @Test
    @DisplayName("Missing answers are named so the"
            + " lifter can be asked")
    void namesMissingAnswers() {
        ProfileDraft draft = new ProfileDraft()
            .goal(TrainingGoal.STRENGTH);

        Optional<String> reason =
            validator.validate(draft, TODAY);

        assertThat(reason).isPresent();
        assertThat(reason.get())
            .contains("how much they weigh")
            .contains("how many days a week");
        assertThat(validator
                .onlyNeedsMoreAnswers(
                    draft, TODAY)).isTrue();
    }

    @Test
    @DisplayName("An impossible bodyweight is"
            + " rejected, not asked about")
    void rejectsImpossibleBodyweight() {
        ProfileDraft draft =
            complete().bodyweightKg(8.0);

        assertThat(validator.validate(
                draft, TODAY))
            .hasValueSatisfying(reason ->
                assertThat(reason).contains(
                    "cannot be right"));
        assertThat(validator.onlyNeedsMoreAnswers(
                draft, TODAY)).isFalse();
    }

    @Test
    @DisplayName("Training eight days a week is"
            + " rejected")
    void rejectsEightDays() {
        assertThat(validator.validate(
                complete().trainingDaysPerWeek(8),
                TODAY)).isPresent();
        assertThat(validator.validate(
                complete().trainingDaysPerWeek(0),
                TODAY)).isPresent();
    }

    @Test
    @DisplayName("The edges of the bodyweight and"
            + " days ranges are accepted")
    void acceptsBoundaryValues() {
        assertThat(validator.validate(
            complete().bodyweightKg(
                ProfileDraft.MIN_BODYWEIGHT),
            TODAY)).isEmpty();
        assertThat(validator.validate(
            complete().bodyweightKg(
                ProfileDraft.MAX_BODYWEIGHT),
            TODAY)).isEmpty();
        assertThat(validator.validate(
            complete().trainingDaysPerWeek(1),
            TODAY)).isEmpty();
        assertThat(validator.validate(
            complete().trainingDaysPerWeek(7),
            TODAY)).isEmpty();
    }

    @Test
    @DisplayName("A meet in the past is rejected")
    void rejectsPastMeet() {
        ProfileDraft draft = complete()
            .meetDate(TODAY.minusDays(1));

        assertThat(validator.validate(
                draft, TODAY))
            .hasValueSatisfying(reason ->
                assertThat(reason).contains(
                    "already passed"));
    }

    @Test
    @DisplayName("A meet today is accepted")
    void acceptsMeetToday() {
        assertThat(validator.validate(
            complete().meetDate(TODAY), TODAY))
            .isEmpty();
    }

    @Test
    @DisplayName("A meet more than three years away"
            + " is treated as a misreading")
    void rejectsFarMeet() {
        LocalDate far = TODAY
            .plusYears(
                ProfileValidator.MAX_MEET_YEARS)
            .plusDays(1);

        assertThat(validator.validate(
                complete().meetDate(far), TODAY))
            .hasValueSatisfying(reason ->
                assertThat(reason).contains(
                    "years away"));
        assertThat(validator.validate(
            complete().meetDate(TODAY.plusYears(
                ProfileValidator.MAX_MEET_YEARS)),
            TODAY)).isEmpty();
    }

    @Test
    @DisplayName("Without a date to judge against,"
            + " the meet date is not checked")
    void noTodayNoMeetCheck() {
        assertThat(validator.validate(
            complete().meetDate(
                LocalDate.of(2000, 1, 1)),
            null)).isEmpty();
    }
}
