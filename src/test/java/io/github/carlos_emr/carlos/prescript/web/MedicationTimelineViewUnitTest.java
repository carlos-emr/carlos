/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;

/**
 * Unit tests for {@link MedicationTimelineView}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("prescript")
class MedicationTimelineViewUnitTest {

    @Test
    void shouldMapReasonsAndKinds_whenBuildingTimelineView() {
        MedicationTimeline.Course interval = new MedicationTimeline.Course(
                10, "FAKE Med A", "1 tab daily",
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 10),
                MedicationTimeline.Kind.INTERVAL, false, null);
        MedicationTimeline.Course startOnly = new MedicationTimeline.Course(
                11, "FAKE Med B", "2 tabs daily",
                LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 1),
                MedicationTimeline.Kind.START, true, "Active");
        MedicationTimeline.Course endOnly = new MedicationTimeline.Course(
                12, "FAKE Med B", "2 tabs daily",
                LocalDate.of(2026, 2, 5), LocalDate.of(2026, 2, 5),
                MedicationTimeline.Kind.END, false, "Historical");
        MedicationTimeline.Course writtenOnly = new MedicationTimeline.Course(
                13, "FAKE Med B", "2 tabs daily",
                LocalDate.of(2026, 2, 6), LocalDate.of(2026, 2, 6),
                MedicationTimeline.Kind.WRITTEN, false, null);
        MedicationTimeline.Course singleDate = new MedicationTimeline.Course(
                14, "FAKE Med B", "2 tabs daily",
                LocalDate.of(2026, 2, 7), LocalDate.of(2026, 2, 7),
                MedicationTimeline.Kind.SINGLE_DATE, false, null);

        Map<String, List<MedicationTimeline.Course>> products = new LinkedHashMap<>();
        products.put("DIN1", List.of(interval));
        products.put("DIN2", List.of(startOnly, endOnly, writtenOnly, singleDate));

        List<MedicationTimeline.Omission> omissions = List.of(
                new MedicationTimeline.Omission("", MedicationTimeline.Reason.NO_NAME),
                new MedicationTimeline.Omission("FAKE Omitted", MedicationTimeline.Reason.NOT_SELECTED),
                new MedicationTimeline.Omission("FAKE Reversed", MedicationTimeline.Reason.REVERSED_DATES),
                new MedicationTimeline.Omission("FAKE Error", MedicationTimeline.Reason.ENTERED_IN_ERROR),
                new MedicationTimeline.Omission("FAKE Null", MedicationTimeline.Reason.NULLIFIED),
                new MedicationTimeline.Omission("FAKE RxErr", MedicationTimeline.Reason.PRESCRIBING_ERROR),
                new MedicationTimeline.Omission("FAKE Super", MedicationTimeline.Reason.SUPERSEDED),
                new MedicationTimeline.Omission("FAKE NoDate", MedicationTimeline.Reason.NO_DATE));

        MedicationTimeline timeline = new MedicationTimeline(products, Set.of("DIN1"), omissions, 2);

        MedicationTimelineView view = MedicationTimelineView.of("42", timeline);

        assertThat(view.getDemographicNo()).isEqualTo("42");
        assertThat(view.isAnySelected()).isTrue();
        assertThat(view.isShowOmissions()).isTrue();
        assertThat(view.isProductsEmpty()).isFalse();
        assertThat(view.getNoteCount()).isEqualTo(2);
        assertThat(view.isMultiplePanels()).isFalse();
        assertThat(view.getImageQueries()).hasSize(1);

        assertThat(view.getProducts()).hasSize(2);
        assertThat(view.getProducts().get(0).getFirstId()).isEqualTo("10");
        assertThat(view.getProducts().get(0).isSelected()).isTrue();
        assertThat(view.getProducts().get(0).getCourses().get(0).isInterval()).isTrue();
        assertThat(view.getProducts().get(0).getCourses().get(0).getKindKey()).isNull();

        MedicationTimelineView.ProductView second = view.getProducts().get(1);
        assertThat(second.getFirstId()).isEqualTo("11");
        assertThat(second.isSelected()).isFalse();
        assertThat(second.getCourses()).extracting(MedicationTimelineView.CourseView::getKindKey)
                .containsExactly(
                        "oscarRx.timeline.start",
                        "oscarRx.timeline.end",
                        "oscarRx.timeline.written",
                        "oscarRx.timeline.single");
        assertThat(second.getCourses().get(0).isArchived()).isTrue();
        assertThat(second.getCourses().get(1).getImportedStatus()).isEqualTo("Historical");

        assertThat(view.getOmissions()).extracting(MedicationTimelineView.OmissionView::isBlankName)
                .startsWith(true, false);
        assertThat(view.getOmissions()).extracting(MedicationTimelineView.OmissionView::getReasonKey)
                .containsExactly(
                        "oscarRx.timeline.noName",
                        "oscarRx.timeline.notSelected",
                        "oscarRx.timeline.reversedDates",
                        "oscarRx.discontinuedReason.EnteredInError",
                        "WriteScript.msgRxStatus.Nullified",
                        "oscarRx.discontinuedReason.PrescribingError",
                        "oscarRx.timeline.superseded",
                        "oscarRx.timeline.noDate");
    }

    @Test
    void shouldReportEmptyProductsAndNoOmissions_whenTimelineIsEmpty() {
        MedicationTimeline timeline = new MedicationTimeline(Map.of(), Set.of(), List.of(), 0);

        MedicationTimelineView view = MedicationTimelineView.of(null, timeline);

        assertThat(view.getDemographicNo()).isEmpty();
        assertThat(view.isAnySelected()).isFalse();
        assertThat(view.isShowOmissions()).isFalse();
        assertThat(view.isProductsEmpty()).isTrue();
    }
}
