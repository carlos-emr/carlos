/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Unit tests for {@link EconsultBlockLoader}: the imported eConsult reports of the legacy eConsult
 * box, which the Documents block leaves to this one. Every report is a synthetic fixture.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@DisplayName("EconsultBlockLoader")
class EconsultBlockLoaderUnitTest {

    private SecurityInfoManager security;
    private ConsultationManager consultations;
    private LoggedInInfo info;
    private EconsultBlockLoader loader;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        consultations = mock(ConsultationManager.class);
        info = mock(LoggedInInfo.class);
        loader = new EconsultBlockLoader(security, consultations);
        when(security.isAllowedAccessToPatientRecord(info, 2)).thenReturn(true);
        when(security.hasPrivilege(info, "_con", "r", "2")).thenReturn(true);
        for (String object : List.of("_con", "_edoc", "_newCasemgmt.documents")) {
            when(security.hasPrivilege(info, object, "r", null)).thenReturn(true);
        }
    }

    private static Document report(Integer documentNo, String description, String day) {
        Document report = new Document();
        report.setDocumentNo(documentNo);
        report.setDocdesc(description);
        report.setObservationdate(day == null ? null
                : Date.from(LocalDate.parse(day).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        return report;
    }

    @Test
    void shouldListImportedReportsNewestFirst_eachOpeningItsDocument() {
        when(consultations.getEconsultDocuments(info, 2)).thenReturn(Arrays.asList(
                report(10, "FAKE older reply", "2025-02-03"),
                null,
                report(null, "FAKE unnumbered", "2026-01-01"),
                report(11, " FAKE <b>newer</b> reply ", "2026-07-01"),
                report(12, " ", null)));

        RowBlockDto block = loader.load(info, 2);

        assertThat(loader.blockId()).isEqualTo("econsults");
        assertThat(block.status()).isEqualTo(BlockStatus.OK);
        // Row text is plain text, never markup: the page writes it with textContent.
        assertThat(block.items()).extracting(RowBlockDto.Row::title)
                .containsExactly("FAKE <b>newer</b> reply", "FAKE older reply", "eConsult");
        assertThat(block.items()).extracting(RowBlockDto.Row::date).containsExactly("2026-07-01", "2025-02-03", "");
        assertThat(block.items().getFirst().path())
                .isEqualTo("/documentManager/ManageDocument?method=display&doc_no=11");
    }

    @Test
    void shouldAnswerEmpty_withoutImportedReports() {
        when(consultations.getEconsultDocuments(info, 2)).thenReturn(null, List.of());

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.EMPTY);
        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.EMPTY);
        verify(consultations, org.mockito.Mockito.times(2)).getEconsultDocuments(info, 2);
    }

    @ParameterizedTest
    @CsvSource(value = {"_con,2", "_con,-", "_edoc,-", "_newCasemgmt.documents,-"}, nullValues = "-")
    void shouldAnswerNoAccessWithoutReading_whenARightIsMissing(String object, String demographicNo) {
        when(security.hasPrivilege(info, object, "r", demographicNo)).thenReturn(false);

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
        verify(consultations, never()).getEconsultDocuments(any(), anyInt());
    }

    @Test
    void shouldAnswerNoAccess_whenTheRecordIsClosedToTheReader() {
        when(security.isAllowedAccessToPatientRecord(info, 2)).thenReturn(false);

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
        verify(consultations, never()).getEconsultDocuments(any(), anyInt());
    }
}
