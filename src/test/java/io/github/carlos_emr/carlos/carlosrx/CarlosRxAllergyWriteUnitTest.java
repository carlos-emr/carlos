/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.carlosrx;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The allergies of a chart and of the charts that are merged with it")
@Tag("unit")
@Tag("rx")
class CarlosRxAllergyWriteUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 123;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AllergyDao allergies = mock(AllergyDao.class);
    private final DemographicDao charts = mock(DemographicDao.class);

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        registerMock(SecurityInfoManager.class, rights);
        registerMock(AllergyDao.class, allergies);
        registerMock(DemographicDao.class, charts);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        registerMock(PlatformTransactionManager.class, transactions);
        mergeInto(PATIENT);
    }

    /** From now on these charts are merged into the primary one. */
    private DemographicMergeResolver mergeInto(int primary, int... children) {
        DemographicMergeResolver merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(primary)).thenReturn(primary);
        List<String> tail = new ArrayList<>();
        for (int child : children) {
            when(merges.findHead(child)).thenReturn(primary);
            tail.add(String.valueOf(child));
        }
        when(merges.getTail(primary)).thenAnswer(_ -> new ArrayList<>(tail));
        registerMock(DemographicMergeResolver.class, merges);
        return merges;
    }

    private static Allergy allergy(int id, int chart, int type, String name) {
        Allergy allergy = new Allergy();
        allergy.setId(id);
        allergy.setDemographicNo(chart);
        allergy.setTypeCode(type);
        allergy.setDescription(name);
        return allergy;
    }

    private static Allergy nkda(int id, int chart) {
        return allergy(id, chart, 0, "No Known Drug Allergies");
    }

    private static Allergy penicillin(int id, int chart) {
        return allergy(id, chart, 14, "PENICILLIN");
    }

    @Nested
    @DisplayName("A change of the list")
    class Change {

        private final BooleanSupplier write = mock(BooleanSupplier.class);
        private RxPatientData.Patient patient;

        @BeforeEach
        void setUp() {
            when(write.getAsBoolean()).thenReturn(true);
            when(charts.findForUpdate(PATIENT)).thenReturn(new Demographic());
            Demographic demographic = new Demographic();
            demographic.setDemographicNo(PATIENT);
            patient = new RxPatientData.Patient(demographic);
        }

        private boolean apply(Allergy incoming, Integer replaced) {
            return CarlosRxAllergyWrite.apply(user, patient, incoming, replaced, write);
        }

        @Test
        void shouldRefuseADrugAllergy_whileNkdaIsActive() {
            when(allergies.findActiveAllergies(PATIENT)).thenReturn(List.of(nkda(42, PATIENT)));

            assertThat(apply(penicillin(1, PATIENT), null)).isFalse();

            verifyNoInteractions(write);
        }

        @Test
        void shouldAcceptADrugAllergy_onceNkdaOfALinkedChartIsInactive() {
            mergeInto(PATIENT, 456);
            when(allergies.findActiveAllergies(456)).thenReturn(List.of(nkda(42, 456)), List.of());

            assertThat(apply(penicillin(1, PATIENT), null)).isFalse();
            verifyNoInteractions(write);
            assertThat(apply(penicillin(1, PATIENT), null)).isTrue();
            verify(write).getAsBoolean();
        }

        @Test
        void shouldRefuseNkda_whileThePatientHasADrugAllergy() {
            when(allergies.findActiveAllergies(PATIENT)).thenReturn(List.of(penicillin(1, PATIENT)));

            assertThat(apply(nkda(2, PATIENT), null)).isFalse();

            verifyNoInteractions(write);
        }

        @Test
        void shouldRefuseNkda_whenTheQueryOfTheChartReturnsALinkedDrugAllergy() {
            mergeInto(PATIENT, 456);
            when(allergies.findActiveAllergies(PATIENT)).thenReturn(List.of(penicillin(1, 456)));

            assertThat(apply(nkda(2, PATIENT), null)).isFalse();

            verifyNoInteractions(write);
        }

        @Test
        void shouldReadLinkedCharts_onlyAfterThePrimaryIsLocked() {
            DemographicMergeResolver merges = mergeInto(456, PATIENT);
            when(merges.findHead(456)).thenReturn(456);
            when(charts.findForUpdate(456)).thenReturn(new Demographic());
            when(allergies.findActiveAllergies(456)).thenReturn(List.of(penicillin(1, 456)));

            assertThat(apply(nkda(2, PATIENT), null)).isFalse();

            InOrder order = inOrder(charts, allergies);
            order.verify(charts).findForUpdate(456);
            order.verify(allergies).findActiveAllergies(456);
            verifyNoInteractions(write);
        }

        @Test
        void shouldRefuseEveryChange_whenThePatientCannotBeLocked() {
            when(charts.findForUpdate(PATIENT)).thenReturn(null);

            assertThat(apply(penicillin(1, PATIENT), null)).isFalse();

            verifyNoInteractions(write);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldRefuseEveryChange_whenThePrimaryIsAmbiguousOrChanges(boolean ambiguous) {
            DemographicMergeResolver merges = mock(DemographicMergeResolver.class);
            when(merges.findHead(PATIENT)).thenReturn(ambiguous ? null : Integer.valueOf(PATIENT), 456);
            registerMock(DemographicMergeResolver.class, merges);

            assertThat(apply(penicillin(1, PATIENT), null)).isFalse();

            verifyNoInteractions(write);
        }

        @Test
        void shouldRefuseEveryChange_whenAnAllergyBelongsToAChartThatIsNotLinked() {
            when(allergies.findActiveAllergies(PATIENT)).thenReturn(List.of(allergy(1, 789, 14, "LATEX")));

            assertThat(apply(penicillin(2, PATIENT), null)).isFalse();

            verifyNoInteractions(write);
        }

        @Test
        void shouldNeedAccessToThePrimaryChart_beforeItsAllergiesAreRead() {
            mergeInto(456, PATIENT);
            when(charts.findForUpdate(456)).thenReturn(new Demographic());
            when(rights.isAllowedAccessToPatientRecord(user, 456)).thenReturn(false);

            assertThatThrownBy(() -> apply(nkda(2, PATIENT), null)).isInstanceOf(SecurityException.class);

            verify(allergies, never()).findActiveAllergies(456);
            verifyNoInteractions(write);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldReplaceOnlyTheConfirmedNkda_withADrugAllergy(boolean anotherNkda) {
            Allergy other = anotherNkda ? nkda(43, PATIENT) : allergy(43, PATIENT, 0, "Latex");
            other.setNonDrug(true);
            when(allergies.findActiveAllergies(PATIENT)).thenReturn(List.of(nkda(42, PATIENT), other));
            Allergy custom = allergy(1, PATIENT, 0, "Compounded drug");
            custom.setNonDrug(false);

            assertThat(apply(custom, 42)).isEqualTo(!anotherNkda);
        }
    }

    @Nested
    @DisplayName("The list for the page and for the warning")
    class Review {

        @Test
        void shouldKeepTheReactionsThatCanBeRead_whenOneLinkedChartIsDenied() {
            DemographicMergeResolver merges = mergeInto(PATIENT, 456, 789);
            when(rights.isAllowedAccessToPatientRecord(user, 789)).thenReturn(false);
            Allergy nkda = nkda(1, PATIENT);
            Allergy reaction = penicillin(2, PATIENT);
            Allergy linked = penicillin(3, 456);
            linked.setSeverityOfReaction("3");
            when(allergies.findActiveAllergies(456)).thenReturn(List.of(linked));
            Allergy[] visible = {nkda, reaction};

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT, visible);

            assertThat(sidebar.complete()).isFalse();
            assertThat(sidebar.entries()).containsExactly(linked, reaction);
            assertThatThrownBy(() -> CarlosRxAllergyWrite.forReview(user, PATIENT, visible))
                    .isInstanceOf(SecurityException.class);
            verify(allergies, never()).findActiveAllergies(789);
            when(merges.findHead(PATIENT)).thenReturn(null);
            var unresolved = CarlosRxAllergyWrite.forSidebar(user, PATIENT, new Allergy[]{nkda});
            assertThat(unresolved.complete()).isFalse();
            assertThat(unresolved.entries()).isEmpty();
        }

        @Test
        void shouldLeaveOutAChart_thatIsDetachedWhileItIsRead() {
            DemographicMergeResolver merges = mergeInto(PATIENT, 456);
            when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>(List.of("456")), new ArrayList<>());
            when(allergies.findActiveAllergies(456)).thenReturn(List.of(penicillin(1, 456)));
            Allergy local = penicillin(2, PATIENT);

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT, new Allergy[]{local});

            assertThat(sidebar.complete()).isFalse();
            assertThat(sidebar.entries()).containsExactly(local);
            verify(allergies).findActiveAllergies(456);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldLeaveOutAnAmbiguousChart_evenWhenItsAllergyWasRead(boolean read) {
            DemographicMerged valid = link(456, PATIENT);
            DemographicMerged ambiguous = link(789, PATIENT);
            DemographicMergedDao links = mock(DemographicMergedDao.class);
            when(links.findCurrentByMergedTo(PATIENT)).thenReturn(List.of(ambiguous, valid));
            when(links.findCurrentByDemographicNo(456)).thenReturn(List.of(valid));
            when(links.findCurrentByDemographicNo(789)).thenReturn(List.of(ambiguous, link(789, 999)));
            registerMock(DemographicMergeResolver.class, new DemographicMergeResolver(links));
            Allergy reaction = penicillin(1, 456);
            when(allergies.findActiveAllergies(456)).thenReturn(List.of(reaction));
            Allergy[] visible = read ? new Allergy[]{penicillin(2, 789)} : new Allergy[0];

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT, visible);

            assertThat(sidebar.complete()).isFalse();
            assertThat(sidebar.entries()).containsExactly(reaction);
            assertThatThrownBy(() -> CarlosRxAllergyWrite.forReview(user, PATIENT, visible))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> CarlosRxAllergyWrite.history(user, PATIENT, visible))
                    .isInstanceOf(IllegalStateException.class);
            verify(allergies, never()).findActiveAllergies(789);
            verify(allergies, never()).findAllergies(789);
        }

        private static DemographicMerged link(int child, int primary) {
            DemographicMerged link = new DemographicMerged();
            link.setDemographicNo(child);
            link.setMergedTo(primary);
            return link;
        }

        @Test
        void shouldWithholdNkda_whenAnAllergyBelongsToAChartThatIsNotLinked() {
            mergeInto(PATIENT, 456);
            Allergy retained = allergy(2, 456, 0, "Kiwi");
            retained.setNonDrug(true);
            Allergy[] visible = {nkda(1, PATIENT), retained, penicillin(3, 789)};

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT, visible);

            assertThat(sidebar.complete()).isFalse();
            assertThat(sidebar.entries()).containsExactly(retained);
            assertThatThrownBy(() -> CarlosRxAllergyWrite.summary(user, PATIENT, visible))
                    .isInstanceOf(IllegalStateException.class);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldKeepTheOtherReactions_whenALinkedChartBecomesAmbiguousOrUnavailable(boolean ambiguous) {
            DemographicMergeResolver merges = mergeInto(PATIENT, 456, 789);
            var lookup = when(merges.findHead(789)).thenReturn(PATIENT);
            if (ambiguous) {
                lookup.thenReturn(null);
            } else {
                lookup.thenThrow(new IllegalStateException("lookup unavailable"));
            }
            Allergy retained = penicillin(1, 456);

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT,
                    new Allergy[]{retained, penicillin(2, 789)});

            assertThat(sidebar.complete()).isFalse();
            assertThat(sidebar.entries()).containsExactly(retained);
        }

        @Test
        void shouldWithholdNkda_whenThePrimaryChangesWhileItIsRead() {
            DemographicMergeResolver merges = mock(DemographicMergeResolver.class);
            when(merges.findHead(PATIENT)).thenReturn(PATIENT, 456, PATIENT, 456, PATIENT, 456);
            when(merges.getTail(PATIENT)).thenReturn(new ArrayList<>());
            registerMock(DemographicMergeResolver.class, merges);
            Allergy[] visible = {nkda(1, PATIENT)};

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT, visible);

            assertThat(sidebar.complete()).isFalse();
            assertThat(sidebar.entries()).isEmpty();
            assertThatThrownBy(() -> CarlosRxAllergyWrite.forReview(user, PATIENT, visible))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> CarlosRxAllergyWrite.history(user, PATIENT, visible))
                    .isInstanceOf(IllegalStateException.class);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldBeIncomplete_whenTheLinkedChartsChangeWhileTheyAreRead(boolean detached) {
            DemographicMergeResolver merges = mergeInto(456, PATIENT);
            when(merges.getTail(456)).thenReturn(new ArrayList<>(List.of("123")),
                    new ArrayList<>(detached ? List.of() : List.of("123", "789")));
            Allergy known = penicillin(1, PATIENT);

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT, new Allergy[]{known});

            assertThat(sidebar.complete()).isFalse();
            assertThat(sidebar.records()).containsExactly(known);
        }

        @Test
        void shouldKeepOnlyTheReactionsOfThisChart_whenTheMergeCannotBeLookedUp() {
            DemographicMergeResolver merges = mock(DemographicMergeResolver.class);
            when(merges.findHead(PATIENT)).thenThrow(new IllegalStateException("lookup unavailable"));
            registerMock(DemographicMergeResolver.class, merges);
            Allergy known = penicillin(1, PATIENT);

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT,
                    new Allergy[]{known, nkda(2, PATIENT), penicillin(3, 456)});

            assertThat(sidebar.complete()).isFalse();
            assertThat(sidebar.records()).containsExactly(known);
        }

        @Test
        void shouldNotBeShown_whenALinkedChartCannotBeLookedUp() {
            DemographicMergeResolver merges = mergeInto(PATIENT, 456);
            when(merges.findHead(456)).thenThrow(new IllegalStateException("lookup unavailable"));

            assertThatThrownBy(() -> CarlosRxAllergyWrite.forReview(user, PATIENT, new Allergy[0]))
                    .isInstanceOf(IllegalStateException.class).hasMessage("lookup unavailable");
        }

        @Test
        void shouldHoldTheReactionsOfLinkedCharts_whenAllCanBeRead() {
            mergeInto(PATIENT, 456, 789);
            Allergy linked = penicillin(1, 789);
            when(allergies.findActiveAllergies(789)).thenReturn(List.of(linked));

            var sidebar = CarlosRxAllergyWrite.forSidebar(user, PATIENT, new Allergy[0]);

            assertThat(sidebar.complete()).isTrue();
            assertThat(sidebar.entries()).containsExactly(linked);
            assertThat(CarlosRxAllergyWrite.forReview(user, PATIENT, new Allergy[0])).containsExactly(linked);
        }

        @Test
        void shouldShowNkdaInTheHistory_butNotInTheSummaryBesideADrugAllergy() {
            mergeInto(PATIENT, 456);
            Allergy nkda = nkda(1, PATIENT);
            Allergy linked = penicillin(2, 456);
            when(allergies.findActiveAllergies(456)).thenReturn(List.of(linked));
            when(allergies.findAllergies(456)).thenReturn(List.of(linked));
            Allergy[] visible = {nkda};

            assertThat(CarlosRxAllergyWrite.forSidebar(user, PATIENT, visible).entries()).containsExactly(nkda, linked);
            assertThat(CarlosRxAllergyWrite.history(user, PATIENT, visible)).containsExactly(nkda, linked);
            assertThat(CarlosRxAllergyWrite.summary(user, PATIENT, visible)).containsExactly(linked);

            when(allergies.findActiveAllergies(456)).thenReturn(List.of());
            assertThat(CarlosRxAllergyWrite.summary(user, PATIENT, visible)).containsExactly(nkda);
        }

        @Test
        void shouldBuildSidebarView_withNormalizedReactionsAndNkdaConflict() {
            Allergy nkda = nkda(1, PATIENT);
            Allergy severe = penicillin(2, PATIENT);
            severe.setSeverityOfReaction("3");
            severe.setReaction("   ");
            Allergy nonDrug = allergy(3, PATIENT, 0, "Latex");
            nonDrug.setNonDrug(true);
            nonDrug.setSeverityOfReaction("1");
            nonDrug.setReaction("Rash");

            var view = CarlosRxAllergyWrite.sidebarView(new Allergy[]{nkda, severe, nonDrug}, true);

            assertThat(view.complete()).isTrue();
            assertThat(view.nkdaConflict()).isTrue();
            assertThat(view.entries()).containsExactly(
                    new CarlosRxAllergyWrite.SidebarEntry("No Known Drug Allergies", true, "Unknown", "", false, false),
                    new CarlosRxAllergyWrite.SidebarEntry("PENICILLIN", false, "Severe", "", true, false),
                    new CarlosRxAllergyWrite.SidebarEntry("Latex", false, "Mild", "Rash", false, true));
            assertThat(view.summaryEntries()).extracting(CarlosRxAllergyWrite.SidebarEntry::description)
                    .containsExactly("PENICILLIN", "Latex");
        }

        @Test
        void shouldBuildEmptySidebarView_whenActiveAllergiesAreNull() {
            var view = CarlosRxAllergyWrite.sidebarView(null, false);

            assertThat(view.complete()).isFalse();
            assertThat(view.nkdaConflict()).isFalse();
            assertThat(view.entries()).isEmpty();
            assertThat(view.summaryEntries()).isEmpty();
        }
    }
}
