/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingCdmServiceCodesDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO.CdmPatientRow;
import io.github.carlos_emr.carlos.commn.model.BillingCdmServiceCodes;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** {@code CDM_ALERTS} names the chronic diseases a BC clinic wants to be reminded of. */
@Tag("unit")
@DisplayName("BC chronic-disease reminders")
class CDMReminderHlpUnitTest extends CarlosUnitTestBase {

    private final LoggedInInfo system = mock(LoggedInInfo.class);
    private final TicklerManager ticklers = mock(TicklerManager.class);
    private DxresearchDAO diagnoses;

    @BeforeEach
    void setUp() {
        BillingCdmServiceCodesDao codes = mock(BillingCdmServiceCodesDao.class);
        when(codes.findAll()).thenReturn(List.of(new BillingCdmServiceCodes("401", "14052"),
                new BillingCdmServiceCodes("250", "14050"), new BillingCdmServiceCodes("428", "14051")));
        diagnoses = mock(DxresearchDAO.class);
        List<CdmPatientRow> registered = List.of(new CdmPatientRow("101", "999998", "250"),
                new CdmPatientRow("102", "999998", "401"), new CdmPatientRow("103", "999997", "428"));
        when(diagnoses.findActiveCdmPatients(anyList())).thenAnswer(call -> {
            List<String> asked = call.getArgument(0);
            return registered.stream().filter(row -> asked.contains(row.diagnosisCode())).toList();
        });
        registerMock(BillingCdmServiceCodesDao.class, codes);
        registerMock(BillingmasterDAO.class, mock(BillingmasterDAO.class));
        when(ticklers.getTicklers(any(LoggedInInfo.class), any(CustomFilter.class))).thenReturn(List.of());
    }

    @Test
    @DisplayName("reminders are made for the configured codes only")
    void shouldRemindOfTheConfiguredCodesOnly_whenOthersAreRegisteredToo() throws Exception {
        new CDMReminderHlp(diagnoses, new io.github.carlos_emr.carlos.tickler.TicklerCreator(ticklers))
                .manageCDMTicklers(system, "-1", new String[] {"250", " 428 ", "4280"});

        ArgumentCaptor<Tickler> made = ArgumentCaptor.forClass(Tickler.class);
        verify(ticklers, times(2)).addTickler(eq(system), made.capture());
        assertThat(made.getAllValues())
                .extracting(Tickler::getDemographicNo, Tickler::getTaskAssignedTo, Tickler::getMessage)
                .containsExactly(
                        tuple(101, "999998", "SERVICE CODE 14050 - Never billed for this patient"),
                        tuple(103, "999997", "SERVICE CODE 14051 - Never billed for this patient"));
    }

    @Test
    @DisplayName("a setting that names no known code makes no reminder")
    void shouldMakeNoReminder_whenNoConfiguredCodeIsKnown() throws Exception {
        new CDMReminderHlp(diagnoses, new io.github.carlos_emr.carlos.tickler.TicklerCreator(ticklers))
                .manageCDMTicklers(system, "-1", new String[] {"999"});

        verify(ticklers, never()).addTickler(any(LoggedInInfo.class), any(Tickler.class));
        verify(ticklers, never()).addTickler(anyString(), anyString(), any(), anyString(), anyString(), any(),
                anyString());
    }
}
