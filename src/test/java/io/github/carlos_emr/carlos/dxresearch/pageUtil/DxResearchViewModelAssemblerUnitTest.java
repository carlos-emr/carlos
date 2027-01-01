/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchViewModel.DiagnosisRow;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchViewModel.QuickListItem;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchViewModel.QuickListOption;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link DxResearchViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("dxresearch")
class DxResearchViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    private DxresearchDAO dxresearchDao;
    private QuickListDao quickListDao;
    private DemographicManager demographicManager;
    private SecurityInfoManager security;

    @BeforeEach
    void setUp() {
        dxresearchDao = mock(DxresearchDAO.class);
        quickListDao = mock(QuickListDao.class);
        demographicManager = mock(DemographicManager.class);
        security = mock(SecurityInfoManager.class);
        createAndRegisterMock(SecObjPrivilegeDao.class);
    }

    @Test
    void shouldAssembleDiagnosesQuickListsAndPrivilegeFlags_forWritableUser() {
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(security.hasPrivilege(eq(user), anyString(), eq(SecurityInfoManager.WRITE), nullable(String.class)))
                .thenReturn(true);

        Demographic patient = new Demographic();
        patient.setLastName("FAKE-Last");
        patient.setFirstName("FAKE-First");
        patient.setSex("F");
        patient.setYearOfBirth("2000");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("15");
        when(demographicManager.getDemographic(user, "42")).thenReturn(patient);

        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem(anyString(), eq("42")))
                .thenReturn(List.of());
        when(dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem("icd9", "42"))
                .thenReturn(List.of(
                        new Object[] {"2019-03-01", "2026-12-23T21:10:25", "FAKE diabetes", "250", 4711, "A", "999998"},
                        new Object[] {"2015-01-01", "2026-12-23T21:10:33", "FAKE old dx", "401", 4712, "C", "999998"}));

        QuickList first = new QuickList();
        first.setQuickListName("FAKE first");
        QuickList second = new QuickList();
        second.setQuickListName("FAKE second");
        when(quickListDao.findByCodingSystem(null)).thenReturn(List.of(first, second));
        when(quickListDao.findResearchCodeAndCodingSystemDescriptionByCodingSystem(anyString(), eq("FAKE second")))
                .thenReturn(List.of());
        when(quickListDao.findResearchCodeAndCodingSystemDescriptionByCodingSystem("icd9", "FAKE second"))
                .thenReturn(List.<Object[]>of(new Object[] {"250", "FAKE diabetes"}));

        DxResearchViewModelAssembler assembler = new DxResearchViewModelAssembler(
                dxresearchDao, quickListDao, demographicManager, security);
        DxResearchViewModel result = assembler.assemble(user, 42, "999998", "FAKE second", Locale.CANADA);

        assertThat(result.demographicNo()).isEqualTo(42);
        assertThat(result.providerNo()).isEqualTo("999998");
        assertThat(result.patientNameAge()).startsWith("FAKE-Last, FAKE-First F ");
        assertThat(result.disable()).isFalse();
        assertThat(result.showQuicklist()).isTrue();
        assertThat(result.selectedQuickList()).isEqualTo("FAKE second");
        assertThat(result.diagnoses()).containsExactly(
                new DiagnosisRow("4711", "icd9", "250", "FAKE diabetes", "2019-03-01", "2026-12-23", "A",
                        "Are you sure you would like to delete: FAKE diabetes ?"),
                new DiagnosisRow("4712", "icd9", "401", "FAKE old dx", "2015-01-01", "2026-12-23", "C",
                        "Are you sure you would like to delete this?"));
        assertThat(result.quickLists()).containsExactly(
                new QuickListOption("FAKE first", false),
                new QuickListOption("FAKE second", true));
        assertThat(result.quickListItems()).containsExactly(
                new QuickListItem("icd9", "250", "FAKE diabetes"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"000123", "DOC123"})
    void shouldPreserveProviderNoVerbatim_forLeadingZeroAndAlphanumericValues(String providerNo) {
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(false);

        DxResearchViewModelAssembler assembler = new DxResearchViewModelAssembler(
                dxresearchDao, quickListDao, demographicManager, security);
        DxResearchViewModel result = assembler.assemble(new LoggedInInfo(), 42, providerNo, null, Locale.CANADA);

        assertThat(result.providerNo()).isEqualTo(providerNo);
        assertThat(result.disable()).isTrue();
        assertThat(result.showQuicklist()).isFalse();
        assertThat(result.patientNameAge()).isEmpty();
        assertThat(result.selectedQuickList()).isEmpty();
        assertThat(result.quickListItems()).isEmpty();
    }
}
