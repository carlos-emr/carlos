/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Which provider a hospital report goes to when the clinic's provider table holds the addressed licence
 * number more than once. The provider records and their lookup are real; the report's own rows are not.
 */
@Tag("integration")
@Tag("dao")
@Tag("hrm")
@DisplayName("HRM report routing by licence number")
@Transactional
class HrmRoutingServiceIntegrationTest extends CarlosTestBase {

    private static final String BY_LICENCE_TYPE = "OMD_match_using_OLIS_identifier_type";
    private static final int REPORT_ID = 77;

    @Autowired
    private ProviderDao providerDao;

    private final List<String> inboxes = new ArrayList<>();
    private HrmRoutingService routing;
    private String configuredMatching;

    @BeforeEach
    void setUp() {
        configuredMatching = CarlosProperties.getInstance().getProperty(BY_LICENCE_TYPE);
        CarlosProperties.getInstance().remove(BY_LICENCE_TYPE);
        HRMDocumentDao documents = mock(HRMDocumentDao.class);
        when(documents.findForUpdate(anyInt())).thenReturn(new HRMDocument());
        HRMDocumentToProviderDao routes = mock(HRMDocumentToProviderDao.class);
        doAnswer(call -> inboxes.add(((HRMDocumentToProvider) call.getArgument(0)).getProviderNo()))
                .when(routes).persist(any(HRMDocumentToProvider.class));
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        routing = new HrmRoutingService(documents, routes, mock(HrmReportSubClassAssignmentRepository.class),
                providerDao, mock(DemographicDao.class), mock(DemographicCustDao.class),
                mock(IncomingLabRulesDao.class), transactions);
    }

    @AfterEach
    void restoreMatchingOption() {
        if (configuredMatching == null) {
            CarlosProperties.getInstance().remove(BY_LICENCE_TYPE);
        } else {
            CarlosProperties.getInstance().setProperty(BY_LICENCE_TYPE, configuredMatching);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRouteToActiveProvider_whenInactiveRecordHasSameLicence(boolean byLicenceType) {
        matchByLicenceType(byLicenceType);
        provider("500100", "0", "CPSO", "77123");
        provider("500200", "1", "CPSO", "77123");

        assertThat(deliver("D77123")).isTrue();
        assertThat(inboxes).containsExactly("500200");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRouteToAddressedCollege_whenOtherCollegeUsesSameNumber(boolean byLicenceType) {
        matchByLicenceType(byLicenceType);
        provider("500100", "1", "OCP", "77123");
        provider("500200", "1", "CPSO", "77123");

        assertThat(deliver("D77123")).isTrue();
        assertThat(inboxes).containsExactly("500200");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldLeaveReportUnassigned_whenTwoActiveProvidersFit(boolean byLicenceType) {
        matchByLicenceType(byLicenceType);
        provider("500100", "1", "CPSO", "77123");
        provider("500200", "1", "CPSO", "77123");
        // The same digits as a billing number of somebody else must not decide it either.
        Provider other = provider("500300", "1", "CPSO", "88999");
        other.setOhipNo("77123");
        hibernateTemplate.flush();

        assertThat(deliver("D77123")).isFalse();
        assertThat(inboxes).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRouteToInactiveProvider_whenItIsTheOnlyMatch(boolean byLicenceType) {
        matchByLicenceType(byLicenceType);
        provider("500100", "0", "CPSO", "77123");
        provider("500200", "1", "OCP", "77123");

        // The forwarding rules of a departed provider may still pass the report on.
        assertThat(deliver("D77123")).isTrue();
        assertThat(inboxes).containsExactly("500100");
    }

    @Test
    void shouldLeaveReportUnassigned_whenOnlyOtherCollegeHasTheNumber() {
        provider("500100", "1", "OCP", "77123");

        assertThat(deliver("D77123")).isFalse();
        assertThat(inboxes).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {"null", "''", "' '", "CLINIC-OWN-TYPE"})
    void shouldRouteReport_whenLicenceTypeIsNotStated(String type) {
        provider("500100", "1", "OCP", "77123");
        provider("500200", "1", type, "77123");
        provider("500300", "0", "CPSO", "77123");

        assertThat(deliver("D77123")).isTrue();
        assertThat(inboxes).containsExactly("500200");
    }

    @Test
    void shouldPreferStatedCollege_whenAnotherActiveRecordHasNoLicenceType() {
        provider("500100", "1", null, "77123");
        provider("500200", "1", "CPSO", "77123");

        assertThat(deliver("D77123")).isTrue();
        assertThat(inboxes).containsExactly("500200");
    }

    @ParameterizedTest
    @CsvSource({"CNORNP,false", "CNORN,false", "CNORPN,false", "CNO,false", "CNORNP,true", "CNO,true"})
    void shouldRouteToNurse_whenRecordHasAnOntarioNursingLicenceType(String type, boolean byLicenceType) {
        matchByLicenceType(byLicenceType);
        provider("500100", "1", "CPSO", "87654321");
        provider("500200", "1", type, "87654321");

        assertThat(deliver("N87654321")).isTrue();
        assertThat(inboxes).containsExactly("500200");
    }

    @Test
    void shouldIgnoreCollege_whenAddressHasNoPrefix() {
        provider("500100", "0", "CPSO", "77123");
        provider("500200", "1", "OCP", "77123");

        assertThat(deliver("77123")).isTrue();
        assertThat(inboxes).containsExactly("500200");
    }

    private boolean deliver(String recipient) {
        HRMReport report = mock(HRMReport.class);
        when(report.getDeliverToUserId()).thenReturn(recipient);
        return routing.deliverToProviders(REPORT_ID, report);
    }

    private static void matchByLicenceType(boolean on) {
        if (on) {
            CarlosProperties.getInstance().setProperty(BY_LICENCE_TYPE, "true");
        }
    }

    private Provider provider(String providerNo, String status, String licenceType, String licenceNo) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setFirstName("FAKE");
        provider.setLastName("FAKE-" + providerNo);
        provider.setStatus(status);
        provider.setProviderType("doctor");
        provider.setSex("F");
        provider.setSpecialty("");
        provider.setPractitionerNoType(licenceType);
        provider.setPractitionerNo(licenceNo);
        hibernateTemplate.save(provider);
        hibernateTemplate.flush();
        return provider;
    }
}
