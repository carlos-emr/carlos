/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.util.HashMap;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.service.FieldNoteManager;
import io.github.carlos_emr.carlos.eform.viewmodel.FieldNoteReportViewModel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link FieldNoteReportViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@DisplayName("FieldNoteReportViewModelAssembler")
@Tag("unit")
@Tag("eform")
class FieldNoteReportViewModelAssemblerUnitTest {

    private final FieldNoteReportViewModelAssembler assembler = new FieldNoteReportViewModelAssembler();

    @Test
    void shouldFlagInvalidDate_whenStartDateExceedsEndDate() {
        FieldNoteManager manager = mock(FieldNoteManager.class);
        when(manager.getFieldNoteEforms()).thenReturn(new TreeSet<>());

        FieldNoteReportViewModel.Report report =
                assembler.assembleReport(manager, "2026-08-10", "2026-08-01", true);

        assertThat(report.isShowData()).isTrue();
        assertThat(report.isInvalidDate()).isTrue();
        assertThat(report.isNoEformAssigned()).isTrue();
        assertThat(report.isCanManageFieldNotes()).isTrue();
        assertThat(report.getTotalCount()).isZero();
    }

    @Test
    void shouldAggregateSupervisorTotals_whenDatesAreValid() {
        FieldNoteManager manager = mock(FieldNoteManager.class);
        TreeSet<Integer> eforms = new TreeSet<>(List.of(1));
        TreeMap<String, Integer> resCounts = new TreeMap<>();
        resCounts.put("FAKE Resident A", 3);
        resCounts.put("FAKE Resident B", 2);
        TreeMap<String, TreeMap<String, Integer>> supMap = new TreeMap<>();
        supMap.put("FAKE Supervisor", resCounts);
        TreeMap<String, String> resNames = new TreeMap<>();
        resNames.put("FAKE Resident A", "101");

        when(manager.getFieldNoteEforms()).thenReturn(eforms);
        when(manager.getResidentNameList(any(), any(), any())).thenReturn(resNames);
        when(manager.getSupervisorResidentCountList()).thenReturn(supMap);

        FieldNoteReportViewModel.Report report =
                assembler.assembleReport(manager, "2026-07-01", "2026-07-31", false);

        assertThat(report.isInvalidDate()).isFalse();
        assertThat(report.isNoEformAssigned()).isFalse();
        assertThat(report.getTotalCount()).isEqualTo(5);
        assertThat(report.getSupervisors()).hasSize(1);
        assertThat(report.getSupervisors().getFirst().getRowSpan()).isEqualTo(2);
        assertThat(report.getResidents()).containsExactly(
                new FieldNoteReportViewModel.ResidentEntry("101", "FAKE Resident A"));
    }

    @Test
    void shouldPreserveLabelOrderAndCommunicatorSpelling_forDetailView() {
        FieldNoteManager manager = mock(FieldNoteManager.class);
        HashMap<Integer, List<EFormValue>> emptyMap = new HashMap<>();
        when(manager.getResidentFieldNoteValues("200")).thenReturn(emptyMap);
        when(manager.getTotalNumberOfFieldNotes("200")).thenReturn(0);
        when(manager.filterResidentFieldNoteValues(any(), any())).thenReturn(emptyMap);

        FieldNoteReportViewModel.Detail detail =
                assembler.assembleDetail(manager, "200", "", "2026-07-01", "2026-07-31", false);

        assertThat(detail.getResidentName()).isEqualTo("no name");
        assertThat(detail.getPurposes())
                .extracting(FieldNoteReportViewModel.LabelCount::label)
                .containsExactly("Case Discussion", "Direct Observation", "Chart Review", "MHBS tutorial");
        assertThat(detail.getRoleSkills())
                .extracting(FieldNoteReportViewModel.LabelCount::label)
                .contains("Communicator")
                .doesNotContain("Ccommunicator");
        assertThat(detail.getImpressions())
                .extracting(FieldNoteReportViewModel.ImpressionSection::label)
                .containsExactly(
                        "Can Teach",
                        "Performs with Independence",
                        "Minimal Supervision",
                        "Close Supervision",
                        "Supervisor Required to Take Over");
    }
}
