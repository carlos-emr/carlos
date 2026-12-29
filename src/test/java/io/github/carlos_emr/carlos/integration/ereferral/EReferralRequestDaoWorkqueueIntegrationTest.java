/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPatientDto;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueueController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueueForm;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManagerFactory;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * The eReferral work queue page action over the real {@link EReferralRequestDao}: which referrals
 * a clinician finds on it, and in what order.
 *
 * <p>Runs on H2 by default and on physical MariaDB when {@code CARLOS_TEST_MARIADB_DAO=true}
 * (the CI MariaDB DAO lane).</p>
 *
 * @since 2026-12-24
 */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = EReferralRequestDaoWorkqueueIntegrationTest.Config.class)
@Tag("integration")
@Tag("dao")
@Tag("mariadb-native")
@DisplayName("eReferral work queue")
class EReferralRequestDaoWorkqueueIntegrationTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 1, 9, 0);

    @Autowired private EReferralRequestDao requestDao;
    @Autowired private PlatformTransactionManager transactions;

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final SmartFeatureAvailability ontario = new SmartFeatureAvailability(() -> "ON");
    private final Set<Integer> refusedPatients = new HashSet<>();
    private final Set<Integer> refusedConPatients = new HashSet<>();
    private final Set<Integer> lockedPatients = new HashSet<>();
    private final LoggedInInfo clinician = new LoggedInInfo();
    private MockHttpServletRequest request;
    /** The form of the controller that was made last. */
    private ViewEReferralWorkqueueForm form;

    @BeforeEach
    void signInClinician() {
        inTransaction(() -> {
            for (EReferralRequest row : requestDao.findAll(0, 1000)) {
                requestDao.remove(row.getId());
            }
        });
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        clinician.setLoggedInProvider(provider);
        when(security.hasPrivilege(any(), eq("_con"), any(), eq((String) null))).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_con"), any(), any(String.class)))
                .thenAnswer(call -> !refusedConPatients.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(security.hasPrivilegeReadOnlyOrThrow(any(), eq("_con"), eq("r"), any(String.class)))
                .thenAnswer(call -> !refusedConPatients.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), any(String.class)))
                .thenAnswer(call -> !refusedPatients.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(security.hasPrivilegeReadOnlyOrThrow(any(), eq("_demographic"), eq("r"), any(String.class)))
                .thenAnswer(call -> !refusedPatients.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(security.isAllowedAccessToPatientRecord(any(), any()))
                .thenAnswer(call -> !lockedPatients.contains(call.<Integer>getArgument(1)));
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
    }

    @Test
    @DisplayName("should show an open referral that sixty newer closed ones used to push off the page")
    void shouldShowOldOpenReferral_whenManyClosedOnesAreNewer() throws Exception {
        save("FAKE-open", 1, "active", 0);
        for (int i = 1; i <= 60; i++) {
            save("FAKE-done-" + i, 1, "completed", i);
        }

        assertThat(idsOf(open(queue(), new ViewEReferralWorkqueueForm()))).containsExactly("FAKE-open");
    }

    @Test
    @DisplayName("should reach every open referral once, page by page, and none of a refused patient")
    void shouldReachEveryReadableOpenReferral_whenPagesAreFollowed() throws Exception {
        refusedPatients.add(2);
        lockedPatients.add(3);
        List<String> readable = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            // Four in a row share one minute: only the id tells them apart.
            save("FAKE-readable-" + i, 1, "active", i / 4);
            readable.add(0, "FAKE-readable-" + i);
        }
        for (int i = 0; i < 120; i++) {
            save("FAKE-refused-" + i, 2 + i % 2, "active", 100 + i);
        }

        MockHttpServletRequest first = open(queue(), new ViewEReferralWorkqueueForm());
        assertThat(idsOf(first)).containsExactlyElementsOf(readable.subList(0, 50));
        assertThat(first.getAttribute("ereferralNextAfter")).isNotNull();

        MockHttpServletRequest second = open(after(first, false), form);
        assertThat(idsOf(second)).containsExactlyElementsOf(readable.subList(50, 60));
        assertThat(second.getAttribute("ereferralNextAfter")).isNull();
    }

    @Test
    @DisplayName("should offer no further page when only a refused patient's referrals follow")
    void shouldNotOfferNextPage_whenOnlyRefusedReferralsFollow() throws Exception {
        refusedPatients.add(2);
        save("FAKE-refused", 2, "active", 0);
        for (int i = 1; i <= 50; i++) {
            save("FAKE-open-" + i, 1, "active", i);
        }

        MockHttpServletRequest page = open(queue(), new ViewEReferralWorkqueueForm());

        assertThat(idsOf(page)).hasSize(50).doesNotContain("FAKE-refused");
        assertThat(page.getAttribute("ereferralNextAfter")).isNull();
    }

    @Test
    @DisplayName("should not skip an open referral when others change or close between two pages")
    void shouldKeepUnchangedReferral_whenOthersChangeBetweenPages() throws Exception {
        for (int i = 0; i < 60; i++) {
            save("FAKE-open-" + i, 1, "active", i);
        }
        MockHttpServletRequest first = open(queue(), new ViewEReferralWorkqueueForm());
        for (int i = 50; i < 60; i++) {
            change("FAKE-open-" + i, i % 2 == 0 ? "completed" : "active", 200 + i);
        }

        assertThat(idsOf(open(after(first, false), form))).containsExactly(
                "FAKE-open-9", "FAKE-open-8", "FAKE-open-7", "FAKE-open-6", "FAKE-open-5",
                "FAKE-open-4", "FAKE-open-3", "FAKE-open-2", "FAKE-open-1", "FAKE-open-0");
    }

    @Test
    @DisplayName("should list completed and revoked referrals after the open ones when asked for")
    void shouldListClosedAfterOpen_whenClosedAreIncluded() throws Exception {
        for (int i = 0; i < 50; i++) {
            save("FAKE-open-" + i, 1, i % 2 == 0 ? "active" : "on-hold", i % 2 == 0 ? "rejected" : "failed", i);
        }
        save("FAKE-finished-by-specialist", 1, "active", "Completed", 98);
        save("FAKE-cancelled-by-specialist", 1, "on-hold", "cancelled", 99);
        save("FAKE-completed", 1, "Completed", 100);
        save("FAKE-revoked", 1, EReferralRequest.STATUS_REVOKED, 101);
        save("FAKE-revoked-by-partner", 1, "revoked", 102);
        ViewEReferralWorkqueueController all = queue();
        ViewEReferralWorkqueueForm allForm = new ViewEReferralWorkqueueForm();
        allForm.setIncludeClosed(true);

        MockHttpServletRequest first = open(all, allForm);
        assertThat(idsOf(first)).hasSize(50).allMatch(id -> id.startsWith("FAKE-open-"));

        MockHttpServletRequest second = open(after(first, true), form);
        assertThat(idsOf(second)).containsExactly("FAKE-revoked-by-partner", "FAKE-revoked", "FAKE-completed",
                "FAKE-cancelled-by-specialist", "FAKE-finished-by-specialist");
        assertThat(idsOf(open(queue(), new ViewEReferralWorkqueueForm()))).hasSize(50).doesNotContainAnyElementsOf(idsOf(second));
    }

    @Test
    @DisplayName("should page through one patient's referrals only when the queue is opened for a patient")
    void shouldStayWithThePatient_whenOpenedForOne() throws Exception {
        for (int i = 0; i < 55; i++) {
            save("FAKE-one-" + i, 1, "active", i);
            save("FAKE-other-" + i, 4, "active", i);
        }
        ViewEReferralWorkqueueController one = queue();
        ViewEReferralWorkqueueForm oneForm = new ViewEReferralWorkqueueForm();
        oneForm.setDemographicNo("1");

        MockHttpServletRequest first = open(one, oneForm);
        ViewEReferralWorkqueueController next = after(first, false);
        form.setDemographicNo("1");
        MockHttpServletRequest second = open(next, form);

        assertThat(idsOf(first)).hasSize(50).allMatch(id -> id.startsWith("FAKE-one-"));
        assertThat(idsOf(second)).hasSize(5).allMatch(id -> id.startsWith("FAKE-one-"));
    }

    @Test
    @DisplayName("should name the patients of the rows shown and read no refused patient")
    @SuppressWarnings("unchecked")
    void shouldNameOnlyShownPatients_whenSomeAreRefused() throws Exception {
        refusedPatients.add(2);
        save("FAKE-readable", 1, "active", 0);
        save("FAKE-refused", 2, "active", 1);
        save("FAKE-imported", 4, "active", 2);
        Demographic complete = patient(1, "FAKE-DOE", "JANE", "1980", "02", "03", "FAKE-77");
        // Some imports left the parts of a missing birth date empty rather than null.
        Demographic imported = patient(4, "FAKE-ROE", "SAM", "", "", "", null);
        when(demographicDao.getDemographics(List.of(4, 1))).thenReturn(List.of(complete, imported));

        MockHttpServletRequest page = open(queue(), new ViewEReferralWorkqueueForm());

        assertThat((Map<Integer, EReferralPatientDto>) page.getAttribute("ereferralPatients"))
                .containsOnly(
                        entry(1, new EReferralPatientDto("FAKE-DOE, JANE", "1980-02-03", "FAKE-77")),
                        entry(4, new EReferralPatientDto("FAKE-ROE, SAM", "", "")));
        verify(demographicDao).getDemographics(List.of(4, 1));
        verifyNoMoreInteractions(demographicDao);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"1", "open_2026-13-45T99:00_1", "open_2026-12-01T09:00_0", "closed_2026-12-01T09:00_1",
            "open_2026-12-01T09:00_1' OR 1=1"})
    @DisplayName("should refuse a page position that no page handed out")
    void shouldRefusePage_forMalformedPosition(String position) throws Exception {
        ViewEReferralWorkqueueController action = queue();
        ViewEReferralWorkqueueForm actionForm = new ViewEReferralWorkqueueForm();
        actionForm.setAfter(position);
        MockHttpServletResponse response = new MockHttpServletResponse();
        bind();

        assertThat(action.execute(request, response, actionForm)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
    }

    @Test
    @DisplayName("should hide referrals and refuse single-patient workqueue when patient-scoped _con is denied")
    void shouldHideReferrals_whenPatientScopedConsultationPrivilegeDenied() throws Exception {
        refusedConPatients.add(2);
        save("FAKE-allowed", 1, "active", 0);
        save("FAKE-con-denied", 2, "active", 1);

        assertThat(idsOf(open(queue(), new ViewEReferralWorkqueueForm()))).containsExactly("FAKE-allowed");

        ViewEReferralWorkqueueController single = queue();
        ViewEReferralWorkqueueForm singleForm = new ViewEReferralWorkqueueForm();
        singleForm.setDemographicNo("2");
        bind();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> single.execute(request, new MockHttpServletResponse(), singleForm))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con)");
    }

    @Test
    void shouldKeepTenDigitPatientNumberScopedToItsChart() throws Exception {
        save("FAKE-ten-digits", 1234567890, "active", 0);
        save("FAKE-other", 1, "active", 1);
        var action = queue();
        ViewEReferralWorkqueueForm actionForm = new ViewEReferralWorkqueueForm();
        actionForm.setDemographicNo("1234567890");
        assertThat(idsOf(open(action, actionForm))).containsExactly("FAKE-ten-digits");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"abc", "0", "-1", "2147483648", "12345678901", "1 OR 1=1"})
    @DisplayName("should refuse non-blank invalid demographicNo with 400 instead of listing all patients")
    void shouldRefuseWorkqueue_whenDemographicNoIsInvalid(String badDemographicNo) throws Exception {
        save("FAKE-open", 1, "active", 0);
        ViewEReferralWorkqueueController action = queue();
        ViewEReferralWorkqueueForm actionForm = new ViewEReferralWorkqueueForm();
        actionForm.setDemographicNo(badDemographicNo);
        MockHttpServletResponse response = new MockHttpServletResponse();
        bind();

        assertThat(action.execute(request, response, actionForm)).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
    }

    private ViewEReferralWorkqueueController queue() {
        return new ViewEReferralWorkqueueController(security, ontario, providerOf(requestDao),
                providerOf(mock(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao.class)), demographicDao, registered(CaseManagementManager.class));
    }

    private ViewEReferralWorkqueueController after(MockHttpServletRequest page, boolean includeClosed) {
        ViewEReferralWorkqueueController next = queue();
        form = new ViewEReferralWorkqueueForm();
        form.setIncludeClosed(includeClosed);
        form.setAfter((String) page.getAttribute("ereferralNextAfter"));
        return next;
    }

    private MockHttpServletRequest open(ViewEReferralWorkqueueController action, ViewEReferralWorkqueueForm actionForm) throws Exception {
        MockHttpServletRequest request = bind();
        assertThat(action.execute(request, new MockHttpServletResponse(), actionForm)).isEqualTo("success");
        return request;
    }

    private MockHttpServletRequest bind() {
        request = new MockHttpServletRequest("GET", "/carlos/ereferral/viewWorkqueue");
        request.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        return request;
    }

    @SuppressWarnings("unchecked")
    private static List<String> idsOf(MockHttpServletRequest request) {
        List<String> ids = new ArrayList<>();
        for (EReferralRequest row : (List<EReferralRequest>) request.getAttribute("ereferralRequests")) {
            ids.add(row.getFhirServiceRequestId());
        }
        return ids;
    }

    private static Demographic patient(int number, String last, String first,
            String year, String month, String day, String chartNo) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(number);
        patient.setLastName(last);
        patient.setFirstName(first);
        patient.setYearOfBirth(year);
        patient.setMonthOfBirth(month);
        patient.setDateOfBirth(day);
        patient.setChartNo(chartNo);
        return patient;
    }

    private void save(String serviceRequestId, int demographicNo, String status, int minutes) {
        save(serviceRequestId, demographicNo, status, null, minutes);
    }

    private void save(String serviceRequestId, int demographicNo, String status, String taskStatus, int minutes) {
        EReferralRequest row = new EReferralRequest();
        row.setFhirServiceRequestId(serviceRequestId);
        row.setDemographicNo(demographicNo);
        row.setProviderNo("999998");
        row.setStatus(status);
        row.setTaskStatus(taskStatus);
        row.setRevoked(EReferralRequest.STATUS_REVOKED.equals(status));
        row.setCreatedAt(BASE.plusMinutes(minutes));
        row.setLastUpdateDate(BASE.plusMinutes(minutes));
        inTransaction(() -> requestDao.persist(row));
    }

    private void change(String serviceRequestId, String status, int minutes) {
        inTransaction(() -> {
            EReferralRequest row = requestDao.findByFhirServiceRequestId(serviceRequestId).orElseThrow();
            row.setStatus(status);
            row.setLastUpdateDate(BASE.plusMinutes(minutes));
            requestDao.merge(row);
        });
    }

    private void inTransaction(Runnable work) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> work.run());
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close") IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("ereferral_queue");
        }

        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(database.dataSource());
            factory.setManagedTypes(PersistenceManagedTypes.of(EReferralRequest.class.getName(),
                    EReferralCommunication.class.getName(), EReferralMessageLog.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean EReferralRequestDao requestDao() {
            return new EReferralRequestDao();
        }
    }
}
