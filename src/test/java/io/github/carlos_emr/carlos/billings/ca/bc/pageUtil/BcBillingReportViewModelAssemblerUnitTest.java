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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillFluRow;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillObRow;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

/** Unit tests for {@link BcBillingReportViewModelAssembler}. */
@Tag("unit")
@Tag("billing")
@DisplayName("BcBillingReportViewModelAssembler")
class BcBillingReportViewModelAssemblerUnitTest {

    @Test
    void shouldOmitDemographicName_fromUnbilledBillLink() {
        try (ClinicSettings ignored = new ClinicSettings().set("default_view", "GP")) {
            OscarAppointmentDao appointmentDao = mock(OscarAppointmentDao.class);
            Appointment appointment = new Appointment();
            ReflectionTestUtils.setField(appointment, "id", 12);
            appointment.setDemographicNo(34);
            appointment.setName("FAKE-Patient, One");
            appointment.setProviderNo("101");
            appointment.setAppointmentDate(new Date(0));
            appointment.setStartTime(new Date(0));
            appointment.setReason("FAKE Visit");
            appointment.setStatus("t");
            when(appointmentDao.findUnbilledAppointments(eq("101"), any(), any(), eq(false), eq(true)))
                    .thenReturn(List.of(appointment));

            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/billing/CA/BC/ViewBillingReportControl");
            request.setContextPath("/carlos");
            request.setParameter("reportAction", "unbilled");
            request.setParameter("providerview", "101");
            request.setParameter("includeCancelled", "true");

            BcBillingReportViewModelAssembler assembler = new BcBillingReportViewModelAssembler(
                    mock(ReportProviderDao.class), mock(BillingDao.class), mock(BillingDetailDao.class), appointmentDao);
            BcBillingReportControlViewModel control = assembler.assembleControl(request);
            BcBillingReportFragmentViewModel fragment = assembler.assembleFragment(request, control);

            assertThat(control.includeNoShow()).isFalse();
            assertThat(control.includeCancelled()).isTrue();
            assertThat(fragment.unbilledRows()).hasSize(1);
            assertThat(fragment.unbilledRows().getFirst().billingUrl())
                    .startsWith("/carlos/billing?billRegion=BC&billForm=GP")
                    .doesNotContain("demographic_name=");
        }
    }

    @Test
    void shouldFormatShortAmountsAndSplitFluTotals_whenAssemblingBillobAndFlu() {
        BillingDao billingDao = mock(BillingDao.class);
        BillingDetailDao detailDao = mock(BillingDetailDao.class);
        BillObRow obRow = new BillObRow(7, "5", "S", new Date(0), "FAKE-OB");
        when(billingDao.search_billob(eq("101"), any(), any())).thenReturn(List.of(obRow));
        BillingDetail active = new BillingDetail();
        active.setStatus("O");
        active.setServiceCode("00100");
        BillingDetail deleted = new BillingDetail();
        deleted.setStatus("D");
        deleted.setServiceCode("99999");
        when(detailDao.findByBillingNo(7)).thenReturn(List.of(active, deleted));

        BillFluRow walkIn = new BillFluRow("<specialty>flu</specialty>", 1, "1050", "O", new Date(0), "FAKE-WalkIn");
        BillFluRow clinic = new BillFluRow("<specialty>clinic</specialty>", 2, "2000", "S", new Date(0), "FAKE-Clinic");
        when(billingDao.search_billflu(eq("101"), any(), any())).thenReturn(List.of(walkIn, clinic));

        BcBillingReportViewModelAssembler assembler = new BcBillingReportViewModelAssembler(
                mock(ReportProviderDao.class), billingDao, detailDao, mock(OscarAppointmentDao.class));

        MockHttpServletRequest obRequest = new MockHttpServletRequest();
        obRequest.setParameter("reportAction", "billob");
        obRequest.setParameter("providerview", "101");
        BcBillingReportFragmentViewModel obFragment = assembler.assembleFragment(obRequest, assembler.assembleControl(obRequest));
        assertThat(obFragment.billobTotal()).isEqualTo("0.05");
        assertThat(obFragment.billobRows().getFirst().serviceCodes()).containsExactly("00100");

        MockHttpServletRequest fluRequest = new MockHttpServletRequest();
        fluRequest.setParameter("reportAction", "flu");
        fluRequest.setParameter("providerview", "101");
        BcBillingReportFragmentViewModel fluFragment = assembler.assembleFragment(fluRequest, assembler.assembleControl(fluRequest));
        assertThat(fluFragment.fluWalkInCount()).isEqualTo(1);
        assertThat(fluFragment.fluClinicCount()).isEqualTo(1);
        assertThat(fluFragment.fluWalkInTotal()).isEqualTo("10.50");
        assertThat(fluFragment.fluClinicTotal()).isEqualTo("20.00");
    }
}
