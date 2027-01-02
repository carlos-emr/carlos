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
package io.github.carlos_emr.carlos.mds.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingFavoritesDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.pageUtil.FileLabs2Action;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The Inbox's bulk Forward and File, and Send to MRP, for a hospital report, against the database
 * (issue #6990).
 *
 * <p>The two Inbox actions run with the real routing code, the real HRM routing service and real
 * commits; only the servlet context, the session lookup and the privilege decisions are stubbed.
 * Each outcome is read back with the query the HRM inbox itself runs
 * ({@code HRMDocumentToProviderDao.findForInbox} for unsigned reports), because the defect was
 * that both actions reported success while that query's answer never changed.</p>
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("lab")
@Tag("hrm")
@DisplayName("Inbox bulk Forward and File for a hospital report, against H2")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class HrmInboxBulkActionIntegrationTest extends CarlosTestBase {

    private static final String ACTING_PROVIDER = "984561";
    private static final String RECIPIENT = "984562";
    private static final String UNCLAIMED = "-1";
    private static final int PATIENT = 984570;
    private static final int OTHER_PATIENT = 984571;
    private static final String MRP = "984563";
    /** A provider number no provider has: Forward must refuse it, not route the report to nobody. */
    private static final String NO_SUCH_PROVIDER = "984569";

    @Autowired private HRMDocumentDao documents;
    @Autowired private HRMDocumentToProviderDao routes;
    @Autowired private HRMDocumentToDemographicDao patientLinks;
    @Autowired private ProviderLabRoutingDao labRoutes;
    @Autowired private ProviderLabRoutingFavoritesDao favoritesDao;
    @Autowired private ProviderDao providerDao;
    @Autowired private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final Map<String, Object> originals = new LinkedHashMap<>();
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> sessions;
    private TransactionTemplate tx;
    private Integer reportId;
    private final List<String> createdProviders = new ArrayList<>();

    @BeforeEach
    void fixture() {
        tx = new TransactionTemplate(transactions);
        reportId = tx.execute(status -> {
            HRMDocument document = new HRMDocument();
            document.setDescription("Issue 6990 synthetic hospital report");
            documents.persist(document);
            return document.getId();
        });
        // Forward and Send to MRP refuse a provider number no provider has, so the providers they
        // route to are real rows.
        tx.executeWithoutResult(status -> {
            for (String providerNo : new String[]{ACTING_PROVIDER, RECIPIENT, MRP}) {
                if (em.find(Provider.class, providerNo) == null) {
                    Provider provider = new Provider(providerNo, "Synthetic", "doctor", "F", "", "Hrm" + providerNo);
                    provider.setStatus("1");
                    em.persist(provider);
                    createdProviders.add(providerNo);
                }
            }
        });
        // CommonLabResultData resolves these once, when the class loads. A unit test in the same
        // Surefire fork may have loaded it under a mocked Spring context.
        for (String field : new String[]{"securityInfoManager", "providerLabRoutingDao"}) {
            originals.put(field, ReflectionTestUtils.getField(CommonLabResultData.class, field));
        }
        ReflectionTestUtils.setField(CommonLabResultData.class, "securityInfoManager", security);
        ReflectionTestUtils.setField(CommonLabResultData.class, "providerLabRoutingDao", labRoutes);

        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
        when(user.getLoggedInProviderNo()).thenReturn(ACTING_PROVIDER);
        when(security.hasPrivilege(user, "_lab", "w", null)).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "w", null)).thenReturn(true);
        request.setMethod("POST");
        request.setContextPath("/carlos");
    }

    @AfterEach
    void removeFixtures() {
        if (sessions != null) sessions.close();
        if (servlet != null) servlet.close();
        originals.forEach((field, value) -> ReflectionTestUtils.setField(CommonLabResultData.class, field, value));
        if (reportId != null) {
            tx.executeWithoutResult(status -> {
                for (String entity : new String[]{"HRMDocumentToProvider", "HRMDocumentToDemographic"}) {
                    em.createQuery("DELETE FROM " + entity + " WHERE hrmDocumentId = :id")
                            .setParameter("id", reportId).executeUpdate();
                }
                em.createQuery("DELETE FROM ProviderLabRoutingModel WHERE labNo = :id AND labType = 'HRM'")
                        .setParameter("id", reportId).executeUpdate();
                em.createQuery("DELETE FROM OscarLog WHERE content = 'hrm' AND contentId = :id")
                        .setParameter("id", reportId.toString()).executeUpdate();
                documents.remove(reportId);
            });
        }
        if (!createdProviders.isEmpty()) {
            tx.executeWithoutResult(status -> createdProviders.forEach(providerNo -> em.remove(em.find(Provider.class, providerNo))));
        }
    }

    private void routedTo(String providerNo) {
        tx.executeWithoutResult(status -> {
            HRMDocumentToProvider row = new HRMDocumentToProvider();
            row.setHrmDocumentId(reportId);
            row.setProviderNo(providerNo);
            row.setSignedOff(0);
            routes.persist(row);
        });
    }

    /** Files the report to a patient whose chart the user is, or is not, locked out of. */
    private void filedToPatient(boolean chartOpen) {
        tx.executeWithoutResult(status -> {
            HRMDocumentToDemographic link = new HRMDocumentToDemographic();
            link.setHrmDocumentId(reportId);
            link.setDemographicNo(PATIENT);
            patientLinks.persist(link);
        });
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(chartOpen);
        when(security.hasPrivilege(user, "_demographic", "r", String.valueOf(PATIENT))).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "r", String.valueOf(PATIENT))).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "w", String.valueOf(PATIENT))).thenReturn(true);
    }

    private String selected() {
        return "{\"files\":[\"" + reportId + ":HRM\"]}";
    }

    private void forwardTo(String providerNo) {
        request.setRequestURI("/carlos/oscarMDS/ReportReassign");
        request.setParameter("ajax", "yes");
        request.setParameter("flaggedLabs", selected());
        request.setParameter("selectedProviders", "{\"providers\":[\"" + providerNo + "\"]}");
        new ReportReassign2Action(security, favoritesDao, patientLinks, providerDao).execute();
    }

    /** The Inbox's Send to MRP for the report, naming {@link #PATIENT}, whose MRP is {@link #MRP}. */
    private void sendToMrp() throws Exception {
        sendToMrp(MRP);
    }

    /** The Inbox's Send to MRP for the report, naming {@link #PATIENT}, whose record has {@code mrp}. */
    private void sendToMrp(String mrp) throws Exception {
        DemographicManager demographics = mock(DemographicManager.class);
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setProviderNo(mrp);
        when(demographics.getDemographic(any(LoggedInInfo.class), eq(PATIENT))).thenReturn(patient);
        request.setRequestURI("/carlos/oscarMDS/SendMostResponProv");
        request.setParameter("demoId", String.valueOf(PATIENT));
        request.setParameter("docLabId", String.valueOf(reportId));
        request.setParameter("docLabType", "HRM");
        new SendMostResponProv2Action(demographics, security, patientLinks, providerDao).execute();
    }

    /** Lets the user read {@link #OTHER_PATIENT}'s chart, so a relink is a conflict, not a refusal. */
    private void otherPatientReadable() {
        when(security.isAllowedAccessToPatientRecord(user, OTHER_PATIENT)).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", "r", String.valueOf(OTHER_PATIENT))).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "r", String.valueOf(OTHER_PATIENT))).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "w", String.valueOf(OTHER_PATIENT))).thenReturn(true);
    }

    /** Whether this thread is waiting inside H2 for a row lock another transaction holds. */
    private static boolean waitingForARowLock(Thread thread) {
        Thread.State state = thread.getState();
        if (state != Thread.State.WAITING && state != Thread.State.TIMED_WAITING) return false;
        for (StackTraceElement frame : thread.getStackTrace()) {
            if (frame.getClassName().startsWith("org.h2.mvstore.tx.")) return true;
        }
        return false;
    }

    private void file() {
        request.setRequestURI("/carlos/oscarMDS/FileLabs");
        request.setParameter("flaggedLabs", selected());
        new FileLabs2Action().execute();
    }

    /** Whether the provider's HRM inbox (unsigned reports) lists the report: the inbox's own query. */
    private boolean inInboxOf(String providerNo) {
        return Boolean.TRUE.equals(tx.execute(status -> routes
                .findForInbox(providerNo, null, null, null, null, 2, 0, false, 0, 0, null, null).stream()
                .anyMatch(row -> reportId.equals(row.getHrmDocumentId()))));
    }

    private List<HRMDocumentToProvider> routingRows() {
        return routingRowsOf(reportId);
    }

    private List<HRMDocumentToProvider> routingRowsOf(int report) {
        return tx.execute(status -> List.copyOf(routes.findByHrmDocumentId(report)));
    }

    private boolean hasLabRoutingRow() {
        return Boolean.TRUE.equals(tx.execute(status -> !labRoutes.findAllLabRoutingByIdandType(reportId, "HRM").isEmpty()));
    }

    @Test
    @DisplayName("Forward puts the report in the recipient's HRM inbox and leaves the sender's alone")
    void shouldListReportInRecipientInbox_whenForwardedFromInbox() throws Exception {
        routedTo(ACTING_PROVIDER);
        assertThat(inInboxOf(RECIPIENT)).isFalse();

        forwardTo(RECIPIENT);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"success\":true");
        assertThat(inInboxOf(RECIPIENT)).isTrue();
        assertThat(inInboxOf(ACTING_PROVIDER)).isTrue();
        assertThat(hasLabRoutingRow()).as("a lab routing row for a hospital report").isFalse();
    }

    @Test
    @DisplayName("Forward of an unclaimed report hands it to the recipient")
    void shouldMoveUnclaimedReportToRecipient_whenForwardedFromInbox() throws Exception {
        routedTo(UNCLAIMED);

        forwardTo(RECIPIENT);

        assertThat(inInboxOf(RECIPIENT)).isTrue();
        assertThat(routingRows()).extracting(HRMDocumentToProvider::getProviderNo).containsExactly(RECIPIENT);
    }

    @Test
    @DisplayName("Forward to a provider number no provider has is refused and leaves the report unclaimed")
    void shouldKeepReportUnclaimed_whenForwardedToANumberNoProviderHas() throws Exception {
        routedTo(UNCLAIMED);

        forwardTo(NO_SUCH_PROVIDER);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"success\":false");
        assertThat(routingRows()).extracting(HRMDocumentToProvider::getProviderNo).containsExactly(UNCLAIMED);
        assertThat(inInboxOf(UNCLAIMED)).as("the report is still in the unclaimed inbox").isTrue();
    }

    @Test
    @DisplayName("Forward and File leave audit rows that say who had the report before")
    void shouldRecordWhoHadTheReport_whenForwardedAndFiledFromInbox() throws Exception {
        filedToPatient(true);
        routedTo(UNCLAIMED);
        when(user.getLoggedInProvider()).thenReturn(new Provider(ACTING_PROVIDER, "Synthetic", "doctor", "F", "", "Hrm"));

        forwardTo(RECIPIENT);
        response.setCommitted(false);
        response.reset();
        file();

        List<OscarLog> rows = auditRows();
        assertThat(rows).extracting(OscarLog::getProviderNo).containsExactly(ACTING_PROVIDER, ACTING_PROVIDER);
        assertThat(rows).extracting(OscarLog::getDemographicId).containsExactly(PATIENT, PATIENT);
        assertThat(rows).extracting(OscarLog::getAction).containsExactly("update", "reviewed");
        assertThat(rows.get(0).getData())
                .isEqualTo("provider " + RECIPIENT + " assigned; providers before: [-1]; after: [" + RECIPIENT + "]");
        assertThat(rows.get(1).getData()).startsWith("signed off; providers before: [" + RECIPIENT + "]; after: ["
                + RECIPIENT + ", " + ACTING_PROVIDER + " signed off ");
    }

    private List<OscarLog> auditRows() {
        return tx.execute(status -> em.createQuery(
                "SELECT l FROM OscarLog l WHERE l.content = 'hrm' AND l.contentId = :id ORDER BY l.id", OscarLog.class)
                .setParameter("id", reportId.toString()).getResultList());
    }

    @Test
    @DisplayName("Forward twice does not add a second row for the recipient")
    void shouldNotDuplicateRecipientRow_whenForwardedTwice() throws Exception {
        routedTo(ACTING_PROVIDER);

        forwardTo(RECIPIENT);
        forwardTo(RECIPIENT);

        assertThat(routingRows()).extracting(HRMDocumentToProvider::getProviderNo)
                .containsExactlyInAnyOrder(ACTING_PROVIDER, RECIPIENT);
    }

    @Test
    @DisplayName("Forward is refused with 403 and routes nothing without HRM write access")
    void shouldRouteNothing_whenForwardingUserLacksHrmWrite() throws Exception {
        routedTo(ACTING_PROVIDER);
        when(security.hasPrivilege(user, "_hrm", "w", null)).thenReturn(false);

        forwardTo(RECIPIENT);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(inInboxOf(RECIPIENT)).isFalse();
    }

    @Test
    @DisplayName("Forward of a report that does not exist fails and creates no routing row")
    void shouldCreateNoRoutingRow_whenForwardedReportDoesNotExist() throws Exception {
        int missing = reportId + 100_000;
        request.setRequestURI("/carlos/oscarMDS/ReportReassign");
        request.setParameter("ajax", "yes");
        request.setParameter("flaggedLabs", "{\"files\":[\"" + missing + ":HRM\"]}");
        request.setParameter("selectedProviders", "{\"providers\":[\"" + RECIPIENT + "\"]}");

        new ReportReassign2Action(security, favoritesDao, patientLinks, providerDao).execute();

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(routingRowsOf(missing)).isEmpty();
    }

    @Test
    @DisplayName("File signs every one of the acting provider's rows off, so the report leaves their inbox")
    void shouldRemoveReportFromActingProvidersInbox_whenFiledFromInbox() throws Exception {
        // Two rows for one provider: the table has no unique key, and one left unsigned keeps
        // the report listed.
        routedTo(ACTING_PROVIDER);
        routedTo(ACTING_PROVIDER);
        routedTo(RECIPIENT);
        assertThat(inInboxOf(ACTING_PROVIDER)).isTrue();

        file();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"success\":true");
        assertThat(inInboxOf(ACTING_PROVIDER)).isFalse();
        assertThat(inInboxOf(RECIPIENT)).as("another provider's copy").isTrue();
        assertThat(routingRows()).filteredOn(row -> ACTING_PROVIDER.equals(row.getProviderNo()))
                .hasSize(2).allSatisfy(row -> {
                    assertThat(row.getSignedOff()).isEqualTo(1);
                    assertThat(row.getSignedOffTimestamp()).isNotNull();
                });
        assertThat(hasLabRoutingRow()).as("a lab status row for a hospital report").isFalse();
    }

    @Test
    @DisplayName("File of a report filed to a readable patient signs it off")
    void shouldSignOff_whenFiledReportBelongsToAReadablePatient() throws Exception {
        routedTo(ACTING_PROVIDER);
        filedToPatient(true);

        file();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(inInboxOf(ACTING_PROVIDER)).isFalse();
    }

    @Test
    @DisplayName("File is refused with 403 and signs nothing off without HRM write access")
    void shouldLeaveReportInInbox_whenFilingUserLacksHrmWrite() throws Exception {
        routedTo(ACTING_PROVIDER);
        when(security.hasPrivilege(user, "_hrm", "w", null)).thenReturn(false);

        file();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"success\":false", "\"accepted\":false");
        assertThat(inInboxOf(ACTING_PROVIDER)).isTrue();
    }

    @Test
    @DisplayName("File is refused with 403 when the report is filed to a patient the user is locked out of")
    void shouldLeaveReportInInbox_whenFiledReportBelongsToALockedChart() throws Exception {
        routedTo(ACTING_PROVIDER);
        filedToPatient(false);

        file();

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(inInboxOf(ACTING_PROVIDER)).isTrue();
    }

    @Test
    @DisplayName("File of a report that does not exist is refused and creates no sign-off row")
    void shouldCreateNoSignOffRow_whenFiledReportDoesNotExist() throws Exception {
        int missing = reportId + 100_000;
        request.setRequestURI("/carlos/oscarMDS/FileLabs");
        request.setParameter("flaggedLabs", "{\"files\":[\"" + missing + ":HRM\"]}");

        new FileLabs2Action().execute();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(routingRowsOf(missing)).isEmpty();
    }

    @Test
    @DisplayName("Send to MRP puts a report filed to the patient in the MRP's HRM inbox")
    void shouldListReportInMrpInbox_whenSentToTheMrpOfThePatientItIsFiledTo() throws Exception {
        routedTo(UNCLAIMED);
        filedToPatient(true);

        sendToMrp();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(inInboxOf(MRP)).isTrue();
        assertThat(routingRows()).extracting(HRMDocumentToProvider::getProviderNo).containsExactly(MRP);
        assertThat(hasLabRoutingRow()).as("a lab routing row for a hospital report").isFalse();
    }

    @Test
    @DisplayName("Send to MRP answers 409 and leaves the report unclaimed when the patient's MRP number names no provider")
    void shouldKeepReportUnclaimed_whenTheMrpNumberNamesNoProvider() throws Exception {
        routedTo(UNCLAIMED);
        filedToPatient(true);

        sendToMrp(NO_SUCH_PROVIDER);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(routingRows()).extracting(HRMDocumentToProvider::getProviderNo).containsExactly(UNCLAIMED);
        assertThat(inInboxOf(UNCLAIMED)).as("the report is still in the unclaimed inbox").isTrue();
        assertThat(hasLabRoutingRow()).as("a lab routing row for a hospital report").isFalse();
    }

    @Test
    @DisplayName("Send to MRP answers 409 and routes nothing when the report is relinked while it waits for the report lock")
    void shouldRouteNothing_whenTheReportIsLinkedToAnotherPatientWhileSendToMrpWaitsForItsLock() throws Exception {
        routedTo(UNCLAIMED);
        filedToPatient(true);
        otherPatientReadable();
        Thread caller = Thread.currentThread();
        CountDownLatch relinkHeld = new CountDownLatch(1);
        AtomicBoolean callerWaited = new AtomicBoolean();
        AtomicReference<Throwable> relinkFailure = new AtomicReference<>();
        AtomicBoolean stop = new AtomicBoolean();
        // Another user moves the report to OTHER_PATIENT, as the viewer's (remove) and patient
        // search do: under the report lock, committed only once Send to MRP is waiting for it.
        Thread relink = new Thread(() -> {
            try {
                tx.executeWithoutResult(status -> {
                    assertThat(documents.findForUpdate(reportId)).isNotNull();
                    patientLinks.deleteByHrmDocumentId(reportId);
                    HRMDocumentToDemographic link = new HRMDocumentToDemographic();
                    link.setHrmDocumentId(reportId);
                    link.setDemographicNo(OTHER_PATIENT);
                    patientLinks.persist(link);
                    relinkHeld.countDown();
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                    while (!stop.get() && System.nanoTime() < deadline) {
                        if (waitingForARowLock(caller)) {
                            callerWaited.set(true);
                            return;
                        }
                        Thread.onSpinWait();
                    }
                });
            } catch (Throwable failure) {
                relinkFailure.set(failure);
                relinkHeld.countDown();
            }
        }, "hrm-relink");
        relink.start();
        try {
            assertThat(relinkHeld.await(10, TimeUnit.SECONDS)).isTrue();

            // Before the lock the report is still filed to PATIENT, as the request says.
            sendToMrp();
        } finally {
            // On every path the relink commits and ends before teardown deletes the report: a
            // failure above must not leave it holding the report lock while the fixtures go.
            stop.set(true);
            relink.join(TimeUnit.SECONDS.toMillis(20));
        }
        assertThat(relink.isAlive()).as("the relink thread ended").isFalse();
        assertThat(relinkFailure.get()).isNull();
        assertThat(callerWaited).as("Send to MRP waited for the report lock the relink held").isTrue();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(inInboxOf(MRP)).as("the first patient's MRP got the report").isFalse();
        assertThat(routingRows()).extracting(HRMDocumentToProvider::getProviderNo).containsExactly(UNCLAIMED);
        List<HRMDocumentToDemographic> links = tx.execute(status -> List.copyOf(patientLinks.findByHrmDocumentId(reportId)));
        assertThat(links).extracting(HRMDocumentToDemographic::getDemographicNo).containsExactly(OTHER_PATIENT);
    }
}
