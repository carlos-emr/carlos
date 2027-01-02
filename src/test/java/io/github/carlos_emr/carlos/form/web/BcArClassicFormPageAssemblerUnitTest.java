/*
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
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BcArClassicFormPageAssembler}.
 *
 * @since 2027-01-02
 */
@Tag("unit")
@Tag("form")
@DisplayName("Classic BC-AR 2003 and provider name popup assembler")
class BcArClassicFormPageAssemblerUnitTest {

    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final PropertyDao propertyDao = mock(PropertyDao.class);
    private final LoggedInInfo user = userWithProvider("999998");

    private BcArClassicFormPageAssembler assembler(Properties record, String hospitalDefault) {
        return new BcArClassicFormPageAssembler(providerDao, propertyDao) {
            @Override
            Properties loadFormRecord(LoggedInInfo loggedInInfo, int demographicNo, int formId) {
                return record;
            }

            @Override
            String readHospitalDefault() {
                return hospitalDefault;
            }
        };
    }

    private static LoggedInInfo userWithProvider(String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        info.setLoggedInProvider(provider);
        return info;
    }

    private FormPageRequest request(String view, int demoNo, int formId, boolean viewOnly, Map<String, String> params) {
        return new FormPageRequest(user, view, demoNo, formId, viewOnly, "/carlos", Locale.ENGLISH, params, null, "doctor");
    }

    @Test
    void shouldReturnEmpty_forUnrelatedView() {
        BcArClassicFormPageAssembler subject = assembler(new Properties(), null);

        assertThat(subject.resolve(request("formannual", 42, 0, false, Map.of()))).isEmpty();
        verifyNoInteractions(providerDao, propertyDao);
    }

    @Test
    void shouldResolveNewDispatcherToPageOne_whenFormIdIsZero() {
        Properties props = new Properties();
        props.setProperty("c_surname", "FAKE-DOE");
        props.setProperty("c_givenName", "FAKE-JANE");
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        FormPageResolution resolution = assembler(props, "FAKE General").resolve(
                request("formbcar", 1001, 0, false, Map.of("provNo", "999998"))).orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbcarpg1");
        BcArClassicPageViewModel model = (BcArClassicPageViewModel) resolution.pageModel();
        assertThat(model.pageKey()).isEqualTo("pg1");
        assertThat(model.formLink()).isEqualTo("formbcarpg1.jsp");
        assertThat(model.projectHome()).isEqualTo("carlos");
        assertThat(model.resourceUrl()).isEqualTo("http://resource.oscarmcmaster.org/oscarResource/ob/riskinfo/");
        assertThat(model.hospitalDefault()).isEqualTo("FAKE General");
        assertThat(model.motherNameDefault()).isEqualTo("FAKE-DOE, FAKE-JANE");
        assertThat(model.values()).containsEntry("c_lastVisited", "pg1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"pg1", "pg2", "pg3"})
    void shouldResolveSavedDispatcherToLastVisitedPage_whenValid(String lastVisited) {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", lastVisited);
        Property customResource = new Property();
        customResource.setName("resource");
        customResource.setValue("https://resources.example.invalid/base/");
        when(propertyDao.findByName("resource")).thenReturn(List.of(customResource));

        FormPageResolution resolution = assembler(props, null).resolve(
                request("formbcar", 1001, 7, false, Map.of("historyet", "hist1"))).orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbcar" + lastVisited);
        BcArClassicPageViewModel model = (BcArClassicPageViewModel) resolution.pageModel();
        assertThat(model.pageKey()).isEqualTo(lastVisited);
        assertThat(model.historyet()).isEqualTo("hist1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "pg4", "pg1/../../admin", "PG2", "pg1 "})
    void shouldFallbackDispatcherToPageOne_whenLastVisitedIsInvalid(String badValue) {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", badValue);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        FormPageResolution resolution = assembler(props, null).resolve(
                request("formbcar", 1001, 7, false, Map.of())).orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbcarpg1");
    }

    @Test
    void shouldDetectSyncNeededAndCheckedBoxes_onPageOne() {
        Properties props = new Properties();
        props.setProperty("c_surname", "FAKE-OLD");
        props.setProperty("c_surname_cur", "FAKE-NEW");
        props.setProperty("c_phone", "555-0100");
        props.setProperty("c_phone_cur", " 555-0100 ");
        props.setProperty("pg1_disVBAC", "checked='checked'");
        props.setProperty("pg1_allergyN", "0");
        props.setProperty("pg1_moName", "");
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        BcArClassicPageViewModel model = (BcArClassicPageViewModel) assembler(props, null)
                .resolve(request("formbcarpg1", 1001, 7, true, Map.of("provNo", "555")))
                .orElseThrow().pageModel();

        assertThat(model.viewOnly()).isTrue();
        assertThat(model.syncNeeded()).isTrue();
        assertThat(model.syncValues()).containsEntry("c_surname", "FAKE-NEW");
        assertThat(model.checked("pg1_disVBAC")).isEqualTo("checked");
        assertThat(model.checked("pg1_allergyN")).isEmpty();
        assertThat(model.motherNameDefault()).isEmpty();
        assertThat(model.provNo()).isEqualTo("999998");
        assertThat(model.provNoParam()).isEqualTo("555");
    }

    @Test
    void shouldCopyLmpAndAgeAndComputeEddStart_onPageTwo() {
        Properties props = new Properties();
        props.setProperty("pg1_lmp", "01/01/2026");
        props.setProperty("pg1_ageAtEDD", "31");
        props.setProperty("c_EDD", "08/10/2026");
        props.setProperty("c_surname_cur", "");
        props.setProperty("c_surname", "FAKE-OLD");
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        BcArClassicPageViewModel model = (BcArClassicPageViewModel) assembler(props, null)
                .resolve(request("formbcarpg2", 1001, 7, false, Map.of()))
                .orElseThrow().pageModel();

        assertThat(model.values()).containsEntry("ar2_lmpDate", "01/01/2026")
                .containsEntry("ar2_age", "31");
        assertThat(model.eddStartDate()).isEqualTo("2026-01-01");
        assertThat(model.syncNeeded()).isFalse();
        assertThat(model.resourceUrl()).isEqualTo("http://resource.oscarmcmaster.org/oscarResource/");
    }

    @Test
    void shouldNotCopyLmpOrAgeAndShouldMatchLegacySyncCheck_onPageThree() {
        Properties props = new Properties();
        props.setProperty("pg1_lmp", "01/01/2026");
        props.setProperty("pg1_ageAtEDD", "31");
        props.setProperty("c_surname_cur", "");
        props.setProperty("c_surname", "FAKE-OLD");
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        BcArClassicPageViewModel model = (BcArClassicPageViewModel) assembler(props, null)
                .resolve(request("formbcarpg3", 1001, 7, false, Map.of()))
                .orElseThrow().pageModel();

        assertThat(model.values()).doesNotContainKey("ar2_lmpDate")
                .doesNotContainKey("ar2_age");
        assertThat(model.syncNeeded()).isTrue();
    }

    @Test
    void shouldAssembleNamePopupWithoutPatientAndSanitizeFieldName() {
        Provider first = new Provider();
        first.setProviderNo("102");
        first.setFirstName("FAKE-ZOE");
        first.setLastName("FAKE-ALPHA");
        Provider second = new Provider();
        second.setProviderNo("101");
        second.setFirstName("FAKE-AMY");
        second.setLastName("FAKE-ZETA");
        when(providerDao.getBillableProvidersInBC()).thenReturn(List.of(first, second));

        BcArNamePopupViewModel model = (BcArNamePopupViewModel) assembler(new Properties(), null)
                .resolve(request("formbcarpg1namepopup", 0, 0, false,
                        Map.of("fieldname", "bad-name!", "orderby", "first_name", "nativeProvider", "1")))
                .orElseThrow().pageModel();

        assertThat(model.fieldName()).isEqualTo("pg1_priCare");
        assertThat(model.orderBy()).isEqualTo("first_name");
        assertThat(model.nativeProvider()).isTrue();
        assertThat(model.providers()).extracting(BcArNamePopupViewModel.ProviderEntry::firstName)
                .containsExactly("FAKE-AMY", "FAKE-ZOE");
        assertThat(model.providers().get(0).fullName()).isEqualTo("FAKE-AMY FAKE-ZETA");
    }

    @Test
    void shouldKeepValidCustomFieldName_onNamePopup() {
        when(providerDao.getBillableProvidersInBC()).thenReturn(List.of());

        BcArNamePopupViewModel model = (BcArNamePopupViewModel) assembler(new Properties(), null)
                .resolve(request("formbcarpg1namepopup", 0, 0, false, Map.of("fieldname", "c_phyMid")))
                .orElseThrow().pageModel();

        assertThat(model.fieldName()).isEqualTo("c_phyMid");
        assertThat(model.providers()).isEmpty();
    }
}
