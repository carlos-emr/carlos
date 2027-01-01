/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.CarlosProperties;

import io.github.carlos_emr.carlos.commn.dao.BillCenterDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.BillCenter;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProviderAddFormViewModelAssembler}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("admin")
@DisplayName("ProviderAddFormViewModelAssembler")
@ResourceLock("io.github.carlos_emr.CarlosProperties")
class ProviderAddFormViewModelAssemblerUnitTest {

    private final ProviderDataDao providerDataDao = mock(ProviderDataDao.class);
    private final SiteDao siteDao = mock(SiteDao.class);
    private final LookupListManager lookupListManager = mock(LookupListManager.class);
    private final ClinicNbrDao clinicNbrDao = mock(ClinicNbrDao.class);
    private final BillCenterDao billCenterDao = mock(BillCenterDao.class);
    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);

    private final ProviderAddFormViewModelAssembler assembler = new ProviderAddFormViewModelAssembler(
            providerDataDao, siteDao, lookupListManager, clinicNbrDao, billCenterDao, securityInfoManager);
    private String previousRmaEnabled;

    @BeforeEach
    void setUp() {
        previousRmaEnabled = CarlosProperties.getInstance().getProperty("rma_enabled");
        CarlosProperties.getInstance().setProperty("rma_enabled", "true");
    }

    @AfterEach
    void tearDown() {
        if (previousRmaEnabled == null) {
            CarlosProperties.getInstance().remove("rma_enabled");
        } else {
            CarlosProperties.getInstance().setProperty("rma_enabled", previousRmaEnabled);
        }
    }

    @Test
    void shouldSuggestLowestUnusedNumberAndFilterInactiveLookups_whenAssemblingForm() {
        ProviderData one = provider("1", "FAKE-One", "Ann");
        ProviderData three = provider("3", "FAKE-Three", "Cam");
        ProviderData alpha = provider("AB1", "FAKE-Alpha", "Dan");
        when(providerDataDao.findAll()).thenReturn(List.of(one, three, alpha));
        when(providerDataDao.findAllBilling("1")).thenReturn(List.of(one));

        LookupListItem active = new LookupListItem();
        active.setActive(true);
        active.setValue("MD");
        active.setLabel("Medical Doctor");
        LookupListItem inactive = new LookupListItem();
        inactive.setActive(false);
        inactive.setValue("OLD");
        inactive.setLabel("Inactive Type");
        LookupList list = new LookupList();
        list.setItems(List.of(active, inactive));
        when(lookupListManager.findLookupListByName(any(), eq("practitionerNoType"))).thenReturn(list);

        ClinicNbr nbr = new ClinicNbr();
        nbr.setNbrValue("1234");
        nbr.setNbrString("FAKE Clinic");
        when(clinicNbrDao.findAll()).thenReturn(new java.util.ArrayList<>(List.of(nbr)));

        BillCenter center = new BillCenter();
        center.setBillCenterCode("FC");
        center.setBillCenterDesc("FAKE Center");
        when(billCenterDao.findAll()).thenReturn(List.of(center));

        MockHttpSession session = new MockHttpSession();
        ProviderAddFormViewModel model = assembler.assemble(new LoggedInInfo(), session);

        assertThat(model.submissionParamName()).isEqualTo(FormSubmissionGuard.PARAMETER);
        assertThat(model.submissionToken()).isNotBlank();
        assertThat(model.suggestedProviderNo()).isEqualTo("2");
        assertThat(model.supervisors()).extracting(ProviderAddFormViewModel.SupervisorOption::displayName)
                .containsExactly("FAKE-One, Ann");
        assertThat(model.practitionerNoTypes()).extracting(ProviderAddFormViewModel.SelectOption::code)
                .containsExactly("MD");
        assertThat(model.clinicNbrs()).extracting(ProviderAddFormViewModel.SelectOption::label)
                .containsExactly("1234 | FAKE Clinic");
        assertThat(model.billCenters()).extracting(ProviderAddFormViewModel.BillCenterOption::code)
                .containsExactly("FC");
        assertThat(model.genders()).isNotEmpty();
    }

    private static ProviderData provider(String id, String lastName, String firstName) {
        ProviderData data = new ProviderData();
        data.set(id);
        data.setLastName(lastName);
        data.setFirstName(firstName);
        return data;
    }
}
