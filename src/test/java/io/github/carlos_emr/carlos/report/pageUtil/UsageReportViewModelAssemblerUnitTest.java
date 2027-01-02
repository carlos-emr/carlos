/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UsageReportViewModelAssembler}.
 */
@Tag("unit")
@Tag("admin")
@Tag("report")
@DisplayName("UsageReportViewModelAssembler")
@ResourceLock("io.github.carlos_emr.CarlosProperties")
class UsageReportViewModelAssemblerUnitTest {

    private ProviderDao providerDao;
    private DemographicDao demographicDao;
    private OscarAppointmentDao appointmentDao;
    private BillingONCHeader1Dao billingOnHeaderDao;
    private CaseManagementNoteDAO caseManagementNoteDao;
    private DocumentDao documentDao;
    private DrugDao drugDao;
    private TicklerManager ticklerManager;
    private ProviderInboxRoutingDao providerInboxRoutingDao;
    private UsageReportViewModelAssembler assembler;
    private LoggedInInfo user;
    private String previousRegion;

    @BeforeEach
    void setUp() {
        previousRegion = CarlosProperties.getInstance().getProperty("billregion");
        providerDao = mock(ProviderDao.class);
        demographicDao = mock(DemographicDao.class);
        appointmentDao = mock(OscarAppointmentDao.class);
        billingOnHeaderDao = mock(BillingONCHeader1Dao.class);
        caseManagementNoteDao = mock(CaseManagementNoteDAO.class);
        documentDao = mock(DocumentDao.class);
        drugDao = mock(DrugDao.class);
        ticklerManager = mock(TicklerManager.class);
        providerInboxRoutingDao = mock(ProviderInboxRoutingDao.class);
        assembler = new UsageReportViewModelAssembler(
                providerDao, demographicDao, appointmentDao, billingOnHeaderDao,
                caseManagementNoteDao, documentDao, drugDao, ticklerManager, providerInboxRoutingDao);
        user = new LoggedInInfo();
    }

    @AfterEach
    void tearDown() {
        if (previousRegion == null) {
            CarlosProperties.getInstance().remove("billregion");
        } else {
            CarlosProperties.getInstance().setProperty("billregion", previousRegion);
        }
    }

    private static Demographic patient(int age, String sex) {
        Demographic demographic = mock(Demographic.class);
        when(demographic.getAgeInYears()).thenReturn(age);
        when(demographic.getSex()).thenReturn(sex);
        return demographic;
    }

    @Test
    void shouldReturnSelectorOnly_whenProviderNoIsNull() {
        Provider provider = new Provider();
        provider.setProviderNo("101");
        provider.setLastName("FAKE-Last");
        provider.setFirstName("FAKE-First");
        when(providerDao.getActiveProviders()).thenReturn(List.of(provider));

        UsageReportViewModel model = assembler.assemble(user, null, null, null);

        assertThat(model.reportAvailable()).isFalse();
        assertThat(model.providers()).hasSize(1);
        assertThat(model.providers().get(0).providerNo()).isEqualTo("101");
        assertThat(model.providers().get(0).selected()).isFalse();
        verifyNoInteractions(demographicDao, appointmentDao, billingOnHeaderDao);
    }

    @Test
    void shouldComputeAgeDistributionAndActivityCounts_whenProviderSelected() {
        CarlosProperties.getInstance().setProperty("billregion", "BC");
        Provider provider = new Provider();
        provider.setProviderNo("101");
        provider.setLastName("FAKE-Last");
        provider.setFirstName("FAKE-First");
        when(providerDao.getActiveProviders()).thenReturn(List.of(provider));
        List<Demographic> patients = List.of(
                patient(12, "M"),
                patient(30, "F"),
                patient(50, "M"),
                patient(70, "F"),
                patient(90, "F"));
        when(demographicDao.getDemographicByProvider("101")).thenReturn(patients);
        when(appointmentDao.findByDateRangeAndProvider(any(Date.class), any(Date.class), eq("101")))
                .thenReturn(List.of(new Appointment(), new Appointment()));
        when(caseManagementNoteDao.getNoteCountForProviderForDateRange(eq("101"), any(Date.class), any(Date.class)))
                .thenReturn(5);
        when(caseManagementNoteDao.getNoteCountForProviderForDateRangeWithIssueId(
                eq("101"), any(Date.class), any(Date.class), eq("Concerns"))).thenReturn(3);
        when(documentDao.getNumberOfDocumentsAttachedToAProviderDemographics(
                eq("101"), any(Date.class), any(Date.class))).thenReturn(4);
        when(drugDao.getNumberOfDemographicsWithRxForProvider(
                eq("101"), any(Date.class), any(Date.class), eq(true))).thenReturn(6);
        when(caseManagementNoteDao.getNoteCountForProviderForDateRangeWithIssueId(
                eq("101"), any(Date.class), any(Date.class), eq("Reminders"))).thenReturn(1);
        when(ticklerManager.getTicklers(eq(user), any(CustomFilter.class)))
                .thenReturn(List.of(new Tickler(), new Tickler()));
        when(providerInboxRoutingDao.countLabsReceivedByProvider(eq("101"), any(Date.class), any(Date.class)))
                .thenReturn(7L);

        UsageReportViewModel model = assembler.assemble(user, "101", "2026-01-01", "2026-01-31");

        assertThat(model.reportAvailable()).isTrue();
        assertThat(model.practiceSize()).isEqualTo(5);
        assertThat(model.providers().get(0).selected()).isTrue();
        assertThat(model.ageBands()).hasSize(5);
        assertThat(model.ageBands().get(0))
                .isEqualTo(new UsageReportViewModel.AgeBandRow("0 -19", "20", "100", "0"));
        assertThat(model.scheduledAppointments()).isEqualTo(2);
        assertThat(model.billingCount()).isNull();
        assertThat(model.encounterNoteCount()).isEqualTo(5);
        assertThat(model.problemListCount()).isEqualTo(3);
        assertThat(model.storedDocumentsCount()).isEqualTo(4);
        assertThat(model.rxNewRenewalsCount()).isEqualTo(6);
        assertThat(model.remindersAlertsCount()).isEqualTo(3);
        assertThat(model.labsCount()).isEqualTo(7L);
        verifyNoInteractions(billingOnHeaderDao);
    }
}
