/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingInrReportViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Runs INR batch generation ({@link ViewInrBillingGeneration2Action}) against real
 * {@code billinginr}, {@code billing} and {@code billingdetail} rows with real commits and
 * rollbacks, and no ambient test transaction (#7154 A8). A mock cannot show that the DAOs join
 * the batch's one transaction, so that a refused or failed batch leaves every row as it was.
 *
 * @since 2026-12-10
 */
@DisplayName("ViewInrBillingGeneration2Action on H2")
@Tag("integration")
@Tag("billing")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ViewInrBillingGeneration2ActionIntegrationTest extends CarlosTestBase {

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private BillingInrDao billingInrDao;
    @Autowired
    private BillingDao billingDao;
    @Autowired
    private BillingDetailDao billingDetailDao;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final BillingInrReportViewModelAssembler assembler = mock(BillingInrReportViewModelAssembler.class);
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private final List<Integer> demographics = new ArrayList<>();

    private MockedStatic<ServletActionContext> servletActionContext;
    private MockedStatic<LoggedInInfo> loggedInInfoLookup;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUpRequest() {
        request = new MockHttpServletRequest("POST", "/billing/CA/ON/ViewInrGenINRbilling");
        response = new MockHttpServletResponse();
        servletActionContext = mockStatic(ServletActionContext.class);
        servletActionContext.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContext.when(ServletActionContext::getResponse).thenAnswer(invocation -> response);
        loggedInInfoLookup = mockStatic(LoggedInInfo.class);
        loggedInInfoLookup.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(assembler.assembleAfterRefusal(any(), any(), anyString()))
                .thenReturn(BillingInrReportViewModel.builder().build());

        request.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(request.getSession(), Scope.INR_BATCH, null));
        request.setParameter("clinic_no", "12");
        request.setParameter("xml_location", "REF1");
        request.setParameter("curUser", "999998");
        request.setParameter("curDate", "2026-04-26");
        request.setParameter("xml_appointment_date", "2026-04-26");
    }

    @AfterEach
    void removeOwnedRows() {
        try {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                for (Integer demographicNo : demographics) {
                    entities.createNativeQuery("DELETE FROM billingdetail WHERE billing_no IN"
                                    + " (SELECT billing_no FROM billing WHERE demographic_no = ?1)")
                            .setParameter(1, demographicNo).executeUpdate();
                    entities.createNativeQuery("DELETE FROM billing WHERE demographic_no = ?1")
                            .setParameter(1, demographicNo).executeUpdate();
                    entities.createNativeQuery("DELETE FROM billinginr WHERE demographic_no = ?1")
                            .setParameter(1, demographicNo).executeUpdate();
                    entities.createNativeQuery("DELETE FROM demographic WHERE demographic_no = ?1")
                            .setParameter(1, demographicNo).executeUpdate();
                }
            });
        } finally {
            loggedInInfoLookup.close();
            servletActionContext.close();
        }
    }

    private ViewInrBillingGeneration2Action newAction() {
        return new ViewInrBillingGeneration2Action(securityInfoManager, billingInrDao, billingDao,
                billingDetailDao, assembler, transactions);
    }

    /** Commits one patient and one INR row for them, and selects the row on the posted form. */
    private int committedInrRow(String status, String lastBilled, String amount) {
        int id = new TransactionTemplate(transactions).execute(tx -> {
            Demographic demographic = new Demographic();
            demographic.setFirstName("FAKE");
            demographic.setLastName("InrBatch");
            demographic.setYearOfBirth("1980");
            demographic.setMonthOfBirth("01");
            demographic.setDateOfBirth("02");
            demographic.setProviderNo("");
            demographic.setSex("U");
            demographic.setHin("");
            demographic.setVer("");
            entities.persist(demographic);
            entities.flush();
            demographics.add(demographic.getDemographicNo());

            BillingInr inr = new BillingInr();
            inr.setDemographicNo(demographic.getDemographicNo());
            inr.setDemographicName("FAKE, InrBatch");
            inr.setProviderNo("999998");
            inr.setProviderOhipNo("000000");
            inr.setProviderRmaNo("");
            inr.setCreator("999998");
            inr.setDiagnosticCode("427");
            inr.setServiceCode("G271A");
            inr.setServiceDesc("synthetic INR management");
            inr.setBillingAmount(amount);
            inr.setBillingUnit("1");
            inr.setStatus(status);
            inr.setCreateDateTime(ConversionUtils.fromDateString(lastBilled));
            entities.persist(inr);
            entities.flush();
            return inr.getId();
        });
        request.setParameter("inrbilling" + id, "on");
        return id;
    }

    private long billsForOwnedPatients() {
        return new TransactionTemplate(transactions).execute(tx -> {
            long count = 0;
            for (Integer demographicNo : demographics) {
                count += ((Number) entities.createNativeQuery(
                                "SELECT COUNT(*) FROM billing WHERE demographic_no = ?1")
                        .setParameter(1, demographicNo).getSingleResult()).longValue();
            }
            return count;
        });
    }

    private long detailLinesForOwnedPatients() {
        return new TransactionTemplate(transactions).execute(tx -> {
            long count = 0;
            for (Integer demographicNo : demographics) {
                count += ((Number) entities.createNativeQuery("SELECT COUNT(*) FROM billingdetail WHERE billing_no IN"
                                + " (SELECT billing_no FROM billing WHERE demographic_no = ?1)")
                        .setParameter(1, demographicNo).getSingleResult()).longValue();
            }
            return count;
        });
    }

    private BillingInr reload(int id) {
        return new TransactionTemplate(transactions).execute(tx -> {
            entities.clear();
            return entities.find(BillingInr.class, id);
        });
    }

    @Test
    void shouldBillEachRowOnce_whenTheSameRenderingIsPostedTwice() throws Exception {
        int first = committedInrRow("O", null, "33.70");
        int second = committedInrRow("A", "2026-03-26", "33.70");

        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
        response = new MockHttpServletResponse();
        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getContentAsString()).contains("self.close()");
        assertThat(billsForOwnedPatients()).isEqualTo(2);
        assertThat(detailLinesForOwnedPatients()).isEqualTo(2);
        for (int id : List.of(first, second)) {
            BillingInr row = reload(id);
            assertThat(row.getStatus()).isEqualTo("A");
            assertThat(row.getCreateDateTime()).hasSameTimeAs(ConversionUtils.fromDateString("2026-04-26"));
        }
    }

    @Test
    void shouldWriteNothing_whenOneRowWasAlreadyBilledOnTheServiceDate() throws Exception {
        int unbilled = committedInrRow("O", null, "33.70");
        committedInrRow("A", "2026-04-26", "33.70");

        String result = newAction().execute();

        assertThat(result).isEqualTo("refused");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(billsForOwnedPatients()).isZero();
        assertThat(detailLinesForOwnedPatients()).isZero();
        assertThat(reload(unbilled).getStatus()).isEqualTo("O");
        assertThat(reload(unbilled).getCreateDateTime()).isNull();
    }

    @Test
    void shouldRollBackTheRowsAlreadyBilled_whenALaterRowFails() throws Exception {
        int first = committedInrRow("O", null, "33.70");
        int second = committedInrRow("O", null, "33.70");
        // The real DAO writes the first row's detail line; the second row's line fails on purpose,
        // after the first row's bill, its detail line and its INR stamp were all written.
        AtomicInteger detailLines = new AtomicInteger();
        BillingDetailDao failingOnSecondRow = mock(BillingDetailDao.class, AdditionalAnswers.delegatesTo(billingDetailDao));
        doAnswer(invocation -> {
            if (detailLines.incrementAndGet() == 2) {
                throw new IllegalStateException("synthetic failure on the second row");
            }
            billingDetailDao.persist(invocation.getArgument(0));
            return null;
        }).when(failingOnSecondRow).persist(any(BillingDetail.class));
        ViewInrBillingGeneration2Action action = new ViewInrBillingGeneration2Action(securityInfoManager,
                billingInrDao, billingDao, failingOnSecondRow, assembler, transactions);

        assertThatThrownBy(action::execute)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("synthetic failure on the second row");

        assertThat(detailLines).hasValue(2);
        assertThat(billsForOwnedPatients()).isZero();
        assertThat(detailLinesForOwnedPatients()).isZero();
        for (int id : List.of(first, second)) {
            assertThat(reload(id).getStatus()).isEqualTo("O");
            assertThat(reload(id).getCreateDateTime()).isNull();
        }
        // The rollback freed the token, so the same rendering bills both rows on a retry.
        assertThat(newAction().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(billsForOwnedPatients()).isEqualTo(2);
        assertThat(detailLinesForOwnedPatients()).isEqualTo(2);
    }
}
