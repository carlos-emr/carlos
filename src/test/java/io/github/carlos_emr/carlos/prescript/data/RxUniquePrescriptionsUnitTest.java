/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.data;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.demographic.data.RxInformation;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The unique medication list: one entry per product and regimen (#4270, #4420).
 *
 * <p>Clinically different regimens of one product stay apart, while a renewal that differs only
 * in its dates, dispensing amounts, prescriber or notes replaces the earlier copy.
 *
 * @since 2026-10-05
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Unique prescription content")
class RxUniquePrescriptionsUnitTest extends CarlosUnitTestBase {
    private DrugDao dao;
    private RxPrescriptionData data;

    @BeforeEach
    void setUp() {
        dao = mock(DrugDao.class);
        registerMock(DrugDao.class, dao);
        data = new RxPrescriptionData();
    }

    private static Date daysFromToday(int days) {
        return Date.valueOf(LocalDate.now().plusDays(days));
    }

    @Test
    void shouldPreserveLegacyProductOrderAndRowsWithNoProductKey() {
        var first = drug(1, "A");
        var repeat = drug(2, "A");
        var other = drug(3, "B");
        var unnamed = drug(4, null);
        var unknown = drug(5, "A");
        unknown.setGcnSeqNo(null);
        assertThat(UniqueMedicationList.legacyProfile(List.of(first, repeat, other, unnamed, unknown)))
                .containsExactly(first, other, unnamed, unknown);
    }

    /** A current custom-name prescription with parsed (structured) instructions. */
    private Drug drug(int id, String name) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(1001);
        drug.setProviderNo("prescriber");
        drug.setBrandName(name);
        drug.setCustomName(name);
        drug.setGcnSeqNo("0");
        drug.setRxDate(daysFromToday(-60));
        drug.setWrittenDate(daysFromToday(-60));
        drug.setEndDate(daysFromToday(30));
        drug.setSpecial(name + "\n1 tab once daily\nQty:30 Repeats:0");
        drug.setDosage("10");
        drug.setUnit("mg");
        drug.setTakeMin(1);
        drug.setTakeMax(1);
        drug.setFreqCode("OD");
        drug.setRoute("oral");
        drug.setMethod("take");
        drug.setQuantity("30");
        drug.setRepeat(0);
        drug.setPosition(id);
        return drug;
    }

    private RxPrescriptionData.Prescription[] unique(Drug... drugs) {
        when(dao.findByDemographicId(1001)).thenReturn(new ArrayList<>(List.of(drugs)));
        return data.getUniquePrescriptionsByPatient(1001);
    }

    private List<Integer> uniqueIds(Drug... drugs) {
        return Stream.of(unique(drugs)).map(RxPrescriptionData.Prescription::getDrugId).toList();
    }

    @Test
    void shouldOfferOneTimelineRowPerProduct_whenTheChartContainsAnUntitledNote() {
        Drug note = drug(1, "Note");
        note.setCustomName(null);
        note.setBrandName(null);
        note.setCustomNote(true);
        note.setRegionalIdentifier("");
        Drug imported = drug(2, "Imported without DIN");
        imported.setCustomName(null);
        imported.setCdsCurrentness("CURRENT");
        imported.setRegionalIdentifier("  ");
        Drug custom = drug(3, "Custom");
        custom.setRegionalIdentifier("99000003");
        Drug archived = drug(4, "Archived");
        archived.setCustomName(null);
        archived.setArchived(true);
        archived.setRegionalIdentifier("99000004");
        Drug first = drug(5, "Product");
        first.setCustomName(null);
        first.setRegionalIdentifier("99000005");
        Drug second = drug(6, "Product");
        second.setCustomName(null);
        second.setRegionalIdentifier("99000005");
        second.setFreqCode("BID");
        Drug identifiedNote = drug(7, "Note with an identifier");
        identifiedNote.setCustomName(null);
        identifiedNote.setCustomNote(true);
        identifiedNote.setRegionalIdentifier("99000007");

        assertThat(uniqueIds(note, imported, custom, archived, first, second, identifiedNote)).contains(1, 2);
        createAndRegisterMock(PartialDateDao.class);
        var timeline = MedicationTimeline.load(1001, null);

        assertThat(timeline.products()).containsOnlyKeys("99000005", "99000004", "99000003", "#2");
        assertThat(timeline.selected()).containsExactlyElementsOf(timeline.products().keySet());
        assertThat(timeline.products().get("99000005")).extracting(MedicationTimeline.Course::id)
                .containsExactly(6, 5);
        assertThat(timeline.notes()).isEqualTo(2);
        assertThat(timeline.omissions()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "00000000", " 0 ", "NULL", " "})
    void shouldKeepImportsSeparate_whenProductIdentifiersAreMissing(String placeholder) {
        Drug first = drug(1, "Product A");
        Drug second = drug(2, "Product B");
        Drug unnamed = drug(3, null);
        for (Drug row : List.of(first, second, unnamed)) {
            row.setCdsCurrentness("CURRENT");
            row.setRegionalIdentifier(placeholder);
        }
        createAndRegisterMock(PartialDateDao.class);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(first, second, unnamed));

        var timeline = MedicationTimeline.load(1001, new String[]{"#1"});
        assertThat(timeline.products()).containsOnlyKeys("#1", "#2");
        assertThat(timeline.products().get("#1").getFirst().name()).isEqualTo("Product A");
        assertThat(timeline.selected()).containsExactly("#1");
        assertThat(timeline.omissions()).containsExactlyInAnyOrder(
                new MedicationTimeline.Omission("Product B", MedicationTimeline.Reason.NOT_SELECTED),
                new MedicationTimeline.Omission("", MedicationTimeline.Reason.NO_NAME));
    }

    @Test
    void shouldDistinguishUncheckedRowsFromMissingDates_whenGraphingCustomProducts() {
        Drug first = drug(1, "Compound");
        Drug second = drug(2, "Compound");
        Drug suspended = drug(3, "Imported history");
        suspended.setCdsCurrentness("SUSPENDED");
        suspended.setRegionalIdentifier("99000003");
        Drug deleted = drug(4, "Deleted");
        deleted.setArchived(true);
        deleted.setArchivedReason(Drug.DELETED);
        Drug undated = drug(5, "Undated");
        undated.setRxDate(null);
        undated.setEndDate(null);
        undated.setWrittenDate(null);
        createAndRegisterMock(DemographicDao.class);
        Drug other = drug(6, "Other chart");
        other.setDemographicId(1002);
        Drug invalid = drug(7, "Invalid");
        invalid.setEndDate(daysFromToday(-90));
        Drug unnamed = drug(8, "Unnamed");
        unnamed.setBrandName(null);
        unnamed.setCustomName(null);
        createAndRegisterMock(PartialDateDao.class);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(first, second, suspended, deleted, undated, other, invalid, unnamed));

        var filtered = MedicationTimeline.load(1001, new String[]{"#1", "#1", "99000003", "#6", "unknown"});
        assertThat(filtered.products()).containsOnlyKeys("#1", "#2", "99000003");
        assertThat(filtered.selected()).containsExactly("99000003", "#1");
        assertThat(filtered.omissions()).containsExactlyInAnyOrder(
                new MedicationTimeline.Omission("Compound", MedicationTimeline.Reason.NOT_SELECTED),
                new MedicationTimeline.Omission("Undated", MedicationTimeline.Reason.NO_DATE),
                new MedicationTimeline.Omission("Invalid", MedicationTimeline.Reason.REVERSED_DATES),
                new MedicationTimeline.Omission("", MedicationTimeline.Reason.NO_NAME));
        assertThat(filtered.notes()).isZero();
        var cleared = MedicationTimeline.load(1001, new String[0]);
        assertThat(cleared.products().keySet()).isEqualTo(filtered.products().keySet());
        assertThat(cleared.selected()).isEmpty();
        assertThat(cleared.omissions()).hasSize(6);
        assertThat(cleared.version()).isNotEqualTo(filtered.version());
    }

    @Test
    void shouldIncludeLinkedChartDates_withoutTreatingPartialStartsAsExact() {
        Drug child = drug(1, "Linked medication");
        child.setDuration("90");
        child.setDurUnit("D");
        child.setDemographicId(1002);
        child.setCustomName(null);
        child.setRegionalIdentifier("00123456");
        Drug unrelated = drug(2, "Unrelated");
        unrelated.setDemographicId(1003);
        var demographics = createAndRegisterMock(DemographicDao.class);
        when(demographics.getMergedDemographics(1001)).thenReturn(List.of(1002));
        when(dao.findByDemographicId(1001)).thenReturn(List.of(child, unrelated));
        var dates = createAndRegisterMock(PartialDateDao.class);
        when(dates.findMedicationDates(java.util.Set.of(1001, 1002))).thenReturn(List.of(
                new PartialDate(PartialDate.DRUGS, 1, PartialDate.DRUGS_STARTDATE, PartialDate.YEARONLY)));

        var timeline = MedicationTimeline.load(1001, null);

        assertThat(timeline.selected()).containsExactly("00123456");
        assertThat(timeline.products().get("00123456").getFirst().kind()).isEqualTo(MedicationTimeline.Kind.WRITTEN);
        assertThat(timeline.omissions()).isEmpty();
    }

    @Test
    void shouldDistinguishAuthoredAndCalculatedEnds_whenTheStartIsPartial() {
        Drug drug = drug(1, "Recorded course");
        drug.setRxDate(Date.valueOf("2026-03-01"));
        drug.setEndDate(Date.valueOf("2026-03-11"));
        drug.setDuration("10");
        drug.setDurUnit("D");
        assertThat(UniqueMedicationList.profileStatusDate(drug, false)).isEqualTo(drug.getEndDate());
        assertThat(UniqueMedicationList.profileStatusDate(drug, true)).isNull();
        assertThat(UniqueMedicationList.recordedEnd(drug, true)).isNull();
        drug.setStartDateUnknown(true);
        assertThat(UniqueMedicationList.recordedEnd(drug, false)).isNull();
        drug.setDuration("until reviewed");
        assertThat(UniqueMedicationList.profileStatusDate(drug, true)).isEqualTo(drug.getEndDate());
        createAndRegisterMock(PartialDateDao.class);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(drug));
        var end = MedicationTimeline.load(1001, null).products().get("#1").getFirst();
        assertThat(end.kind()).isEqualTo(MedicationTimeline.Kind.END);
        assertThat(end.first()).isEqualTo(LocalDate.of(2026, 3, 11));
        drug.setCdsCurrentness("SUSPENDED");
        assertThat(UniqueMedicationList.profileStatusDate(drug, false)).isNull();
        drug.setArchived(true);
        drug.setArchivedReason(Drug.DELETED);
        assertThat(UniqueMedicationList.profileStatusDate(drug, false)).isNull();
        drug.setArchivedDate(Date.valueOf("2026-03-05"));
        assertThat(UniqueMedicationList.profileStatusDate(drug, true)).isEqualTo(drug.getArchivedDate());
    }

    @Test
    void shouldOmitThePlannedCourse_whenAnEntryWasMadeInError() {
        Drug error = drug(1, "Erroneous product");
        error.setArchived(true);
        error.setArchivedReason("enteredInError");
        createAndRegisterMock(PartialDateDao.class);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(error));
        var timeline = MedicationTimeline.load(1001, null);
        assertThat(timeline.products()).isEmpty();
        assertThat(timeline.omissions()).containsExactly(new MedicationTimeline.Omission(
                "Erroneous product", MedicationTimeline.Reason.ENTERED_IN_ERROR));
    }

    @Test
    void shouldExplainVoidedOrders_alongsideValidCoursesOfTheSameProduct() {
        Drug valid = drug(1, "Product");
        Drug voided = drug(2, "Product");
        Drug imported = drug(3, "Imported");
        Drug error = drug(4, "Other");
        valid.setRegionalIdentifier("99000001");
        voided.setRegionalIdentifier("99000001");
        voided.setRxStatus("Nullified");
        imported.setArchived(true);
        imported.setCdsCurrentness("HISTORICAL");
        imported.setArchivedReason("cds:Nullified");
        error.setArchived(true);
        error.setArchivedReason(Drug.PRESCRIBING_ERROR);
        error.setArchivedDate(daysFromToday(-2));
        createAndRegisterMock(PartialDateDao.class);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(valid, voided, imported, error));

        var timeline = MedicationTimeline.load(1001, null);

        assertThat(timeline.products()).containsOnlyKeys("99000001");
        assertThat(timeline.products().get("99000001")).extracting(MedicationTimeline.Course::id).containsExactly(1);
        assertThat(timeline.omissions()).containsExactlyInAnyOrder(
                new MedicationTimeline.Omission("Product", MedicationTimeline.Reason.NULLIFIED),
                new MedicationTimeline.Omission("Imported", MedicationTimeline.Reason.NULLIFIED),
                new MedicationTimeline.Omission("Other", MedicationTimeline.Reason.PRESCRIBING_ERROR));
    }

    @Test
    void shouldKeepExpiredCoursesSeparateAndRespectEarlyStops_whenRenewed() {
        Drug shortCourse = drug(1, "Compound");
        shortCourse.setEndDate(daysFromToday(-53));
        shortCourse.setArchived(true);
        shortCourse.setArchivedReason(Drug.REPRESCRIBED);
        shortCourse.setArchivedDate(daysFromToday(-1));
        Drug stopped = drug(2, "Stopped early");
        stopped.setArchived(true);
        stopped.setArchivedReason(Drug.ALLERGY);
        stopped.setArchivedDate(daysFromToday(-30));
        when(dao.findByDemographicId(1001)).thenReturn(List.of(shortCourse, stopped));
        createAndRegisterMock(PartialDateDao.class);
        var timeline = MedicationTimeline.load(1001, null);

        assertThat(timeline.products().get("#1").getFirst().last()).isEqualTo(daysFromToday(-53).toLocalDate());
        assertThat(timeline.products().get("#2").getFirst().last()).isEqualTo(daysFromToday(-30).toLocalDate());
        assertThat(shortCourse.getEndDate()).isEqualTo(shortCourse.getArchivedDate());
    }

    @ParameterizedTest
    @ValueSource(strings = {Drug.ARCHIVED_REASON_LT_ENABLED, Drug.ARCHIVED_REASON_LT_DISABLED})
    void shouldShowOnlyTheLatestCourse_afterALongTermChange(String statusChange) {
        Drug original = drug(1, "Compound");
        original.setArchived(true);
        original.setArchivedReason(statusChange);
        Drug replacement = drug(2, "Compound");
        replacement.setArchived(true);
        replacement.setArchivedReason(Drug.ALLERGY);
        replacement.setArchivedDate(daysFromToday(-30));
        when(dao.findByDemographicId(1001)).thenReturn(List.of(original, replacement));
        createAndRegisterMock(PartialDateDao.class);
        var timeline = MedicationTimeline.load(1001, null);
        assertThat(timeline.products()).containsOnlyKeys("#2");
        assertThat(timeline.products().get("#2").getFirst().last()).isEqualTo(daysFromToday(-30).toLocalDate());
        assertThat(timeline.omissions()).containsExactly(new MedicationTimeline.Omission(
                "Compound", MedicationTimeline.Reason.SUPERSEDED));

        assertThat(MedicationTimeline.isVoidedOrder(original)).isFalse();
        assertThat(MedicationTimeline.isVoidedOrder(replacement)).isFalse();
        replacement.setArchivedReason("enteredInError");
        assertThat(MedicationTimeline.isVoidedOrder(replacement)).isTrue();
        assertThat(MedicationTimeline.load(1001, null).products()).isEmpty();
        replacement.setArchivedReason(Drug.DELETED);
        assertThat(MedicationTimeline.isVoidedOrder(replacement)).isTrue();
    }

    @Test
    void shouldRenderBoundedImagesAndDetectChanges_betweenTimelineRequests() {
        var rows = java.util.stream.IntStream.rangeClosed(1, 534).mapToObj(i -> drug(i, "Custom " + i)).toList();
        createAndRegisterMock(PartialDateDao.class);
        when(dao.findByDemographicId(1001)).thenReturn(rows);
        var timeline = MedicationTimeline.load(1001, null);
        var included = new ArrayList<String>();
        assertThat(timeline.imageQueries()).hasSize(6);
        for (String query : timeline.imageQueries()) {
            assertThat(query.length()).isLessThan(4300);
            String[] components = query.substring("&timeline=".length()).split("&drug=");
            String[] keys = Stream.of(components).skip(1)
                    .map(key -> java.net.URLDecoder.decode(key, java.nio.charset.StandardCharsets.UTF_8))
                    .toArray(String[]::new);
            assertThat(keys).hasSizeLessThanOrEqualTo(100);
            included.addAll(List.of(keys));
            assertThat(MedicationTimeline.load(1001, keys).version()).isEqualTo(components[0]);
        }
        assertThat(included).containsExactlyElementsOf(timeline.selected());
        var cleared = MedicationTimeline.load(1001, new String[0]);
        assertThat(cleared.imageQueries()).containsExactly("&timeline=" + cleared.version());
    }

    @Test
    void shouldPlotOneDateWithoutClaimingADuration_whenAsNeededPrescriptionHasOnlyAQuantity() {
        Drug row = drug(1, "As needed");
        row.setPrn(true);
        var prescription = new RxPrescriptionData.Prescription(1, "prescriber", 1001);
        prescription.setPrn(true);
        prescription.setRxDate(row.getRxDate());
        prescription.setQuantity("30");
        prescription.setDuration(null);
        prescription.calcEndDate();
        row.setEndDate(prescription.getEndDate());
        when(dao.findByDemographicId(1001)).thenReturn(List.of(row));
        createAndRegisterMock(PartialDateDao.class);

        var course = MedicationTimeline.load(1001, null).products().get("#1").getFirst();
        assertThat(row.scheduledEndDate()).isEqualTo(row.getRxDate());
        assertThat(UniqueMedicationList.recordedEnd(row, false)).isEqualTo(row.getRxDate());
        assertThat(UniqueMedicationList.uncertainDuration(row)).isTrue();
        assertThat(UniqueMedicationList.profileStatusDate(row, false)).isNull();
        assertThat(UniqueMedicationList.uncertainStatus(row, false)).isTrue();
        assertThat(course.kind()).isEqualTo(MedicationTimeline.Kind.SINGLE_DATE);
        assertThat(course.first()).isEqualTo(daysFromToday(-60).toLocalDate());
        assertThat(course.last()).isEqualTo(course.first());

        row.setArchived(true);
        row.setArchivedReason(Drug.ALLERGY);
        row.setArchivedDate(daysFromToday(-21));
        assertThat(UniqueMedicationList.uncertainDuration(row)).isFalse();
        assertThat(UniqueMedicationList.uncertainStatus(row, false)).isFalse();
        assertThat(UniqueMedicationList.recordedEnd(row, false)).isEqualTo(row.getArchivedDate());
        var stopped = MedicationTimeline.load(1001, null).products().get("#1").getFirst();
        assertThat(stopped.kind()).isEqualTo(MedicationTimeline.Kind.INTERVAL);
        assertThat(stopped.last()).isEqualTo(daysFromToday(-21).toLocalDate());
    }

    @Test
    void shouldKeepOpenCoursesUndated_whenRenewedAdministratively() {
        Drug imported = drug(1, "Imported compound");
        imported.setCdsCurrentness("CURRENT");
        imported.setEndDate(null);
        Drug partial = drug(2, "Uncertain start");
        partial.setStartDateUnknown(true);
        partial.setDuration("90");
        partial.setDurUnit("D");
        partial.setWrittenDate(daysFromToday(-55));
        for (Drug source : List.of(imported, partial)) {
            source.setArchived(true);
            source.setArchivedReason(Drug.REPRESCRIBED);
            source.setArchivedDate(daysFromToday(-1));
            assertThat(UniqueMedicationList.recordedEnd(source, false)).isNull();
        }
        when(dao.findByDemographicId(1001)).thenReturn(List.of(imported, partial));
        createAndRegisterMock(PartialDateDao.class);
        var timeline = MedicationTimeline.load(1001, null);
        var course = timeline.products().get("#1").getFirst();
        assertThat(course.kind()).isEqualTo(MedicationTimeline.Kind.START);
        assertThat(course.first()).isEqualTo(daysFromToday(-60).toLocalDate());
        var written = timeline.products().get("#2").getFirst();
        assertThat(written.kind()).isEqualTo(MedicationTimeline.Kind.WRITTEN);
        assertThat(written.first()).isEqualTo(daysFromToday(-55).toLocalDate());

        imported.setArchivedReason(Drug.ALLERGY);
        assertThat(UniqueMedicationList.recordedEnd(imported, false)).isEqualTo(imported.getArchivedDate());
    }

    @Test
    void shouldKeepExplicitSameDayOrdersSeparate_fromLaterRenewals() {
        Drug order = drug(1, "One-time order");
        order.setEndDate(order.getRxDate());
        order.setDuration(null);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(order));
        createAndRegisterMock(PartialDateDao.class);
        assertThat(UniqueMedicationList.recordedEnd(order, false)).isEqualTo(order.getRxDate());
        order.setArchived(true);
        order.setArchivedReason(Drug.REPRESCRIBED);
        order.setArchivedDate(daysFromToday(-1));
        assertThat(UniqueMedicationList.recordedEnd(order, false)).isEqualTo(order.getRxDate());
        var course = MedicationTimeline.load(1001, null).products().get("#1").getFirst();
        assertThat(course.kind()).isEqualTo(MedicationTimeline.Kind.SINGLE_DATE);
        assertThat(course.last()).isEqualTo(daysFromToday(-60).toLocalDate());
    }

    @Test
    void shouldQualifyOnlyDependentStatuses_withAnUnreliableEndDate() {
        Drug row = drug(1, "Course");
        row.setEndDate(daysFromToday(-50));
        row.setDuration("10");
        row.setDurUnit("D");
        assertThat(UniqueMedicationList.uncertainStatus(row, false)).isFalse();
        assertThat(UniqueMedicationList.uncertainStatus(row, true)).isTrue();
        row.setRxStatus("Completed");
        assertThat(UniqueMedicationList.uncertainStatus(row, true)).isFalse();
        row.setCdsCurrentness("SUSPENDED");
        assertThat(UniqueMedicationList.uncertainStatus(row, true)).isFalse();
        row.setCdsCurrentness(null);
        row.setRxStatus("Active");
        row.setLongTerm(true);
        assertThat(UniqueMedicationList.uncertainStatus(row, true)).isFalse();
    }

    @Test
    void shouldUseTheIndependentStop_insteadOfALegacyMissingDate() {
        Drug row = drug(1, "Historic");
        var placeholder = Date.valueOf("0001-01-01");
        row.setEndDate(placeholder);
        row.setWrittenDate(placeholder);
        assertThat(UniqueMedicationList.recordedEnd(row, false)).isNull();
        assertThat(UniqueMedicationList.profileStatusDate(row, false)).isNull();
        row.setArchived(true);
        row.setArchivedReason(Drug.ALLERGY);
        row.setArchivedDate(daysFromToday(-14));
        when(dao.findByDemographicId(1001)).thenReturn(List.of(row));
        createAndRegisterMock(PartialDateDao.class);
        assertThat(UniqueMedicationList.recordedEnd(row, false)).isEqualTo(row.getArchivedDate());
        var course = MedicationTimeline.load(1001, null).products().get("#1").getFirst();
        assertThat(course.kind()).isEqualTo(MedicationTimeline.Kind.INTERVAL);
        assertThat(course.last()).isEqualTo(daysFromToday(-14).toLocalDate());

        row.setRxDate(placeholder);
        row.setArchivedDate(placeholder);
        assertThat(UniqueMedicationList.recordedStart(row, false)).isNull();
        assertThat(UniqueMedicationList.recordedEnd(row, false)).isNull();
        assertThat(UniqueMedicationList.profileStatusDate(row, false)).isNull();
        assertThat(MedicationTimeline.load(1001, null).omissions()).containsExactly(
                new MedicationTimeline.Omission("Historic", MedicationTimeline.Reason.NO_DATE));
    }

    @Test
    void shouldDisplayOnlyTheAvailablePrecision_forAnUnknownStart() {
        Drug row = drug(1, "Partial");
        row.setStartDateUnknown(true);
        for (String precision : List.of(PartialDate.YEARONLY, PartialDate.YEARMONTH)) {
            assertThat(UniqueMedicationList.recordedStart(row, UniqueMedicationList.partialDate(precision)))
                    .isEqualTo(row.getRxDate());
        }
        assertThat(UniqueMedicationList.recordedStart(row, UniqueMedicationList.partialDate(null))).isNull();
        row.setRxDate(null);
        assertThat(UniqueMedicationList.recordedStart(row, true)).isNull();
    }

    @Test
    void shouldRetainDispensingRestrictions_withTimelineDirectionsAndImportedFallbacks() {
        Drug nativeDrug = drug(1, "Product");
        nativeDrug.setNoSubs(true);
        nativeDrug.setRefillQuantity(10);
        nativeDrug.setRefillDuration(7);
        Drug imported = drug(2, "Imported");
        imported.setSpecial(null);
        imported.setCdsCurrentness("CURRENT");
        imported.setRefillDuration(14);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(nativeDrug, imported));
        createAndRegisterMock(PartialDateDao.class);

        var products = MedicationTimeline.load(1001, null).products();
        String directions = products.get("#1").getFirst().directions();
        assertThat(directions).contains(nativeDrug.getSpecial(), "SUBSTITUTION NOT ALLOWED", "Refill: Qty:10 Duration:7 Days");
        assertThat(RxPrescriptionData.getFullOutLine(directions)).isEqualTo(data.toPrescription(nativeDrug, 1001).getFullOutLine());
        assertThat(products.get("#2").getFirst().directions())
                .contains("Imported", "Refill: Qty:Unknown Duration:14 Days").doesNotContain("SUBSTITUTION NOT ALLOWED");
    }

    @Test
    void shouldKeepAnIndependentlyEditedEnd_withoutStartOrWrittenDate() {
        Drug edited = drug(1, "Edited imported medication");
        edited.setRxDate(null);
        edited.setStartDateUnknown(true);
        edited.setWrittenDate(null);
        edited.setEndDate(daysFromToday(-7));
        edited.setDuration("14");
        edited.setDurUnit("D");
        when(dao.findByDemographicId(1001)).thenReturn(List.of(edited));
        createAndRegisterMock(PartialDateDao.class);

        assertThat(UniqueMedicationList.recordedEnd(edited, false)).isEqualTo(edited.getEndDate());
        assertThat(UniqueMedicationList.profileStatusDate(edited, false)).isEqualTo(edited.getEndDate());
        var timeline = MedicationTimeline.load(1001, null);
        assertThat(timeline.omissions()).isEmpty();
        var course = timeline.products().get("#1").getFirst();
        assertThat(course.kind()).isEqualTo(MedicationTimeline.Kind.END);
        assertThat(course.first()).isEqualTo(daysFromToday(-7).toLocalDate());
    }

    @Test
    void shouldHideTheProjectedEndOfAPartialStart_whenTheCourseAlreadyIncludesRefills() {
        Drug order = drug(1, "Recorded course");
        order.setRxDate(Date.valueOf("2026-01-01"));
        order.setDrugForm("TABLET");
        order.setSpecial("Recorded course\nTake 1 tablet daily for 90 days. Dispense 30 tablets with 2 refills.\nQty:30 Repeats:2");
        order.setDuration("90");
        order.setDurUnit("D");
        order.setRepeat(2);
        order.setEndDate(Date.valueOf("2026-04-01"));

        assertThat(UniqueMedicationList.recordedEnd(order, false)).isEqualTo(order.getEndDate());
        assertThat(UniqueMedicationList.recordedEnd(order, true)).isNull();
        order.setEndDate(Date.valueOf("2026-09-28"));
        assertThat(UniqueMedicationList.recordedEnd(order, true)).isNull();
        order.setEndDate(Date.valueOf("2026-04-18"));
        assertThat(UniqueMedicationList.recordedEnd(order, true)).isEqualTo(order.getEndDate());
    }

    @Test
    void shouldDistinguishAnEditedEnd_fromTheProjectedEndOfAPartialStart() {
        Drug edited = drug(1, "Edited course");
        edited.setRxDate(Date.valueOf("2026-01-01"));
        edited.setWrittenDate(null);
        edited.setDuration("14");
        edited.setDurUnit("D");
        edited.setRepeat(1);
        edited.setEndDate(Date.valueOf("2026-01-29"));
        when(dao.findByDemographicId(1001)).thenReturn(List.of(edited));
        var dates = createAndRegisterMock(PartialDateDao.class);
        when(dates.findMedicationDates(java.util.Set.of(1001))).thenReturn(List.of(
                new PartialDate(PartialDate.DRUGS, 1, PartialDate.DRUGS_STARTDATE, PartialDate.YEARMONTH)));
        assertThat(MedicationTimeline.load(1001, null).omissions()).containsExactly(
                new MedicationTimeline.Omission("Edited course", MedicationTimeline.Reason.NO_DATE));

        edited.setEndDate(Date.valueOf("2026-04-18"));
        var timeline = MedicationTimeline.load(1001, null);
        assertThat(timeline.omissions()).isEmpty();
        var course = timeline.products().get("#1").getFirst();
        assertThat(course.kind()).isEqualTo(MedicationTimeline.Kind.END);
        assertThat(course.first()).isEqualTo(LocalDate.of(2026, 4, 18));

        edited.setDuration(null);
        edited.setUnitName("weeks");
        edited.setQuantity("2");
        edited.setEndDate(Date.valueOf("2026-01-29"));
        assertThat(UniqueMedicationList.recordedEnd(edited, true)).isNull();
        edited.setEndDate(Date.valueOf("2026-04-18"));
        assertThat(UniqueMedicationList.recordedEnd(edited, true)).isEqualTo(edited.getEndDate());
    }

    @Test
    void shouldPlotOnlyKnownDates_whenAnUnknownCourseCouldExtendToToday() {
        Drug start = drug(1, "Open duration");
        start.setEndDate(null);
        Drug end = drug(2, "Unknown start");
        end.setStartDateUnknown(true);
        end.setEndDate(end.getRxDate());
        Drug written = drug(3, "Partial start");
        written.setDuration("10");
        written.setDurUnit("D");
        written.setEndDate(daysFromToday(-50));
        written.setWrittenDate(daysFromToday(-55));
        Drug uncertain = drug(4, "Year only");
        uncertain.setRxDate(null);
        uncertain.setEndDate(null);
        Drug singleDate = drug(5, "One date");
        singleDate.setCdsCurrentness("HISTORICAL");
        singleDate.setEndDate(singleDate.getRxDate());
        singleDate.setRegionalIdentifier("#1");
        Drug sentinel = drug(6, "Missing date");
        sentinel.setRxDate(Date.valueOf("0001-01-01"));
        sentinel.setWrittenDate(null);
        sentinel.setEndDate(null);
        Drug stopped = drug(7, "Unknown start with recorded stop");
        stopped.setStartDateUnknown(true);
        stopped.setArchived(true);
        stopped.setArchivedReason(Drug.ALLERGY);
        stopped.setArchivedDate(daysFromToday(-3));
        Drug onlyEnd = drug(8, "Only an end date");
        onlyEnd.setRxDate(null);
        var dates = createAndRegisterMock(PartialDateDao.class);
        when(dates.findMedicationDates(java.util.Set.of(1001))).thenReturn(List.of(
                new PartialDate(PartialDate.DRUGS, 3, PartialDate.DRUGS_STARTDATE, PartialDate.YEARMONTH),
                new PartialDate(PartialDate.DRUGS, 4, PartialDate.DRUGS_WRITTENDATE, PartialDate.YEARONLY),
                new PartialDate(PartialDate.DRUGS, 1, PartialDate.DRUGS_STARTDATE, PartialDate.YEARONLY),
                new PartialDate(PartialDate.DRUGS, 1, PartialDate.DRUGS_STARTDATE, null)));
        when(dao.findByDemographicId(1001)).thenReturn(List.of(start, end, written, uncertain, singleDate, sentinel, stopped, onlyEnd));

        var timeline = MedicationTimeline.load(1001, null);

        assertThat(timeline.products().get("#1").getFirst().kind()).isEqualTo(MedicationTimeline.Kind.START);
        assertThat(timeline.products().get("#2").getFirst().kind()).isEqualTo(MedicationTimeline.Kind.WRITTEN);
        assertThat(timeline.products().get("#7").getFirst().kind()).isEqualTo(MedicationTimeline.Kind.END);
        assertThat(timeline.products().get("#7").getFirst().first()).isEqualTo(daysFromToday(-3).toLocalDate());
        assertThat(timeline.products().get("#8").getFirst().kind()).isEqualTo(MedicationTimeline.Kind.END);
        var issued = timeline.products().get("#3").getFirst();
        assertThat(issued.kind()).isEqualTo(MedicationTimeline.Kind.WRITTEN);
        assertThat(issued.first()).isEqualTo(daysFromToday(-55).toLocalDate());
        assertThat(timeline.products().get("##1").getFirst().kind()).isEqualTo(MedicationTimeline.Kind.SINGLE_DATE);
        assertThat(timeline.products().values()).isNotEmpty().allSatisfy(courses -> assertThat(courses).isNotEmpty()
                .allSatisfy(course -> assertThat(course.first()).isEqualTo(course.last())));
        assertThat(timeline.omissions()).extracting(MedicationTimeline.Omission::name)
                .containsExactlyInAnyOrder("Year only", "Missing date");
    }

    @ParameterizedTest
    @ValueSource(strings = {"UNKNOWN", "SUSPENDED", "NEW", "HISTORICAL"})
    void shouldKeepUncertainImportedHistoryOutOfCurrentMedicationContent_whenLongTermIsSupplied(String currentness) {
        Drug history = drug(82101, "Synthetic imported history");
        history.setCdsCurrentness(currentness);
        history.setLongTerm(true);
        assertThat(uniqueIds(history)).isEmpty();
        // Selection does not mutate or archive the preserved source occurrence.
        assertThat(history.isArchived()).isFalse();
        assertThat(history.getCdsCurrentness()).isEqualTo(currentness);
    }

    @Test
    void shouldRetainExplicitlyCurrentImportedMedication_whenNoGuessedEndDateExists() {
        Drug current = drug(82102, "Synthetic imported current");
        current.setCdsCurrentness("CURRENT");
        current.setEndDate(null);
        assertThat(uniqueIds(current)).containsExactly(82102);
        current.setArchived(true);
        assertThat(uniqueIds(current)).isEmpty();
    }

    @Test
    void shouldKeepNewestEquivalentEntry_whenDifferentDrugOccursBetweenDuplicates() {
        Drug oldest = drug(1, "Synthetic X");
        Drug middle = drug(2, "Synthetic Y");
        Drug newest = drug(3, "Synthetic X");
        // Row/linkage/render metadata do not change the prescribed treatment.
        oldest.setScriptNo(11);
        newest.setScriptNo(22);
        oldest.setCreateDate(Date.valueOf("2026-01-02"));
        newest.setCreateDate(Date.valueOf("2026-01-03"));
        newest.setLastUpdateDate(Date.valueOf("2026-01-04"));
        assertThat(uniqueIds(oldest, middle, newest)).containsExactly(3, 2);
    }

    /**
     * A prescription written before #6185 holds the product strength with a trailing zero
     * ("amoxicillin 250.0mg capsule", "250.0mg"); one written after holds "250mg". They are the
     * same product, so a renewal by drug search is still listed once.
     */
    @Test
    void shouldListTheRenewalOnce_whenOnlyTheTrailingZeroOfTheStrengthDiffers() {
        Drug before = drug(1, "Synthetic X");
        before.setGenericName("synthetic 250.0mg capsule");
        before.setDosage("250.0mg");
        Drug after = drug(2, "Synthetic X");
        after.setGenericName("synthetic 250mg capsule");
        after.setDosage("250mg");

        assertThat(uniqueIds(before, after)).containsExactly(2);
    }

    @Test
    void shouldListTheRenewalOnce_whenEarlierStrengthOmittedLeadingZero() {
        Drug before = drug(1, "Synthetic X");
        before.setGenericName("synthetic .5mg tablet");
        before.setDosage(".5mg");
        Drug after = drug(2, "Synthetic X");
        after.setGenericName("synthetic 0.5mg tablet");
        after.setDosage("0.5mg");

        assertThat(uniqueIds(before, after)).containsExactly(2);
    }

    /**
     * A strength of ten million units was stored as the float's own text ("1.0E7unit") before
     * #6185 and is stored as "10000000unit" since.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1.0E7unit", "1E7unit"})
    void shouldListTheRenewalOnce_whenTheEarlierStrengthWasWrittenWithAnExponent(String earlierStrength) {
        Drug before = drug(1, "Synthetic X");
        before.setGenericName("synthetic " + earlierStrength + " vial");
        before.setDosage(earlierStrength);
        Drug after = drug(2, "Synthetic X");
        after.setGenericName("synthetic 10000000unit vial");
        after.setDosage("10000000unit");

        assertThat(uniqueIds(before, after)).containsExactly(2);
    }

    @ParameterizedTest(name = "{0} is not {1}")
    @CsvSource(delimiter = '|', value = {
            "250mg | 25mg",
            "250.0mg | 25.0mg",
            "2.5mg | 25mg",
            "250.5mg | 250mg",
            "10.0mg | 1mg",
            "1,000.0 mg | 1,0 mg",
            "1.0.5 | 1.5"
    })
    void shouldKeepBothEntries_whenTheStrengthItselfDiffers(String first, String second) {
        Drug older = drug(1, "Synthetic X");
        older.setDosage(first);
        Drug newer = drug(2, "Synthetic X");
        newer.setDosage(second);

        assertThat(uniqueIds(older, newer)).containsExactlyInAnyOrder(1, 2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "12345"})
    void shouldCollapseEquivalentCustomAndCodedPrescriptions_forEachProductCoding(String gcn) {
        Drug first = drug(1, "Synthetic X");
        Drug second = drug(2, "Synthetic X");
        first.setGcnSeqNo(gcn);
        second.setGcnSeqNo(gcn);
        assertThat(uniqueIds(first, second)).containsExactly(2);
    }

    private static Stream<Arguments> regimenChanges() {
        List<Arguments> changes = new ArrayList<>();
        addChange(changes, "dose", d -> d.setDosage("20"));
        addChange(changes, "dose unit", d -> d.setUnit("mcg"));
        addChange(changes, "dose range", d -> d.setTakeMax(2));
        addChange(changes, "amount per dose", d -> d.setTakeMin(2));
        addChange(changes, "frequency", d -> d.setFreqCode("BID"));
        addChange(changes, "route", d -> d.setRoute("topical"));
        addChange(changes, "method", d -> d.setMethod("apply"));
        addChange(changes, "form", d -> d.setDrugForm("liquid"));
        addChange(changes, "product identifier", d -> d.setRegionalIdentifier("different-product"));
        addChange(changes, "generic name", d -> d.setGenericName("different-ingredient"));
        addChange(changes, "as needed", d -> d.setPrn(true));
        return changes.stream();
    }

    private static Stream<Arguments> historyChanges() {
        List<Arguments> changes = new ArrayList<>();
        addChange(changes, "start date", d -> d.setRxDate(daysFromToday(-30)));
        addChange(changes, "written date", d -> d.setWrittenDate(daysFromToday(-30)));
        addChange(changes, "end date", d -> d.setEndDate(daysFromToday(60)));
        addChange(changes, "last refill date", d -> d.setLastRefillDate(daysFromToday(-5)));
        addChange(changes, "quantity", d -> d.setQuantity("60"));
        addChange(changes, "quantity unit", d -> d.setUnitName("tabs"));
        addChange(changes, "repeats", d -> d.setRepeat(2));
        addChange(changes, "duration", d -> d.setDuration("14"));
        addChange(changes, "dispensing interval", d -> d.setDispenseInterval("7"));
        addChange(changes, "prescriber", d -> d.setProviderNo("other-prescriber"));
        addChange(changes, "pharmacy", d -> d.setPharmacyId(7));
        addChange(changes, "clinical note", d -> d.setComment("Review before renewal"));
        addChange(changes, "past medication", d -> d.setPastMed(true));
        addChange(changes, "long term", d -> d.setLongTerm(true));
        addChange(changes, "additional instructions", d -> d.setSpecialInstruction("Take with food"));
        addChange(changes, "pharmacy note containing then", d -> {
            d.setSpecialInstruction("Order then notify patient");
            d.setSpecial("Synthetic X\n1 tab daily\nOrder then notify patient");
        });
        // Parsed instructions: the structured fields above carry the regimen, not the wording.
        addChange(changes, "reworded parsed instructions", d -> d.setSpecial("Synthetic X\n1 tab daily x 90 days\nQty:90 Repeats:1"));
        return changes.stream();
    }

    private static void addChange(List<Arguments> changes, String name, Consumer<Drug> mutation) {
        for (String gcn : List.of("0", "12345")) changes.add(Arguments.of(name, gcn, mutation));
    }

    @ParameterizedTest(name = "{0}, GCN {1}")
    @MethodSource("regimenChanges")
    void shouldKeepBothEntries_whenTheRegimenDiffers(String description, String gcn, Consumer<Drug> change) {
        Drug older = drug(1, "Synthetic X");
        Drug newer = drug(2, "Synthetic X");
        older.setGcnSeqNo(gcn);
        newer.setGcnSeqNo(gcn);
        change.accept(newer);
        assertThat(uniqueIds(older, newer)).as(description).containsExactly(2, 1);
    }

    @ParameterizedTest(name = "{0}, GCN {1}")
    @MethodSource("historyChanges")
    void shouldListTheRenewalOnce_whenOnlyHistoryDiffers(String description, String gcn, Consumer<Drug> change) {
        Drug older = drug(1, "Synthetic X");
        Drug newer = drug(2, "Synthetic X");
        older.setGcnSeqNo(gcn);
        newer.setGcnSeqNo(gcn);
        change.accept(newer);
        assertThat(uniqueIds(older, newer)).as(description).containsExactly(2);
    }

    @Test
    void shouldListTheRenewalOnce_whenTheEarlierCopyHasExpired() {
        Drug expired = drug(1, "Synthetic X");
        expired.setRxDate(daysFromToday(-120));
        expired.setEndDate(daysFromToday(-90));
        Drug renewal = drug(2, "Synthetic X");
        assertThat(uniqueIds(expired, renewal)).containsExactly(2);
    }

    @Test
    void shouldCompareFreeTextInstructions_withoutTheQuantityLine() {
        Drug first = freeText(1, "Synthetic X\nApply thinly to rash twice daily\nQty:1 tube Repeats:0");
        Drug renewal = freeText(2, "Synthetic X\nApply thinly to rash twice daily\nMitte:2 tube Repeats:3");
        Drug other = freeText(3, "Synthetic X\nApply thickly to scalp at night\nQty:1 tube Repeats:0");
        assertThat(uniqueIds(first, renewal, other)).containsExactly(3, 2);
    }

    @Test
    void shouldCollapseBlankQuantityBareRepeatsFooter_withPriorQuantityLine() {
        Drug first = freeText(1, "Synthetic X\nApply thinly to rash twice daily\nQty:30 Repeats:0");
        Drug renewal = freeText(2, "Synthetic X\nApply thinly to rash twice daily\nRepeats:0");
        assertThat(uniqueIds(first, renewal)).containsExactly(2);
    }

    @Test
    void shouldCollapseIdenticalDirections_whenParserUpgradeFillsPreviouslyEmptyStructuredColumns() {
        Drug preUpgrade = drug(1, "Synthetic X");
        preUpgrade.setSpecial("Synthetic X\nTake 1 tab at bedtime\nQty:30 Repeats:0");
        preUpgrade.setFreqCode("");
        preUpgrade.setRoute("");
        preUpgrade.setMethod("");

        Drug postUpgrade = drug(2, "Synthetic X");
        postUpgrade.setSpecial("Synthetic X\nTake 1 tab at bedtime\nQty:90 Repeats:2");
        postUpgrade.setFreqCode("QHS");
        postUpgrade.setRoute("PO");
        postUpgrade.setMethod("Take");

        assertThat(uniqueIds(preUpgrade, postUpgrade)).containsExactly(2);
    }

    @Test
    void shouldMergeBlankDirectionsWithDispensingDetailsAlone_whenNoFrequencyWasParsed() {
        Drug first = freeText(1, null);
        Drug renewal = freeText(2, "Qty:30\n\nMitte:30");
        renewal.setCustomInstructions(false);
        assertThat(UniqueMedicationList.select(List.of(first, renewal))).containsExactly(renewal);
    }

    private Drug freeText(int id, String special) {
        Drug drug = drug(id, "Synthetic X");
        drug.setCustomInstructions(true);
        drug.setTakeMin(0);
        drug.setTakeMax(0);
        drug.setFreqCode(null);
        drug.setSpecial(special);
        return drug;
    }

    @Test
    void shouldTreatBlankAndNullTextAlike_whenComparingEntries() {
        Drug older = drug(1, "Synthetic X");
        Drug newer = drug(2, "Synthetic X");
        older.setRoute(null);
        newer.setRoute("  ");
        older.setAtc("");
        assertThat(uniqueIds(older, newer)).containsExactly(2);
    }

    @Test
    void shouldListTheCurrentCopy_whenANewerEquivalentCopyIsArchived() {
        Drug current = drug(1, "Synthetic X");
        Drug archived = drug(2, "Synthetic X");
        archived.setArchived(true);
        archived.setArchivedReason(Drug.OTHER);
        assertThat(uniqueIds(current, archived)).containsExactly(1);
    }

    @Test
    void shouldListTheReprescribedCopy_afterReRxArchivesTheSource() {
        Drug source = drug(1, "Synthetic X");
        source.setArchived(true);
        source.setArchivedReason(Drug.REPRESCRIBED);
        Drug reRx = drug(2, "Synthetic X");
        assertThat(uniqueIds(source, reRx)).containsExactly(2);
    }

    @Test
    void shouldOmitStoppedAndReplacedDosesImmediately_fromCurrentMedicationText() {
        Drug stopped = drug(1, "Synthetic stopped");
        stopped.setArchived(true);
        stopped.setArchivedReason(Drug.NO_LONGER_NECESSARY);
        stopped.setArchivedDate(new java.util.Date(System.currentTimeMillis() - 3_600_000));
        Drug priorDose = drug(2, "Synthetic changed");
        priorDose.setArchived(true);
        priorDose.setArchivedReason(Drug.REPRESCRIBED);
        priorDose.setArchivedDate(stopped.getArchivedDate());
        Drug renewal = drug(3, "Synthetic changed");
        renewal.setTakeMin(2);
        renewal.setTakeMax(2);
        renewal.setSpecial("Synthetic changed\n2 tabs once daily");

        // History still has the stopped drug and both doses.
        assertThat(uniqueIds(stopped, priorDose, renewal)).containsExactly(3, 2, 1);
        RxInformation consultation = new RxInformation();
        assertThat(consultation.getCurrentMedication("1001")).isEqualTo("Synthetic changed  2 tabs once daily\n");

        var manager = new io.github.carlos_emr.carlos.managers.RxManagerImpl();
        assertThat(manager.getCurrentSingleLineMedications(null, 1001))
                .containsExactly("Synthetic changed  2 tabs once daily");
        renewal.setArchived(true);
        renewal.setArchivedReason(Drug.DELETED);
        assertThat(consultation.getCurrentMedication("1001")).isEmpty();
        assertThat(manager.getCurrentSingleLineMedications(null, 1001)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRespectCurrentVisibilityWhenAnOlderPrescriptionHasDirections(boolean hidden) {
        Drug older = drug(1, "Synthetic X");
        Drug renewal = drug(2, "Synthetic X");
        renewal.setEndDate(null);
        renewal.setSpecial(null);
        older.setHideFromCpp(!hidden);
        renewal.setHideFromCpp(hidden);
        assertThat(unique(older, renewal)).singleElement().satisfies(row -> {
            assertThat(row.getDrugId()).isEqualTo(2);
            assertThat(row.isHideCpp()).isEqualTo(hidden);
        });
        older.setHideFromCpp(hidden);
        older.setHideFromDrugProfile(!hidden);
        renewal.setHideFromDrugProfile(hidden);
        assertThat(uniqueIds(older, renewal)).containsExactly(2);
    }

    @Test
    void shouldKeepTheCurrentRegimenAndSubstitutionRestriction_whenRenewalTextIsMissing() {
        Drug older = drug(1, "Synthetic X");
        Drug renewal = drug(2, "Synthetic X");
        renewal.setEndDate(null);
        renewal.setSpecial(null);
        renewal.setNoSubs(true);
        assertThat(uniqueIds(older, renewal)).containsExactly(2);
        RxInformation consultation = new RxInformation();
        assertThat(consultation.getCurrentMedication("1001")).contains("Synthetic X 10 mg Dose: 1 oral OD", "SUBSTITUTION NOT ALLOWED")
                .doesNotContain("null", "Qty:", "1 tab");
        older.setArchived(true);
        assertThat(consultation.getCurrentMedication("1001")).contains("Synthetic X").doesNotContain("null", "1 tab");
    }

    @Test
    void shouldDistinguishConcurrentRegimensWhenDirectionsAreBlank() {
        Drug first = drug(1, "Synthetic X");
        Drug second = drug(2, "Synthetic X");
        first.setSpecial(null);
        second.setSpecial(null);
        second.setDosage("20 mg");
        second.setTakeMax(2);
        assertThat(uniqueIds(first, second)).containsExactly(2, 1);
        assertThat(new RxInformation().getCurrentMedication("1001"))
                .contains("10 mg Dose: 1 oral OD", "20 mg Dose: 1-2 oral OD");
        assertThat(UniqueMedicationList.displayText(second)).isEqualTo("Synthetic X 20 mg Dose: 1-2 oral OD");
    }

    @Test
    void shouldKeepAdministrationUnitsAndPartialBoundsWhenStrengthIsMissing() {
        Drug liquid = drug(1, "Synthetic liquid");
        liquid.setSpecial(null);
        liquid.setDosage(null);
        liquid.setUnit("mL");
        liquid.setTakeMax(2);
        assertThat(UniqueMedicationList.displayText(liquid)).contains("Dose: 1-2 mL");
        assertThat(unique(liquid)[0].getFullOutLine()).contains("Dose: 1-2 mL");
        liquid.setTakeMin(-1);
        assertThat(UniqueMedicationList.displayText(liquid)).contains("Dose: max 2 mL");
        liquid.setTakeMax(0);
        assertThat(UniqueMedicationList.displayText(liquid)).doesNotContain("Dose:");
    }

    @Test
    void shouldPreferWrittenDirectionsThenTheRecordedDose_whenImportingARegimen() {
        Drug imported = drug(1, "Synthetic liquid");
        imported.setCdsCurrentness("CURRENT");
        imported.setCustomName(null);
        imported.setCdsDoseText("2.5");
        imported.setUnit("mL");
        imported.setDosage("10 mg/mL");
        imported.setPrn(true);
        imported.setSpecial("Synthetic liquid\nUse as directed");
        assertThat(UniqueMedicationList.displayText(imported)).isEqualTo("Synthetic liquid\nUse as directed");
        assertThat(UniqueMedicationList.currentImportLines(List.of(imported))).containsExactly("Synthetic liquid Use as directed");

        imported.setSpecial(null);
        String fallback = "Synthetic liquid 10 mg/mL Dose: 2.5 mL oral OD PRN";
        assertThat(UniqueMedicationList.displayText(imported)).isEqualTo(fallback);
        assertThat(UniqueMedicationList.currentImportLines(List.of(imported))).containsExactly(fallback);
    }

    @Test
    void shouldShowOnlyAValidDose_whenCatalogueUnitMatchesTheForm() {
        Drug spray = drug(1, "Synthetic spray");
        spray.setCustomName(null);
        spray.setSpecial(null);
        spray.setUnit("actuation");
        spray.setDrugForm("ACTUATION");
        spray.setTakeMin(2);
        spray.setTakeMax(-1);
        assertThat(UniqueMedicationList.displayText(spray)).contains("Dose: min 2 actuation");
        spray.setTakeMax(1);
        assertThat(UniqueMedicationList.displayText(spray)).doesNotContain("Dose:");
        spray.setTakeMax(Float.POSITIVE_INFINITY);
        assertThat(UniqueMedicationList.displayText(spray)).doesNotContain("Dose:");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "", " "})
    void shouldNotUseTheCatalogueStrengthUnitForATabletCount(String storedName) {
        Drug tablet = drug(1, "Synthetic 25 mg");
        org.springframework.test.util.ReflectionTestUtils.setField(tablet, "customName", storedName);
        tablet.setDrugForm("TAB");
        tablet.setDosage(null);
        tablet.setSpecial(null);
        assertThat(UniqueMedicationList.displayText(tablet)).isEqualTo("Synthetic 25 mg Dose: 1 oral OD");
        assertThat(unique(tablet)[0].getFullOutLine()).doesNotContain("1 mg").contains("Dose: 1 oral OD");
    }

    @Test
    void shouldKeepDistinctTapersWhenTheParsedFirstStepMatches() {
        Drug first = drug(1, "Synthetic taper");
        Drug second = drug(2, "Synthetic taper");
        first.setSpecial("Synthetic taper\nTake 1 tab daily for 5 days then half a tab daily");
        second.setSpecial("Synthetic taper\nTake 1 tab daily for 5 days then half a tab twice daily");
        assertThat(uniqueIds(first, second)).containsExactly(2, 1);
        assertThat(new RxInformation().getCurrentMedication("1001")).contains("half a tab daily", "half a tab twice daily");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "then increase to 2 tabs daily if tolerated | then increase to 3 tabs daily if tolerated",
            "followed by increasing to 2 tabs daily if tolerated | followed by increasing to 3 tabs daily if tolerated",
            "then reduce to 1/2 tablets if tolerated | then reduce to 1/4 tablets if tolerated",
            "then 2 if tolerated | then 3 if tolerated",
            "then repeat in 7 days | then repeat in 14 days",
            "then stop for 7 days | then stop for 14 days",
            "then hold for 7 days and repeat | then hold for 14 days and repeat",
            "then stop if INR > 3 | then stop if INR > 4",
            "followed by a hold for 7 days | followed by a hold for 14 days",
            "then stop for 7 days, repeat cycle 4 times | then stop for 14 days, repeat cycle 4 times",
            "then 7 days off x 3 cycles | then 14 days off x 3 cycles"
    })
    void shouldKeepDifferentDoseChanges_whenOnlyTheInitialScheduleIsRecorded(String firstChange, String otherChange) {
        Drug first = drug(1, "Synthetic X");
        Drug other = drug(2, "Synthetic X");
        Drug renewal = drug(3, "Synthetic X");
        String start = "Synthetic X\n1 tab daily x 7 days ";
        first.setSpecial(start + firstChange + "\nQty:30 Repeats:0");
        other.setSpecial(start + otherChange + "\nQty:30 Repeats:0");
        renewal.setQuantity("60");
        renewal.setSpecial(start + firstChange + "\nQty:60 Repeats:0");

        assertThat(UniqueMedicationList.currentForDisplay(List.of(first, other, renewal)))
                .containsExactly(renewal, other);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0 | 0 | 10 units SC daily if glucose below 10 | 15 units SC daily if glucose above 10",
            "1 | 1 | 1 tab daily if glucose below 10 | 1 tab daily if glucose above 10",
            "0 | 1 | 1 tab daily | 2 tabs daily",
            "1 | 0 | 1 tab daily | 1-2 tabs daily",
            "3 | 3 | Take 300 mg/day in 3 divided doses x 10 days | Take 300 mg daily x 10 days",
            "3 | 3 | Take 300 mg/day in 3 divided doses x 10 days | Take 300 mg/day in 2 divided doses x 10 days"
    })
    void shouldDistinguishWrittenDoses_whenTheDailyFieldsMatch(
            float minimum, float maximum, String original, String different) {
        Drug first = drug(1, "Synthetic X");
        Drug other = drug(2, "Synthetic X");
        Drug renewal = drug(3, "Synthetic X");
        for (Drug row : List.of(first, other, renewal)) {
            row.setFreqCode("OD");
            row.setTakeMin(minimum);
            row.setTakeMax(maximum);
        }
        first.setSpecial("Synthetic X\n" + original);
        other.setSpecial("Synthetic X\n" + different);
        renewal.setSpecial("Synthetic X\n" + original + "\nQty:30 Repeats:2");

        assertThat(UniqueMedicationList.currentForDisplay(List.of(first, other, renewal)))
                .containsExactly(renewal, other);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1/2 | 0.5 | 0.5 | 0.5",
            "1   | 1.0 | 1   | 1",
            "1-2 | 1 to 2 | 1 | 2"
    })
    void shouldGroupTimedRenewals_whenOnlyTheSpellingOfTheDoseChanges(
            String original, String equivalent, float minimum, float maximum) {
        Drug first = drug(1, "Synthetic X");
        Drug renewal = drug(2, "Synthetic X");
        for (Drug row : List.of(first, renewal)) {
            row.setFreqCode("QAM");
            row.setTakeMin(minimum);
            row.setTakeMax(maximum);
        }
        first.setSpecial("Take " + original + " tablet every morning for 30 days");
        renewal.setSpecial("Take " + equivalent + " tablet every morning for 30 days");

        assertThat(UniqueMedicationList.currentForDisplay(List.of(first, renewal))).containsExactly(renewal);
    }

    @Test
    void shouldDistinguishClockTimes_whenBothSchedulesAreSavedAsDaily() {
        Drug morning = drug(1, "Synthetic X");
        Drug evening = drug(2, "Synthetic X");
        Drug renewal = drug(3, "Synthetic X");
        for (Drug drug : List.of(morning, evening, renewal)) {
            drug.setFreqCode("OD");
        }
        morning.setSpecial("Synthetic X\n1 tab at 8 am x 30 days");
        evening.setSpecial("Synthetic X\n1 tab at 8 pm x 30 days");
        renewal.setSpecial("Synthetic X\n1 tab at 8 am x 30 days\nQty:30 Repeats:2");

        assertThat(UniqueMedicationList.currentForDisplay(List.of(morning, evening, renewal)))
                .containsExactly(renewal, evening);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "QAM | Take 1 tablet QAM | 28 | 84",
            "QHS | Take 1 tablet QHS | 28 | 84",
            "QHS | Take 1 tablet QHS PRN | 28 | 84",
            "QAM | Take 1 tablet QAM PRN | 28 | 84",
            "OD | Take 1 tablet at 8 am | 28 | 84",
            "Q1Week | Take 1 tablet on Mondays | 4 | 12",
            "BID | Instill 1 drop in the left ear BID | 56 | 168"
    })
    void shouldMergeSingleStepRenewals_whenOnlyTheCourseLengthChanges(
            String frequency, String directions, String firstQuantity, String renewalQuantity) {
        Drug first = drug(1, "Synthetic X");
        Drug renewal = drug(2, "Synthetic X");
        for (Drug row : List.of(first, renewal)) {
            String days = row == first ? "28" : "84";
            String quantity = row == first ? firstQuantity : renewalQuantity;
            row.setMethod(directions.startsWith("Instill") ? "Instill" : "Take");
            row.setRoute(null);
            row.setFreqCode(frequency);
            row.setPrn(directions.endsWith("PRN"));
            row.setDuration(days);
            row.setDurUnit("D");
            row.setQuantity(quantity);
            row.setSpecial("Synthetic X\n" + directions + " for " + days + " days\nQty:" + quantity + " Repeats:0");
        }
        assertThat(UniqueMedicationList.currentForDisplay(List.of(first, renewal))).containsExactly(renewal);
    }

    @Test
    void shouldKeepDistinctTapers_whenTheOpeningPhaseHasADifferentLength() {
        Drug first = drug(1, "Synthetic X");
        Drug second = drug(2, "Synthetic X");
        first.setFreqCode("QAM");
        second.setFreqCode("QAM");
        first.setSpecial("Synthetic X\nTake 1 tablet QAM for 7 days then half a tablet QAM");
        second.setSpecial("Synthetic X\nTake 1 tablet QAM for 14 days then half a tablet QAM");
        assertThat(UniqueMedicationList.currentForDisplay(List.of(first, second))).containsExactly(second, first);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0 |    | 1 drop in the right eye and 2 drops in the left eye"
                    + " | 2 drops in the right eye and 1 drop in the left eye",
            "2 | OU | 2 drops in each eye | 2 drops total for both eyes",
            "1 |    | 1 drop in the left ear | 1 drop in the right ear",
            "1 |    | 1 spray in each nostril | 1 spray in the left nostril"
    })
    void shouldKeepDistinctSiteAllocations_whenTheSavedDoseAndRouteMatch(
            float amount, String route, String firstDose, String otherDose) {
        Drug first = drug(1, "Synthetic X");
        Drug other = drug(2, "Synthetic X");
        Drug renewal = drug(3, "Synthetic X");
        for (Drug row : List.of(first, other, renewal)) {
            row.setMethod("Instill");
            row.setTakeMin(amount);
            row.setTakeMax(amount);
            row.setRoute(route);
            row.setFreqCode("BID");
            row.setQuantity(row == renewal ? "60" : "30");
            row.setSpecial("Synthetic X\nInstill " + (row == other ? otherDose : firstDose)
                    + " BID for 7 days\nQty:" + row.getQuantity() + " Repeats:0");
        }

        assertThat(uniqueIds(first, other, renewal)).containsExactly(3, 2);
        assertThat(UniqueMedicationList.currentForDisplay(List.of(first, other, renewal)))
                .containsExactly(renewal, other);
    }

    @Test
    void shouldMergeEquivalentEyeDoses_whenTheRouteRecordsBothEyes() {
        Drug first = drug(1, "Synthetic X");
        Drug renewal = drug(2, "Synthetic X");
        for (Drug row : List.of(first, renewal)) {
            row.setMethod("Instill");
            row.setRoute("OU");
            row.setFreqCode("BID");
        }
        first.setSpecial("Synthetic X\nInstill 1 drop in each eye BID for 7 days");
        renewal.setSpecial("Synthetic X\nInstill 1 drop OU twice daily for 14 days");

        assertThat(uniqueIds(first, renewal)).containsExactly(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"then hold if systolic BP below 100", "then check BP and hold if low",
            "then INR. Do not take if INR > 3", "then INR, continue every other day",
            "then INR and continue only if INR < 3", "then INR, no further doses until reviewed",
            "then repeat labs in 7 days and resume if normal", "then return to clinic in 2 weeks, take as directed",
            "then d/c 3 days before surgery", "then switch to warfarin", "then return to previous dose"})
    void shouldKeepTheLaterInstruction_whenTheOtherPrescriptionContinuesDaily(String change) {
        Drug changed = drug(1, "Synthetic X");
        Drug continuous = drug(2, "Synthetic X");
        changed.setSpecial("Synthetic X\n1 tab daily x 7 days " + change);
        continuous.setSpecial("Synthetic X\n1 tab daily");

        assertThat(uniqueIds(changed, continuous)).containsExactly(2, 1);
        assertThat(UniqueMedicationList.currentForDisplay(List.of(changed, continuous)))
                .containsExactly(continuous, changed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"then stop", "then discontinue.", "then d/c", "then DC", "then review in 2 weeks",
            "then recheck BP in 2 days", "then repeat labs in 7 days", "then return to clinic in 2 weeks",
            "then INR in 3 days.", "then repeat INR after 24 hours"})
    void shouldMergeRenewals_whenTheFinalClauseAddsNoFurtherDose(String ending) {
        Drug first = drug(1, "Synthetic X");
        Drug renewal = drug(2, "Synthetic X");
        first.setSpecial("Synthetic X\n1 tab daily x 7 days " + ending);
        renewal.setSpecial("Synthetic X\n1 tab daily x 7 days");

        assertThat(uniqueIds(first, renewal)).containsExactly(2);
    }

    @Test
    void countedFormAbbreviationIsADoseUnitEvenForACatalogueDrug() {
        Drug tablet = drug(1, "Synthetic tablet");
        tablet.setCustomName(null);
        tablet.setDrugForm("Tablet");
        tablet.setDosage("250");
        tablet.setUnit("tab");
        tablet.setSpecial(null);
        assertThat(UniqueMedicationList.displayText(tablet)).isEqualTo("Synthetic tablet 250 Dose: 1 tab oral OD");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 large tube", "1 tube of 30g", "QS"})
    void shouldGroupVerifiedTextualDispensingAmounts_whenRenewingAnUnscheduledMedication(String amount) {
        String directions = "Synthetic cream\nApply as directed\nQty:";
        Drug first = drug(11, "Synthetic cream");
        first.setFreqCode(null);
        first.setExactMedicationDetails(amount, null, null, null);
        first.setSpecial(directions + amount + " Repeats:0");
        Drug latest = drug(12, "Synthetic cream");
        latest.setFreqCode(null);
        latest.setExactMedicationDetails("2", "tubes", null, null);
        latest.setSpecial(directions + "2 tubes Repeats:0");
        List<Drug> orders = List.of(first, latest);

        assertThat(UniqueMedicationList.currentForDisplay(orders)).containsExactly(latest);
        assertThat(UniqueMedicationList.currentImportLines(orders))
                .containsExactly("Synthetic cream Apply as directed Qty:2 tubes Repeats:0");

        first.setSpecial(directions + "1 large tube per affected area Repeats:0");
        assertThat(UniqueMedicationList.currentForDisplay(orders)).containsExactly(latest, first);
    }

    @Test
    void shouldImportTheLatestQuantity_whenRenewalsArriveInEitherOrder() {
        Drug older = drug(11, "Synthetic renewal");
        Drug newer = drug(12, "Synthetic renewal");
        older.setSpecial("Synthetic renewal\n\n1 tab daily\nQty:15");
        newer.setSpecial("Synthetic renewal\n1 tab daily\nQty:30");
        String expected = "Synthetic renewal 1 tab daily Qty:30";
        assertThat(UniqueMedicationList.currentImportLines(List.of(older, newer))).containsExactly(expected);
        assertThat(UniqueMedicationList.currentImportLines(List.of(newer, older))).containsExactly(expected);
    }

    @Test
    void shouldSkipBlankRowsButKeepUnidentifiedDirections_whenImportingCurrentMedications() {
        Drug blank = new Drug();
        Drug first = new Drug();
        Drug second = new Drug();
        first.setSpecial("One daily");
        second.setSpecial("One daily");
        assertThat(UniqueMedicationList.currentImportLines(List.of(blank, first, second)))
                .containsExactly("One daily", "One daily");
    }

    @Test
    void shouldPreferTheRecordedDoseAndKeepPrn_whenCatalogueStrengthIsAlsoPresent() {
        Drug row = drug(1, "Synthetic liquid");
        row.setCustomName(null);
        row.setSpecial(null);
        row.setCdsDoseText("2.5");
        row.setPrn(true);
        assertThat(UniqueMedicationList.displayText(row)).isEqualTo("Synthetic liquid 10 Dose: 2.5 mg oral OD PRN");
    }

    @Test
    void shouldShowOnlySupportedBounds_whenRecordedDoseLimitsAreIncompleteOrInvalid() {
        Drug liquid = drug(1, "Synthetic liquid");
        liquid.setSpecial(null);
        liquid.setDosage(null);
        liquid.setUnit("mL");
        liquid.setTakeMin(2);
        liquid.setTakeMax(-1);
        assertThat(UniqueMedicationList.displayText(liquid)).isEqualTo("Synthetic liquid Dose: min 2 mL oral OD");
        liquid.setTakeMax(1);
        assertThat(UniqueMedicationList.displayText(liquid)).isEqualTo("Synthetic liquid oral OD");
        liquid.setTakeMax(Float.POSITIVE_INFINITY);
        assertThat(UniqueMedicationList.displayText(liquid)).isEqualTo("Synthetic liquid oral OD");
    }

    @Test
    void shouldIgnoreThePlaceholderDate_whenTheStartOfAnOpenCourseIsUnknown() {
        Drug row = drug(1, "Synthetic ongoing");
        row.setEndDate(null);
        row.setRxDate(daysFromToday(1));
        assertThat(UniqueMedicationList.isActive(row)).isFalse();
        row.setStartDateUnknown(true);
        assertThat(UniqueMedicationList.isActive(row)).isTrue();
    }

    @Test
    void shouldMergeRenewals_whenOnlyThePharmacyNoteMentionsAnotherStep() {
        Drug older = drug(1, "Synthetic renewal");
        Drug newer = drug(2, "Synthetic renewal");
        newer.setSpecialInstruction("Check stock then call the clinic");
        newer.setSpecial("Synthetic renewal\n1 tab once daily\n" + newer.getSpecialInstruction());
        assertThat(uniqueIds(older, newer)).containsExactly(2);
    }

    @Test
    void shouldIgnorePharmacyNotesAndRepeatCountsOnOtherwiseIdenticalTapers() {
        Drug first = drug(1, "Synthetic taper");
        Drug second = drug(2, "Synthetic taper");
        for (Drug row : List.of(first, second)) {
            row.setSpecialInstruction("Pharmacy note " + row.getId());
            row.setQuantity(null);
            row.setRepeat(row.getId());
            row.setSpecial("Synthetic taper\n1 tab daily then half a tab daily\n" + row.getSpecialInstruction()
                    + "\nRepeats:" + row.getRepeat());
        }
        assertThat(uniqueIds(first, second)).containsExactly(2);
    }

    @Test
    void shouldPreserveAllDosesOnce_whenReviewingNestedAndPreloadedCharts() {
        var merges = mock(DemographicMergeResolver.class);
        registerMock(DemographicMergeResolver.class, merges);
        var security = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        registerMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class, security);
        var caller = new LoggedInInfo();
        var local = drug(1, "Local");
        var child = drug(2, "Child");
        child.setDemographicId(1002);
        var nested = drug(3, "Nested");
        nested.setDemographicId(1003);
        when(merges.findHead(1001)).thenReturn(1001);
        when(merges.getTail(1001)).thenReturn(new ArrayList<>(List.of("1002", "1003")));
        for (int chart : List.of(1002, 1003)) {
            when(merges.findHead(chart)).thenReturn(1001);
            when(security.hasPrivilege(caller, "_rx", "r", chart)).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(caller, chart)).thenReturn(true);
        }
        var manager = mock(CaseManagementManager.class);
        registerMock(CaseManagementManager.class, manager);
        when(manager.getCurrentPrescriptions(1001)).thenReturn(List.of(local, child));
        when(manager.getCurrentPrescriptions(1003)).thenReturn(List.of(nested));

        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, null, null, null))
                .containsExactly(local, child, nested);
        org.mockito.Mockito.verify(manager, org.mockito.Mockito.never()).getCurrentPrescriptions(1002);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "ambiguous", "detached", "changed", "unresolved"})
    void shouldRefuseIncompleteMedicationLists_whenMembershipIsUncertain(String problem) {
        var merges = mock(DemographicMergeResolver.class);
        registerMock(DemographicMergeResolver.class, merges);
        when(merges.findHead(1001)).thenReturn(1001);
        var row = drug(1, "Local");
        switch (problem) {
            case "missing" -> when(merges.findHead(1001)).thenReturn(1002);
            case "ambiguous" -> when(merges.getTail(1001)).thenReturn(new ArrayList<>(List.of("1002")));
            case "detached" -> row.setDemographicId(1002);
            case "unresolved" -> when(merges.findHead(1001)).thenReturn(null);
            case "changed" -> {
                when(merges.findHead(1002)).thenReturn(1001);
                when(merges.getTail(1001)).thenReturn(new ArrayList<>()).thenReturn(new ArrayList<>(List.of("1002")));
            }
        }
        org.assertj.core.api.Assertions.assertThatIllegalStateException().isThrownBy(() ->
                RxMedicationReview.complete(new LoggedInInfo(), 1001, List.of(row), ignored -> List.of()));
    }

    @Test
    void shouldIncludeSuspendedImportsInInactive_withoutChangingCurrentOrArchivedVisibility() {
        var manager = mock(CaseManagementManager.class);
        registerMock(CaseManagementManager.class, manager);
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(1001)).thenReturn(1001);
        registerMock(DemographicMergeResolver.class, merges);
        var caller = new LoggedInInfo();
        Drug current = drug(1, "Current");
        Drug suspended = drug(2, "Suspended import");
        suspended.setCdsCurrentness("SUSPENDED");
        Drug expired = drug(3, "Expired");
        expired.setEndDate(daysFromToday(-2));
        Drug archived = drug(4, "Archived");
        archived.setArchived(true);
        var history = List.of(current, suspended, expired, archived);
        when(manager.getPrescriptions(caller, 1001, true)).thenReturn(history);
        when(manager.getCurrentPrescriptions(1001)).thenReturn(List.of(current, expired));

        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, "inactive", null, null)).containsExactly(suspended, expired);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, "active", null, null)).containsExactly(current);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, null, null, null)).containsExactly(current, expired);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, true, null, null, null)).containsExactlyElementsOf(history);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, true, "inactive", null, null)).containsExactly(suspended, expired, archived);
    }

    @Test
    void shouldPlaceEachUnarchivedMedicationOnce_inTheCombinedProfile() {
        var manager = mock(CaseManagementManager.class);
        registerMock(CaseManagementManager.class, manager);
        var merges = mock(DemographicMergeResolver.class);
        when(merges.findHead(1001)).thenReturn(1001);
        registerMock(DemographicMergeResolver.class, merges);
        var caller = new LoggedInInfo();
        Drug active = drug(1, "Current acute");
        Drug longTerm = drug(2, "Suspended long term");
        longTerm.setLongTerm(true);
        longTerm.setCdsCurrentness("SUSPENDED");
        Drug acute = drug(3, "Suspended acute");
        acute.setCdsCurrentness("SUSPENDED");
        Drug outside = drug(4, "External");
        outside.setOutsideProviderName("Outside");
        Drug imported = drug(5, "External suspended");
        imported.setOutsideProviderOhip("123");
        imported.setLongTerm(true);
        imported.setCdsCurrentness("SUSPENDED");
        Drug archived = drug(6, "Archived");
        archived.setArchived(true);
        when(manager.getPrescriptions(caller, 1001, true))
                .thenReturn(List.of(active, longTerm, acute, outside, imported, archived));

        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, null, "true", "internal"))
                .containsExactly(longTerm);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, "active", "acute", "internal"))
                .containsExactly(active);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, "inactive", "acute", "internal"))
                .containsExactly(acute);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, null, null, "external"))
                .containsExactly(outside, imported);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, null, "true", null))
                .containsExactly(longTerm, imported);
        assertThat(RxPatientData.getMedicationProfile(caller, 1001, false, null, "acute", null))
                .containsExactly(active, acute, outside);
    }

    @Test
    void shouldUseTheSameActiveState_forUndatedLongTermAndImportedRows() {
        Drug row = drug(1, "Synthetic medication");
        row.setLongTerm(true);
        row.setEndDate(null);
        row.setRxStatus("New");
        assertThat(UniqueMedicationList.isActive(row)).isFalse();
        row.setRxStatus("Active");
        assertThat(UniqueMedicationList.isActive(row)).isTrue();
        row.setRxStatus("Suspended");
        assertThat(UniqueMedicationList.isActive(row)).isFalse();
        row.setCdsCurrentness("CURRENT");
        assertThat(UniqueMedicationList.isActive(row)).isTrue();
        row.setArchived(true);
        assertThat(UniqueMedicationList.isActive(row)).isFalse();
        row.setArchived(false);
        row.setCdsCurrentness("SUSPENDED");
        assertThat(UniqueMedicationList.isActive(row)).isFalse();
    }

    @Test
    void shouldCheckExplicitlyActiveHomeMaintenanceMedicationEvenWhenMarkedPast() {
        Drug home = drug(1, "Synthetic home medication");
        home.setPastMed(true);
        home.setLongTerm(true);
        home.setRxStatus("Active");
        home.setEndDate(null);
        assertThat(unique(home)[0].isCurrent()).isTrue();
        assertThat(data.getActivePrescriptionsByPatient(1001)).hasSize(1);
        home.setEndDate(daysFromToday(-5));
        assertThat(data.getActivePrescriptionsByPatient(1001)).hasSize(1);
        home.setRxStatus(null);
        assertThat(UniqueMedicationList.currentImportLines(List.of(home))).isEmpty();
        home.setRxStatus("Suspended");
        assertThat(data.getActivePrescriptionsByPatient(1001)).isEmpty();
    }

    private static Stream<String> stoppedStatuses() {
        return Stream.of("suspended", "Aborted", "COMPLETED", "Obsolete", "Nullified");
    }

    @ParameterizedTest
    @MethodSource("stoppedStatuses")
    void shouldOverrideLongTermAndRemainingDays_whenCourseIsStopped(String status) {
        Drug stopped = drug(1, "Synthetic maintenance");
        stopped.setLongTerm(true);
        stopped.setRxStatus(status);

        assertThat(UniqueMedicationList.isActive(stopped)).isFalse();
        assertThat(unique(stopped)[0].isCurrent()).isFalse();
        assertThat(UniqueMedicationList.currentForDisplay(List.of(stopped))).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("stoppedStatuses")
    void shouldExcludeStoppedMaintenanceFromCurrentLists_whenTheLegacyQueryReturnsIt(String status) {
        Drug active = drug(1, "Synthetic active");
        active.setAtc("A01AA01");
        active.setRegionalIdentifier("12345678");
        active.setLongTerm(true);
        active.setEndDate(daysFromToday(-5));
        active.setRxStatus("Active");
        Drug stopped = drug(2, "Synthetic stopped");
        stopped.setAtc("A01AA02");
        stopped.setRegionalIdentifier("12345679");
        stopped.setLongTerm(true);
        stopped.setEndDate(daysFromToday(-5));
        stopped.setRxStatus(status);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(active, stopped));

        // Long-term status alone qualifies a legacy candidate, even after the course end date.
        var candidates = data.getPrescriptionsByPatientHideDeleted(1001);
        assertThat(candidates).extracting(RxPrescriptionData.Prescription::getDrugId).containsExactly(1, 2);
        assertThat(candidates[1].isCurrent()).isFalse();
        assertThat(data.getActivePrescriptionsByPatient(1001))
                .extracting(RxPrescriptionData.Prescription::getDrugId).containsExactly(1);
        List<?> atcCodes = data.getCurrentATCCodesByPatient(1001);
        assertThat(atcCodes).isEqualTo(List.of("A01AA01"));
        assertThat(data.getCurrentRegionalIdentifiersCodesByPatient(1001)).containsExactly("12345678");
    }

    @ParameterizedTest
    @CsvSource({"Legacy, 1, true", "Legacy, -1, false", ", 1, true", ", -1, false"})
    void shouldUseCourseDates_whenNativeStatusIsUnknownOrAbsent(String status, int endDay, boolean expected) {
        Drug nativeDrug = drug(1, "Synthetic course");
        nativeDrug.setRxStatus(status);
        nativeDrug.setEndDate(daysFromToday(endDay));

        assertThat(UniqueMedicationList.isActive(nativeDrug)).isEqualTo(expected);
        assertThat(unique(nativeDrug)[0].isCurrent()).isEqualTo(expected);
    }

    @Test
    void shouldWaitForKnownStartDay_whenCourseHasNoEndDate() {
        Drug planned = drug(1, "Synthetic future");
        planned.setEndDate(null);
        planned.setRxDate(daysFromToday(1));
        assertThat(unique(planned)[0].isCurrent()).isFalse();
        assertThat(data.getActivePrescriptionsByPatient(1001)).isEmpty();
        planned.setStartDateUnknown(true);
        assertThat(unique(planned)[0].isCurrent()).isTrue();
        assertThat(UniqueMedicationList.isActive(planned)).isTrue();
        planned.setStartDateUnknown(false);
        planned.setRxDate(daysFromToday(0));
        assertThat(unique(planned)[0].isCurrent()).isTrue();
        assertThat(data.getActivePrescriptionsByPatient(1001)).hasSize(1);
    }

    @Test
    void shouldKeepRegimenCurrentForChartPrinting_whenNewestCopyHasNoEndDate() {
        Drug dated = drug(1, "Synthetic maintenance");
        Drug undated = drug(2, "Synthetic maintenance");
        undated.setEndDate(null);
        assertThat(unique(dated, undated)).singleElement().satisfies(prescription -> {
            assertThat(prescription.getDrugId()).isEqualTo(2);
            assertThat(prescription.isCurrent()).isTrue();
        });
    }

    @Test
    void shouldKeepNotesAndUndatedHistoryOutOfCurrentMedications_withoutLosingHistory() {
        Drug note = drug(1, "Synthetic note");
        note.setCustomNote(true);
        Drug past = drug(2, "Synthetic past");
        past.setEndDate(null);
        past.setPastMed(true);
        Drug stopped = drug(3, "Synthetic stopped");
        stopped.setEndDate(null);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(note, past, stopped));
        for (String status : List.of("New", "Completed", "Aborted", "Suspended", "Obsolete", "Nullified", "completed", "SUSPENDED")) {
            stopped.setRxStatus(status);
            assertThat(new RxInformation().getCurrentMedication("1001")).as(status).isEmpty();
            assertThat(data.getActivePrescriptionsByPatient(1001)).as(status).isEmpty();
        }
        assertThat(uniqueIds(note, past, stopped)).containsExactly(3, 2, 1);
    }

    @Test
    void shouldKeepConcurrentRegimensAndActiveCourses_inCurrentMedicationText() {
        Drug lastDay = drug(1, "Synthetic concurrent");
        lastDay.setEndDate(daysFromToday(0));
        Drug longTerm = drug(2, "Synthetic concurrent");
        longTerm.setLongTerm(true);
        longTerm.setEndDate(daysFromToday(-5));
        longTerm.setFreqCode("BID");
        longTerm.setSpecial("Synthetic concurrent twice daily");
        Drug openEnded = drug(3, "Synthetic undated");
        openEnded.setEndDate(null);
        Drug expired = drug(4, "Synthetic expired");
        expired.setEndDate(daysFromToday(-5));
        Drug imported = drug(5, "Synthetic imported");
        imported.setEndDate(daysFromToday(-5));
        imported.setCdsCurrentness("CURRENT");
        Drug suspended = drug(6, "Synthetic suspended");
        suspended.setCdsCurrentness("SUSPENDED");
        suspended.setLongTerm(true);
        suspended.setEndDate(null);
        when(dao.findByDemographicId(1001)).thenReturn(List.of(lastDay, longTerm, openEnded, expired, imported, suspended));

        assertThat(new RxInformation().getCurrentMedication("1001").lines().toList()).satisfiesExactly(
                line -> assertThat(line).startsWith("Synthetic imported"),
                line -> assertThat(line).startsWith("Synthetic undated"),
                line -> assertThat(line).isEqualTo("Synthetic concurrent twice daily"),
                line -> assertThat(line).startsWith("Synthetic concurrent  1 tab once daily"));
    }

    @Test
    void shouldListTheDiscontinuedRenewal_ratherThanAnExpiredPredecessor() {
        Drug expired = drug(1, "Synthetic X");
        expired.setEndDate(daysFromToday(-30));
        Drug discontinued = drug(2, "Synthetic X");
        discontinued.setArchived(true);
        discontinued.setArchivedReason(Drug.NO_LONGER_NECESSARY);
        RxPrescriptionData.Prescription[] prescriptions = unique(expired, discontinued);
        assertThat(prescriptions).extracting(RxPrescriptionData.Prescription::getDrugId).containsExactly(2);
        assertThat(prescriptions[0].isArchived()).isTrue();
    }

    @Test
    void shouldListALongTermCopy_ratherThanANewerExpiredCopy() {
        Drug longTerm = drug(1, "Synthetic X");
        longTerm.setLongTerm(true);
        longTerm.setEndDate(daysFromToday(-30));
        Drug expired = drug(2, "Synthetic X");
        expired.setEndDate(daysFromToday(-10));
        assertThat(uniqueIds(longTerm, expired)).containsExactly(1);
    }

    @Test
    void shouldSkipDeletedRows_withoutHidingAnOlderActiveEntry() {
        Drug active = drug(1, "Synthetic X");
        Drug deleted = drug(2, "Synthetic X");
        deleted.setArchived(true);
        deleted.setArchivedReason(Drug.DELETED);
        assertThat(uniqueIds(active, deleted)).containsExactly(1);
    }

    @Test
    void shouldIgnoreDisplayVisibility_whenChoosingTheNewestEquivalentEntry() {
        Drug older = drug(1, "Synthetic X");
        Drug newer = drug(2, "Synthetic X");
        older.setHideFromDrugProfile(false);
        newer.setHideFromDrugProfile(true);
        newer.setHideFromCpp(true);
        RxPrescriptionData.Prescription[] prescriptions = unique(older, newer);
        assertThat(prescriptions).extracting(RxPrescriptionData.Prescription::getDrugId).containsExactly(2);
        assertThat(prescriptions[0].isHideCpp()).isTrue();
    }

    @Test
    void shouldRetainEntries_whenProductIdentityIsUnavailable() {
        Drug first = drug(1, null);
        Drug second = drug(2, null);
        first.setGcnSeqNo(null);
        second.setGcnSeqNo(null);
        assertThat(uniqueIds(first, second)).containsExactly(2, 1);
    }

    @ParameterizedTest
    @CsvSource({"Synthetic generic,", ", 12345678"})
    void shouldUseTheSameProductIdentityForChartAndImport_whenNamesAreIncomplete(String generic, String identifier) {
        Drug first = drug(1, null);
        Drug renewal = drug(2, null);
        for (Drug row : List.of(first, renewal)) {
            row.setGenericName(generic);
            row.setRegionalIdentifier(identifier);
            row.setSpecial("Apply once daily");
        }
        assertThat(UniqueMedicationList.select(List.of(first, renewal))).containsExactly(renewal);
        assertThat(UniqueMedicationList.currentImportLines(List.of(first, renewal))).containsExactly("Apply once daily");
    }

    @Test
    void shouldKeepUnidentifiedRowsInHistory_butSkipEmptyImportLines() {
        Drug empty = new Drug();
        empty.setId(1);
        empty.setRxDate(daysFromToday(-1));
        empty.setEndDate(daysFromToday(1));
        assertThat(UniqueMedicationList.select(java.util.Arrays.asList(null, empty))).containsExactly(empty);
        assertThat(UniqueMedicationList.currentImportLines(List.of(empty))).isEmpty();
    }

    @Test
    void shouldRetainAllEntries_inTheFullPrescriptionHistory() {
        Drug older = drug(1, "Synthetic X");
        Drug newer = drug(2, "Synthetic X");
        when(dao.findByDemographicIdOrderByPosition(1001, false)).thenReturn(List.of(older, newer));
        assertThat(data.getPrescriptionsByPatient(1001)).extracting(RxPrescriptionData.Prescription::getDrugId)
                .containsExactly(1, 2);
    }

    @Test
    void shouldNotReorderTheDaoResultList_whenSelectingEntries() {
        List<Drug> source = new ArrayList<>(List.of(drug(1, "X"), drug(2, "Y")));
        when(dao.findByDemographicId(1001)).thenReturn(source);
        assertThat(data.getUniquePrescriptionsByPatient(1001)).extracting(RxPrescriptionData.Prescription::getDrugId)
                .containsExactly(2, 1);
        assertThat(source).extracting(Drug::getId).containsExactly(1, 2);
    }

    @Test
    void shouldReturnEmpty_whenNoPrescriptionsExist() {
        assertThat(unique()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"2,0,0,1", "2,-1,-1,1", "NaN,1,0,1", "1,Infinity,1,0", "2,1,0,0", "NaN,1,NaN,1", "1,3,2,3"})
    void shouldKeepConflictingOrInvalidBoundsSeparate_whenRenewalTextMatches(
            float firstMin, float firstMax, float secondMin, float secondMax) {
        Drug first = drug(1, "Synthetic X");
        Drug second = drug(2, "Synthetic X");
        first.setSpecial("Synthetic X\nTake as directed");
        second.setSpecial(first.getSpecial());
        first.setTakeMin(firstMin);
        first.setTakeMax(firstMax);
        second.setTakeMin(secondMin);
        second.setTakeMax(secondMax);

        assertThat(UniqueMedicationList.currentForDisplay(List.of(first, second))).containsExactly(second, first);
        first.setId(3);
        assertThat(UniqueMedicationList.currentForDisplay(List.of(first, second))).containsExactly(first, second);
    }

    @Test
    void shouldAllowCompatiblePartialDoseBounds_whenRenewalFillsAField() {
        Drug first = drug(1, "Synthetic X");
        Drug second = drug(2, "Synthetic X");
        first.setTakeMax(0);
        second.setTakeMin(-1);

        assertThat(uniqueIds(first, second)).containsExactly(2);
    }

    @Test
    void shouldKeepDistinctWeekdays_whenFrequencyCodesMatchAndOneDayIsRenewed() {
        Drug monday = drug(1, "Synthetic X");
        Drug thursday = drug(2, "Synthetic X");
        Drug renewal = drug(3, "Synthetic X");
        for (Drug row : List.of(monday, thursday, renewal)) {
            row.setFreqCode("Q1Week");
        }
        monday.setSpecial("Synthetic X\n1 tab on Mondays x 4 weeks\nQty:4 Repeats:0");
        thursday.setSpecial("Synthetic X\n1 tab on Thursdays x 4 weeks\nQty:4 Repeats:0");
        renewal.setSpecial("Synthetic X\n1 tab on Mondays x 4 weeks\nQty:8 Repeats:1");

        assertThat(uniqueIds(monday, thursday, renewal)).containsExactly(3, 2);
        assertThat(UniqueMedicationList.currentForDisplay(List.of(renewal, monday, thursday)))
                .containsExactly(renewal, thursday);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3, 5})
    void shouldKeepOneActiveRegimen_whenAnArchivedRowLacksFrequencyAndCourseLengthChanged(int archivedId) {
        Drug renewal = drug(4, "Synthetic X");
        renewal.setSpecial("Synthetic X\nTake 1 tablet daily for 30 days");
        Drug archived = drug(archivedId, "Synthetic X");
        archived.setSpecial(renewal.getSpecial());
        archived.setArchived(true);
        archived.setFreqCode(null);
        Drug original = drug(2, "Synthetic X");
        original.setSpecial("Synthetic X\nTake 1 tablet daily for 60 days");

        assertThat(UniqueMedicationList.currentForDisplay(List.of(original, archived, renewal)))
                .containsExactly(renewal);
        assertThat(uniqueIds(renewal, original, archived)).containsExactly(4);
    }

    @Test
    void shouldNotTransitivelyCollapseDistinctRegimens_throughBlankFrequencyRow() {
        Drug bid = drug(3, "Synthetic X");
        bid.setFreqCode("BID");
        bid.setSpecial("Synthetic X\nTake 1 tab as directed\nQty:30 Repeats:0");

        Drug blankFreq = drug(2, "Synthetic X");
        blankFreq.setFreqCode(null);
        blankFreq.setSpecial("Synthetic X\nTake 1 tab as directed\nQty:30 Repeats:0");

        Drug tid = drug(1, "Synthetic X");
        tid.setFreqCode("TID");
        tid.setSpecial("Synthetic X\nTake 1 tab as directed\nQty:30 Repeats:0");

        assertThat(uniqueIds(bid, blankFreq, tid)).containsExactly(3, 1);

        // A missing frequency in the newest record cannot stand in for either known schedule.
        blankFreq.setId(4);
        assertThat(uniqueIds(bid, blankFreq, tid)).containsExactly(3, 1);
        assertThat(UniqueMedicationList.currentForDisplay(List.of(blankFreq, tid, bid))).containsExactly(bid, tid);
        tid.setId(5);
        blankFreq.setId(6);
        assertThat(uniqueIds(bid, blankFreq, tid)).containsExactly(5, 3);

        // An ambiguous active record still takes precedence over an archived sibling.
        tid.setArchived(true);
        assertThat(uniqueIds(bid, blankFreq, tid)).containsExactly(6, 3);
    }

    @Test
    void shouldCollapseLocalizedDispensingFootersAndNegativeSentinelDoses_whileRejectingNonFiniteDoses() {
        Drug fr = freeText(1, "Synthetic X\nAppliquer BID\nQt\u00e9/Mitte:30 R\u00e9p\u00e9titions:1");
        Drug es = freeText(2, "Synthetic X\nAppliquer BID\nCant/Mitte:60 Repite:2");
        assertThat(uniqueIds(fr, es)).containsExactly(2);

        // Negative sentinel (-1f) is treated as unspecified like 0f during backfill; NaN/-Infinity never collapse.
        Drug negSentinel = drug(1, "Synthetic X");
        negSentinel.setTakeMin(-1f);
        negSentinel.setTakeMax(-1f);
        negSentinel.setSpecial("Synthetic X\nTake 1 tab daily\nQty:30 Repeats:0");
        Drug positive = drug(2, "Synthetic X");
        positive.setSpecial("Synthetic X\nTake 1 tab daily\nQty:30 Repeats:0");
        assertThat(uniqueIds(negSentinel, positive)).containsExactly(2);
        assertThat(uniqueIds(positive, negSentinel)).containsExactly(2);

        Drug nanDose = drug(3, "Synthetic X");
        nanDose.setTakeMin(Float.NaN);
        nanDose.setSpecial("Synthetic X\nTake 1 tab daily\nQty:30 Repeats:0");
        Drug negInfDose = drug(4, "Synthetic X");
        negInfDose.setTakeMin(Float.NEGATIVE_INFINITY);
        negInfDose.setSpecial("Synthetic X\nTake 1 tab daily\nQty:30 Repeats:0");
        assertThat(uniqueIds(positive, nanDose)).containsExactly(3, 2);
        assertThat(uniqueIds(positive, negInfDose)).containsExactly(4, 2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Synthetic X", "Synthetic PRN"})
    void shouldKeepScheduledAndPrnRegimensSeparate_whenOnlyRouteIsBackfilled(String product) {
        Drug scheduled = drug(1, product);
        scheduled.setFreqCode("Q4H");
        scheduled.setRoute(null);
        scheduled.setSpecial(product + "\nTake 1 tab q4h\nQty:30 Repeats:0");
        Drug asNeeded = drug(2, product);
        asNeeded.setFreqCode("Q4H");
        asNeeded.setPrn(true);
        asNeeded.setSpecial(scheduled.getSpecial());

        assertThat(uniqueIds(scheduled, asNeeded)).containsExactly(2, 1);
        scheduled.setId(3);
        assertThat(uniqueIds(scheduled, asNeeded)).containsExactly(3, 2);
    }

    @Test
    void shouldRecognizeWrittenAsNeededUse_whenRenewalAlsoFillsRoute() {
        Drug earlier = drug(1, "Synthetic X");
        earlier.setRoute(null);
        earlier.setSpecial("Synthetic X\nTake 1 tab daily as needed\nQty:30 Repeats:0");
        Drug renewal = drug(2, "Synthetic X");
        renewal.setPrn(true);
        renewal.setSpecial(earlier.getSpecial());

        assertThat(uniqueIds(earlier, renewal)).containsExactly(2);
    }

    @Test
    void shouldCollapseDirectionalPrnBackfill_withoutCollapsingExplicitPrnFreeTextWithScheduled() {
        // Post-upgrade PRN row backfilling each structured column collapses with pre-upgrade non-PRN row (both orders).
        for (int field = 0; field < 5; field++) {
            Drug earlier = drug(1, "Synthetic X");
            earlier.setSpecial("Synthetic X\nTake 1 tab q4h prn\nQty:30 Repeats:0");
            earlier.setPrn(false);
            if (field == 0) earlier.setTakeMin(0f);
            if (field == 1) earlier.setTakeMax(0f);
            if (field == 2) earlier.setFreqCode(null);
            if (field == 3) earlier.setRoute(null);
            if (field == 4) earlier.setMethod(null);

            Drug later = drug(2, "Synthetic X");
            later.setSpecial("Synthetic X\nTake 1 tab q4h prn\nQty:60 Repeats:1");
            later.setPrn(true);

            assertThat(uniqueIds(earlier, later)).as("forward backfill field " + field).containsExactly(2);

            // Reverse ID order exercises the same backfill with the PRN row listed second.
            earlier.setId(4);
            later.setId(3);
            assertThat(uniqueIds(earlier, later)).as("reverse backfill field " + field).containsExactly(4);
        }

        // Explicit PRN free-text must NEVER collapse with a scheduled non-PRN row sharing identical written text.
        Drug scheduled = drug(1, "Synthetic X");
        scheduled.setSpecial("Synthetic X\nTake 1 tab q4h\nQty:30 Repeats:0");
        scheduled.setPrn(false);
        Drug prnFreeText = freeText(2, "Synthetic X\nTake 1 tab q4h\nQty:30 Repeats:0");
        prnFreeText.setPrn(true);
        assertThat(uniqueIds(scheduled, prnFreeText)).containsExactly(2, 1);

        // Reverse order (scheduled newer than PRN free-text) also stays separate.
        scheduled.setId(4);
        prnFreeText.setId(3);
        assertThat(uniqueIds(scheduled, prnFreeText)).containsExactly(4, 3);

        // Two free-text rows differing only in PRN stay separate.
        Drug freeNonPrn = freeText(5, "Synthetic X\nApply as directed\nQty:1 Repeats:0");
        freeNonPrn.setPrn(false);
        Drug freePrn = freeText(6, "Synthetic X\nApply as directed\nQty:1 Repeats:0");
        for (Drug row : List.of(freeNonPrn, freePrn)) {
            row.setRoute(null);
            row.setMethod(null);
        }
        freePrn.setPrn(true);
        assertThat(uniqueIds(freeNonPrn, freePrn)).containsExactly(6, 5);

        // Blank writtenDirections never falls back to backfill matching; equal zero takeMax is not a backfill.
        Drug blankSpecialA = drug(7, "Synthetic X");
        blankSpecialA.setSpecial("   ");
        blankSpecialA.setFreqCode("OD");
        Drug blankSpecialB = drug(8, "Synthetic X");
        blankSpecialB.setSpecial("");
        blankSpecialB.setFreqCode("BID");
        assertThat(uniqueIds(blankSpecialA, blankSpecialB)).containsExactly(8, 7);

        Drug bothZeroMaxA = drug(9, "Synthetic X");
        bothZeroMaxA.setTakeMax(0f);
        bothZeroMaxA.setPrn(false);
        Drug bothZeroMaxB = drug(10, "Synthetic X");
        bothZeroMaxB.setTakeMax(0f);
        bothZeroMaxB.setPrn(true);
        assertThat(uniqueIds(bothZeroMaxA, bothZeroMaxB)).containsExactly(10, 9);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Synthetic X", "Synthetic X\n\nQty:30 Repeats:0", "Synthetic X 10\nQty:30 Repeats:0"})
    void shouldKeepRecordedRegimenWhenOnlyTheGeneratedHeadingMatches(String special) {
        Drug scheduled = drug(1, "Synthetic X");
        scheduled.setFreqCode("BID");
        scheduled.setSpecial(special);
        Drug incomplete = drug(2, "Synthetic X");
        incomplete.setTakeMin(0);
        incomplete.setTakeMax(0);
        incomplete.setFreqCode(null);
        incomplete.setSpecial(special);

        assertThat(UniqueMedicationList.currentForDisplay(List.of(scheduled, incomplete)))
                .containsExactly(incomplete, scheduled);
        scheduled.setId(3);
        assertThat(uniqueIds(scheduled, incomplete)).containsExactly(3, 2);

        // Identical structured regimens still merge without written directions.
        incomplete.setTakeMin(1);
        incomplete.setTakeMax(1);
        incomplete.setFreqCode("BID");
        assertThat(uniqueIds(scheduled, incomplete)).containsExactly(3);
    }
}
