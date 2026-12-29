/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnClaimPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService;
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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.AdditionalAnswers;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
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
 * Exercises both INR writers, their shared source/date receipts and the legacy Last Bill Date.
 * Committed rows and fresh transactions exercise persistence, rollback and overlapping requests
 * on H2 and in the MariaDB DAO lane (#7154 A8).
 *
 * @since 2026-12-10
 */
@DisplayName("INR generation with committed invoices and source/date receipts")
@Tag("integration")
@Tag("billing")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ViewInrBillingGenerationControllerIntegrationTest extends CarlosTestBase {

    // New INR rows carry their creation date even before their first bill (NOT NULL in MariaDB).
    private static final String CREATED_DATE = "2026-01-01";

    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private BillingInrDao billingInrDao;
    @Autowired
    private BillingDao billingDao;
    @Autowired
    private AutowireCapableBeanFactory beans;
    @Autowired
    private BillingDetailDao billingDetailDao;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entities;

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final BillingInrReportViewModelAssembler assembler = mock(BillingInrReportViewModelAssembler.class);
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private final List<Integer> sourceIds = new ArrayList<>();
    private final List<Integer> demographics = new ArrayList<>();

    private MockedStatic<CurrentRequest> servletActionContext;
    private MockedStatic<LoggedInInfo> loggedInInfoLookup;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUpRequest() {
        request = new MockHttpServletRequest("POST", "/billing/CA/ON/ViewInrGenINRbilling");
        response = new MockHttpServletResponse();
        servletActionContext = mockStatic(CurrentRequest.class);
        servletActionContext.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContext.when(CurrentRequest::getResponse).thenAnswer(invocation -> response);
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
                for (int id : sourceIds) {
                    entities.createQuery("delete from ResourceStorage r where r.resourceType = 'ON_INR_BILLED_DATE_V1'"
                                    + " and r.resourceName like :prefix")
                            .setParameter("prefix", "billinginr/" + id + "/%").executeUpdate();
                }
                for (Integer demographicNo : demographics) {
                    entities.createNativeQuery("DELETE FROM billing_on_item WHERE ch1_id IN"
                                    + " (SELECT id FROM billing_on_cheader1 WHERE demographic_no = ?1)")
                            .setParameter(1, demographicNo).executeUpdate();
                    entities.createNativeQuery("DELETE FROM billing_on_cheader1 WHERE demographic_no = ?1")
                            .setParameter(1, demographicNo).executeUpdate();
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

    private ViewInrBillingGenerationController newAction() {
        return new ViewInrBillingGenerationController(securityInfoManager, billingInrDao, billingDao,
                billingDetailDao, new InrBatchBillingService(billingInrDao, assembler, transactions));
    }

    /** Commits one patient and one INR row for them, and selects the row on the posted form. */
    private int committedInrRow(String status, String lastBilled, String amount) {
        int id = new TransactionTemplate(transactions).execute(tx -> {
            Demographic demographic = new Demographic();
            demographic.setFirstName("FAKE");
            demographic.setPrefName("");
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
            inr.setCreateDateTime(ConversionUtils.fromDateString(lastBilled == null ? CREATED_DATE : lastBilled));
            entities.persist(inr);
            entities.flush();
            return inr.getId();
        });
        sourceIds.add(id);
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

    private void assertOntarioClaims(long expected) {
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            String headers = "SELECT id FROM billing_on_cheader1 WHERE demographic_no IN (:patients)";
            long headerCount = ((Number) entities.createNativeQuery("SELECT COUNT(*) FROM (" + headers + ") h")
                    .setParameter("patients", demographics).getSingleResult()).longValue();
            long itemCount = ((Number) entities.createNativeQuery("SELECT COUNT(*) FROM billing_on_item WHERE ch1_id IN (" + headers + ")")
                    .setParameter("patients", demographics).getSingleResult()).longValue();
            assertThat(headerCount).isEqualTo(expected);
            assertThat(itemCount).isEqualTo(expected);
        });
    }

    private List<String> receipts(int id) {
        return new TransactionTemplate(transactions).execute(tx -> entities.createQuery(
                        "select r.resourceName from ResourceStorage r where r.resourceType = 'ON_INR_BILLED_DATE_V1'"
                                + " and r.resourceName like :prefix order by r.resourceName", String.class)
                .setParameter("prefix", "billinginr/" + id + "/%").getResultList());
    }

    private String generate(boolean ontario, String day) throws Exception {
        response = new MockHttpServletResponse();
        request.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(request.getSession(), Scope.INR_BATCH, null));
        request.setParameter("xml_appointment_date", day);
        if (ontario) {
            var claimWriter = beans.createBean(BillingOnClaimPersister.class);
            return new ViewOnInrBillingGenerationController(securityInfoManager, billingInrDao, claimWriter,
                    new InrBatchBillingService(billingInrDao, assembler, transactions)).execute();
        }
        return newAction().execute();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseAnOlderBilledDateAcrossBothWriters_whenALaterMonthWasGenerated(boolean firstOntario)
            throws Exception {
        int id = committedInrRow("A", "2026-09-07", "33.70");
        assertThat(generate(firstOntario, "2026-10-7"))
                .isEqualTo(firstOntario ? PageSupport.SUCCESS : PageSupport.NONE);
        assertThat(generate(!firstOntario, "2026-11-07"))
                .isEqualTo(firstOntario ? PageSupport.NONE : PageSupport.SUCCESS);

        assertThat(generate(!firstOntario, "2026-10-07")).isEqualTo("refused");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(generate(firstOntario, "2026-9-7")).isEqualTo("refused");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(receipts(id)).containsExactly("billinginr/" + id + "/2026-09-07",
                "billinginr/" + id + "/2026-10-07", "billinginr/" + id + "/2026-11-07");
        assertThat(billsForOwnedPatients()).isOne();
        assertThat(detailLinesForOwnedPatients()).isOne();
        assertOntarioClaims(1);
        assertThat(reload(id).getCreateDateTime()).hasSameTimeAs(ConversionUtils.fromDateString("2026-11-07"));
    }

    @Test
    void shouldBillASeparateSource_whenAnExistingSameDayInvoiceHasTheSamePatientAndCode() throws Exception {
        int first = committedInrRow("O", null, "33.70");
        assertThat(generate(true, "2026-10-07")).isEqualTo(PageSupport.SUCCESS);
        request.removeParameter("inrbilling" + first);
        int second = committedInrRow("O", null, "33.70");
        new TransactionTemplate(transactions).executeWithoutResult(tx ->
                entities.find(BillingInr.class, second).setDemographicNo(demographics.getFirst()));
        assertThat(generate(false, "2026-10-07")).isEqualTo(PageSupport.NONE);
        // A different service day, including an earlier day in the same month, remains billable.
        assertThat(generate(false, "2026-10-06")).isEqualTo(PageSupport.NONE);
        assertThat(billsForOwnedPatients()).isEqualTo(2);
        assertThat(receipts(first)).containsExactly("billinginr/" + first + "/2026-10-07");
        assertThat(receipts(second)).containsExactly("billinginr/" + second + "/2026-10-06",
                "billinginr/" + second + "/2026-10-07");
    }

    @Test
    void shouldObserveTheCarriedReceipt_whenAnotherSessionMovesTheLastBillDate() throws Exception {
        int id = committedInrRow("A", "2026-10-07", "33.70");
        var batch = new InrBatchBillingService(billingInrDao, assembler, transactions);
        var firstEntered = new CountDownLatch(1);
        var secondStarted = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        var secondResponse = new MockHttpServletResponse();
        BillingInrDao waitingDao = mock(BillingInrDao.class, AdditionalAnswers.delegatesTo(billingInrDao));
        doAnswer(call -> {
            secondStarted.countDown();
            return billingInrDao.findForUpdate(id);
        }).when(waitingDao).findForUpdate(id);
        var waitingBatch = new InrBatchBillingService(waitingDao, assembler, transactions);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(() -> batch.generate(selection(id, "2026-11-07"),
                    new MockHttpServletResponse(), loggedInInfo, (rows, date) -> {
                        rows.getFirst().billing().setCreateDateTime(java.sql.Date.valueOf(date));
                        firstEntered.countDown();
                        awaitLatch(proceed);
                    }, () -> "saved"));
            try {
                awaitLatch(firstEntered);
                var second = threads.submit(() -> {
                    return waitingBatch.generate(selection(id, "2026-10-07"), secondResponse, loggedInInfo,
                            (rows, date) -> { throw new AssertionError("committed date was billed twice"); },
                            () -> "saved");
                });
                awaitLatch(secondStarted);
                assertThatThrownBy(() -> second.get(150, TimeUnit.MILLISECONDS))
                        .isInstanceOf(java.util.concurrent.TimeoutException.class);
                proceed.countDown();
                assertThat(first.get(20, TimeUnit.SECONDS)).isEqualTo("saved");
                assertThat(second.get(20, TimeUnit.SECONDS)).isEqualTo("refused");
                assertThat(secondResponse.getStatus()).isEqualTo(409);
            } finally {
                proceed.countDown();
            }
        }
        assertThat(receipts(id)).containsExactly("billinginr/" + id + "/2026-10-07",
                "billinginr/" + id + "/2026-11-07");
    }

    private static MockHttpServletRequest selection(int id, String day) {
        var form = new MockHttpServletRequest();
        form.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(form.getSession(), Scope.INR_BATCH, null));
        form.setParameter("xml_appointment_date", day);
        form.setParameter("inrbilling" + id, "on");
        return form;
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertThat(latch.await(20, TimeUnit.SECONDS)).as("concurrent INR request reached the lock").isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    @Test
    void shouldBillEachRowOnce_whenTheSameRenderingIsPostedTwice() throws Exception {
        int first = committedInrRow("O", null, "33.70");
        int second = committedInrRow("A", "2026-03-26", "33.70");

        assertThat(newAction().execute()).isEqualTo(PageSupport.NONE);
        response = new MockHttpServletResponse();
        assertThat(newAction().execute()).isEqualTo(PageSupport.NONE);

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
        assertThat(reload(unbilled).getCreateDateTime()).hasSameTimeAs(ConversionUtils.fromDateString(CREATED_DATE));
    }

    @Test
    void shouldRollBackReceiptsAndBothOntarioClaims_whenTheSecondItemFails() throws Exception {
        int first = committedInrRow("A", "2026-03-26", "33.70");
        int second = committedInrRow("O", null, "33.70");
        var actual = beans.createBean(BillingOnClaimPersister.class);
        var failing = mock(BillingOnClaimPersister.class, AdditionalAnswers.delegatesTo(actual));
        var items = new AtomicInteger();
        doAnswer(call -> {
            if (items.incrementAndGet() == 2) {
                throw new IllegalStateException("synthetic failure on the second Ontario claim");
            }
            actual.addItemRecord(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(failing).addItemRecord(org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.anyInt());
        var action = new ViewOnInrBillingGenerationController(securityInfoManager, billingInrDao,
                failing, new InrBatchBillingService(billingInrDao, assembler, transactions));

        assertThatThrownBy(action::execute).hasMessage("synthetic failure on the second Ontario claim");
        assertOntarioClaims(0);
        assertThat(receipts(first)).isEmpty();
        assertThat(receipts(second)).isEmpty();
        assertThat(reload(first).getCreateDateTime()).hasSameTimeAs(ConversionUtils.fromDateString("2026-03-26"));
        assertThat(reload(second).getStatus()).isEqualTo("O");
        assertThat(generate(true, "2026-04-26")).isEqualTo(PageSupport.SUCCESS);
        assertOntarioClaims(2);
    }

    @Test
    void shouldRollBackTheRowsAlreadyBilled_whenALaterRowFails() throws Exception {
        int first = committedInrRow("A", "2026-03-26", "33.70");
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
        ViewInrBillingGenerationController action = new ViewInrBillingGenerationController(securityInfoManager,
                billingInrDao, billingDao, failingOnSecondRow, new InrBatchBillingService(billingInrDao, assembler, transactions));

        assertThatThrownBy(action::execute)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("synthetic failure on the second row");

        assertThat(detailLines).hasValue(2);
        assertThat(receipts(first)).isEmpty();
        assertThat(receipts(second)).isEmpty();
        assertThat(billsForOwnedPatients()).isZero();
        assertThat(detailLinesForOwnedPatients()).isZero();
        assertThat(reload(first).getStatus()).isEqualTo("A");
        assertThat(reload(first).getCreateDateTime()).hasSameTimeAs(ConversionUtils.fromDateString("2026-03-26"));
        assertThat(reload(second).getStatus()).isEqualTo("O");
        assertThat(reload(second).getCreateDateTime()).hasSameTimeAs(ConversionUtils.fromDateString(CREATED_DATE));
        // The rollback freed the token, so the same rendering bills both rows on a retry.
        assertThat(newAction().execute()).isEqualTo(PageSupport.NONE);
        assertThat(billsForOwnedPatients()).isEqualTo(2);
        assertThat(detailLinesForOwnedPatients()).isEqualTo(2);
    }
}
