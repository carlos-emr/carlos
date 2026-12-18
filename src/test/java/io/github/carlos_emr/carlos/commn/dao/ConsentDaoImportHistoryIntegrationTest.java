/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.DocumentManagerImpl;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManagerImpl;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.transaction.annotation.Transactional;

/** Checks imported consent histories and patient chart access after retiring the provider consent filter. */
@Tag("integration")
@Tag("dao")
@Transactional
class ConsentDaoImportHistoryIntegrationTest extends CarlosTestBase {
    @Autowired
    private ConsentDao consentDao;
    @Autowired
    private ConsentTypeDao consentTypeDao;
    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void shouldIgnoreDeletedHistoryInBothActiveLookups() {
        ConsentType type = type("o19_deleted_history");
        Consent live = consent(type, false, false, 1000L);
        consent(type, true, true, 2000L);
        assertThat(consentDao.findByDemographicAndConsentTypeId(550301, type.getId()).getId())
                .isEqualTo(live.getId());
        assertThat(consentDao.findByDemographicAndConsentType(550301, type.getType()).getId())
                .isEqualTo(live.getId());
    }

    @Test
    void shouldKeepLiveOptOutDistinctFromNewerRetiredHistory() {
        ConsentType type = type("o19_duplicate_history");
        Consent optout = consent(type, true, false, 1000L);
        consent(type, false, true, 2000L);
        assertThat(consentDao.findByDemographicAndConsentTypeId(550301, type.getId()).getId())
                .isEqualTo(optout.getId());
        assertThat(consentDao.findByDemographicAndConsentType(550301, type.getType()).getId())
                .isEqualTo(optout.getId());
    }

    @Test
    void shouldKeepImportedOptOutsReadableAsHistory() {
        var provider = caller("719501");
        var filter = providerFilter(provider);
        var decision = consent(550301, filter, true, false, 1000L);
        PatientConsentManager policy = applicationContext.getAutowireCapableBeanFactory()
                .createBean(PatientConsentManagerImpl.class);
        assertThat(policy.getActiveConsentTypes()).extracting(ConsentType::getId).doesNotContain(filter.getId());
        assertThat(policy.getProviderSpecificConsent(provider).getId()).isEqualTo(filter.getId());
        assertThat(consentDao.findByDemographicAndConsentTypeId(550301, filter.getId()).getId()).isEqualTo(decision.getId());
        assertThat(consentDao.findByDemographicAndConsentTypeId(550301, filter.getId()).isOptout()).isTrue();
    }

    @Test
    void shouldApplyChartAccessToClinicalRowsRegardlessOfHistoricalConsent() {
        var first = caller("719501");
        var second = caller("719502");
        var unfiltered = caller("719503");
        int patientA = patientWithClinicalRows(first, "Document A", "70", "76");
        int patientB = patientWithClinicalRows(second, "Document B", "82");
        configureConsent(first, second, patientA, patientB);
        entityManager.flush();
        entityManager.clear();

        // The DAO test context supplies the database repositories. Wire the same managers used
        // by DocumentWs and MeasurementService so each read includes the provider's actual policy.
        try (var services = new AnnotationConfigApplicationContext()) {
            services.setParent(applicationContext);
            var access = mock(SecurityInfoManager.class);
            when(access.hasPrivilege(any(), anyString(),
                    eq("r"), anyString())).thenReturn(true);
            when(access.isAllowedAccessToPatientRecord(any(),
                    anyInt())).thenReturn(true);
            services.getBeanFactory().registerSingleton("securityInfoManager", access);
            services.register(DocumentManagerImpl.class, MeasurementManagerImpl.class);
            services.refresh();
            assertClinicalRows(services, first, patientA, List.of("Document A"), List.of("70", "76"));
            assertClinicalRows(services, first, patientB, List.of("Document B"), List.of("82"));
            assertClinicalRows(services, second, patientA, List.of("Document A"), List.of("70", "76"));
            assertClinicalRows(services, second, patientB, List.of("Document B"), List.of("82"));
            assertClinicalRows(services, unfiltered, patientA, List.of("Document A"), List.of("70", "76"));
            assertClinicalRows(services, unfiltered, patientB, List.of("Document B"), List.of("82"));
            when(access.isAllowedAccessToPatientRecord(first, patientA)).thenReturn(false);
            assertThatThrownBy(() -> services.getBean(DocumentManager.class)
                    .getDocumentsByDemographicIdUpdateAfterDate(first, patientA, new Date(0))).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> services.getBean(MeasurementManager.class)
                    .getMeasurementByType(first, patientA, List.of("HR"))).isInstanceOf(SecurityException.class);
        }
    }

    private void assertClinicalRows(AnnotationConfigApplicationContext services, LoggedInInfo caller, int patient,
            List<String> documents, List<String> readings) {
        assertThat(services.getBean(DocumentManager.class).getDocumentsByDemographicIdUpdateAfterDate(caller, patient, new Date(0)))
                .as("documents returned to %s for patient %s", caller.getLoggedInProviderNo(), patient)
                .extracting(Document::getDocdesc).containsExactlyInAnyOrderElementsOf(documents);
        assertThat(services.getBean(MeasurementManager.class).getMeasurementByType(caller, patient, List.of("HR")))
                .as("measurements returned to %s for patient %s", caller.getLoggedInProviderNo(), patient)
                .extracting(Measurement::getDataField).containsExactlyInAnyOrderElementsOf(readings);
    }

    private int patientWithClinicalRows(LoggedInInfo owner, String description, String... values) {
        String provider = owner.getLoggedInProviderNo();
        Demographic patient = new Demographic();
        patient.setLastName("Synthetic consent test");
        patient.setFirstName(description);
        patient.setPrefName("");
        patient.setSex("U");
        patient.setProviderNo(provider);
        entityManager.persist(patient);
        int id = patient.getDemographicNo();

        Document document = new Document();
        document.setDoctype("consult");
        document.setDocdesc(description);
        document.setDocfilename("consent-" + id + ".pdf");
        document.setDoccreator(provider);
        document.setResponsible(provider);
        document.setContenttype("application/pdf");
        document.setStatus('A');
        entityManager.persist(document);
        CtlDocument link = new CtlDocument();
        link.getId().setModule("demographic");
        link.getId().setModuleId(id);
        link.getId().setDocumentNo(document.getDocumentNo());
        link.setStatus("A");
        entityManager.persist(link);
        for (String value : values) {
            Measurement measurement = new Measurement();
            measurement.setDemographicId(id);
            measurement.setProviderNo(provider);
            measurement.setType("HR");
            measurement.setDataField(value);
            measurement.setDateObserved(new Date());
            measurement.setMeasuringInstruction("bpm");
            entityManager.persist(measurement);
        }
        return id;
    }

    private void configureConsent(LoggedInInfo first, LoggedInInfo second, int patientA, int patientB) {
        ConsentType firstFilter = providerFilter(first);
        ConsentType secondFilter = providerFilter(second);
        consent(patientA, firstFilter, false, false, 1000L);
        consent(patientB, firstFilter, true, false, 1000L);
        consent(patientB, secondFilter, false, false, 1000L);
    }

    private LoggedInInfo caller(String providerNo) {
        Provider provider = new Provider(providerNo);
        provider.setFirstName("Synthetic");
        provider.setLastName("Consent " + providerNo);
        provider.setProviderType("doctor");
        provider.setSex("U");
        provider.setSpecialty("GP");
        provider.setStatus("1");
        entityManager.persist(provider);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider);
        return login;
    }

    private ConsentType providerFilter(LoggedInInfo caller) {
        ConsentType type = new ConsentType();
        type.setName("Synthetic provider filter " + caller.getLoggedInProviderNo());
        type.setType(ConsentType.PROVIDER_CONSENT_FILTER);
        type.setProviderNo(caller.getLoggedInProviderNo());
        type.setActive(true);
        consentTypeDao.persist(type);
        return type;
    }

    private ConsentType type(String code) {
        ConsentType type = new ConsentType();
        type.setName(code);
        type.setType(code);
        type.setActive(true);
        consentTypeDao.persist(type);
        return type;
    }

    private Consent consent(ConsentType type, boolean optout, boolean deleted, long edited) {
        return consent(550301, type, optout, deleted, edited);
    }

    private Consent consent(int demographicNo, ConsentType type, boolean optout, boolean deleted, long edited) {
        Consent record = new Consent();
        record.setDemographicNo(demographicNo);
        record.setConsentTypeId(type.getId());
        record.setExplicit(true);
        record.setOptout(optout);
        record.setDeleted(deleted);
        record.setEditDate(new Date(edited));
        consentDao.persist(record);
        hibernateTemplate.flush();
        return record;
    }
}
