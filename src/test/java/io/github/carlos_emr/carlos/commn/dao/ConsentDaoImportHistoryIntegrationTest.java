/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.PatientConsentManager;
import io.github.carlos_emr.carlos.managers.PatientConsentManagerImpl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/** Imported consent histories retain retired rows alongside the deciding record. */
@Tag("integration")
@Tag("dao")
@Transactional
class ConsentDaoImportHistoryIntegrationTest extends CarlosTestBase {
    @Autowired
    private ConsentDao consentDao;
    @Autowired
    private ConsentTypeDao consentTypeDao;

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
    void shouldApplyOnlyTheAuthenticatedProvidersFilter_whenTwoProvidersConfigureConsent() {
        PatientConsentManager policy = applicationContext.getAutowireCapableBeanFactory()
                .createBean(PatientConsentManagerImpl.class);
        var first = caller("719501");
        var second = caller("719502");
        var unfiltered = caller("719503");
        ConsentType firstFilter = providerFilter(first);
        ConsentType secondFilter = providerFilter(second);
        consent(550301, firstFilter, false, false, 1000L);
        consent(550302, firstFilter, true, false, 1000L);
        consent(550302, secondFilter, false, false, 1000L);

        assertThat(policy.permitsPatientRead(first, 550301)).isTrue();
        assertThat(policy.permitsPatientRead(first, 550302)).isFalse();
        assertThat(policy.permitsPatientRead(second, 550301)).isFalse();
        assertThat(policy.permitsPatientRead(second, 550302)).isTrue();
        assertThat(policy.permitsPatientRead(unfiltered, 550301)).isTrue();
        assertThat(policy.permitsPatientRead(unfiltered, 550302)).isTrue();
    }

    private LoggedInInfo caller(String providerNo) {
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(providerNo));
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
