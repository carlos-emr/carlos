/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.sql.Date;

import io.github.carlos_emr.carlos.billing.CA.filters.CodeFilterManager;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFormViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDAO;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServicePremiumDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingTypeDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Exercise the Ontario Flyway assignments and their dated fee rows together. */
@Tag("mariadb-native")
@Tag("flyway-schema")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_PROVINCE", matches = "on")
class BillingOnFormInpatientMariaDbIntegrationTest extends CarlosTestBase {

    @Autowired
    private CtlBillingServiceDao forms;
    @Autowired
    private BillingServiceDao services;

    @Test
    void shouldUseGeneralPractice_whenOntarioSeedHasNoInpatientForm() {
        assertGeneralPracticeForAllVisits();
    }

    @Test
    void shouldUseGeneralPractice_whenInpatientShortcutsAreDisabled() {
        addClinicShortcut("D");
        assertGeneralPracticeForAllVisits();
    }

    @Test
    void shouldUseClinicLayoutOnlyForInpatientVisits_whenInpatientShortcutsAreActive() {
        addClinicShortcut("A");
        assertGrid("01", "MFP", "General Practice", "group1_MFP", "A001A");
        for (String visit : new String[]{"02", "04"}) {
            assertGrid(visit, "MIP", "Clinic ward", "group2_MIP", "A007A");
        }
    }

    private void assertGeneralPracticeForAllVisits() {
        for (String visit : new String[]{"01", "02", "04"}) {
            assertGrid(visit, "MFP", "General Practice", "group1_MFP", "A001A");
        }
    }

    private void addClinicShortcut(String status) {
        CtlBillingService entry = new CtlBillingService();
        entry.setServiceType("MIP");
        entry.setServiceTypeName("Clinic ward");
        entry.setServiceGroup("Group2");
        entry.setServiceGroupName("Ward");
        entry.setServiceCode("A007A");
        entry.setStatus(status);
        entry.setServiceOrder(1);
        forms.persist(entry);
        hibernateTemplate.flush();
    }

    private void assertGrid(String visit, String expected, String label, String group, String code) {
        ProviderPreferenceDao preferences = mock(ProviderPreferenceDao.class);
        ProviderPreference preference = new ProviderPreference();
        preference.setDefaultServiceType("MFP");
        when(preferences.find("999998")).thenReturn(preference);
        var resolver = new BillingOnFormBillFormResolver(forms, preferences, mock(MyGroupDao.class));
        CodeFilterManager filters = mock(CodeFilterManager.class);
        when(filters.isCodeValid(anyString(), isNull(), eq(false), any(), any())).thenReturn(true);
        var composer = new BillingOnFormServiceGridComposer(services, mock(CtlBillingServicePremiumDao.class),
                mock(CSSStylesDAO.class), filters, mock(CtlBillingTypeDao.class), mock(DiagnosticCodeDao.class));

        var builder = BillingOnFormViewModel.builder();
        var resolved = resolver.resolve(builder, new MockHttpServletRequest(), visit, "", "999998", "999998", "999998");
        Date date = Date.valueOf("2026-08-01");
        composer.compose(builder, resolved, date, date, new Demographic());

        var model = builder.build();
        assertThat(resolved.ctlBillForm()).as("visit %s", visit).isEqualTo(expected);
        assertThat(model.getRequestContext().ctlBillForm()).isEqualTo(expected);
        assertThat(model.getBillForm().defaultFormName()).isEqualTo(label);
        assertThat(model.getServiceGrid().codesByServiceType().get(group))
                .extracting(BillingOnFormViewModel.ServiceCodeEntry::serviceCode).contains(code);
    }
}
