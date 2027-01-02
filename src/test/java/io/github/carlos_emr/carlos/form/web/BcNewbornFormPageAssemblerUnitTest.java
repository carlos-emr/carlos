/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.web;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BcNewbornFormPageAssembler} and {@link BcNewbornPageViewModel}.
 */
@Tag("unit")
@Tag("form")
@DisplayName("BC Newborn 2003 and 2008 form page assembler")
class BcNewbornFormPageAssemblerUnitTest {

    private static final String DEFAULT_RESOURCE = "http://resource.oscarmcmaster.org/oscarResource/";
    private static final int FAKE_PATIENT = 1001;
    private static final String FAKE_PROVIDER = "999998";

    private final PropertyDao propertyDao = mock(PropertyDao.class);

    private static LoggedInInfo signedInUser() {
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(new Provider(FAKE_PROVIDER));
        return info;
    }

    private static FormPageRequest requestFor(String view, int formId, boolean viewOnly, String contextPath,
            Map<String, String> params) {
        return new FormPageRequest(signedInUser(), view, FAKE_PATIENT, formId, viewOnly, contextPath,
                Locale.ENGLISH, params, null, "doctor");
    }

    private BcNewbornFormPageAssembler assemblerReturning(Properties props, String hospital) {
        return new BcNewbornFormPageAssembler(propertyDao) {
            @Override
            Properties loadFormRecord(LoggedInInfo user, String formClass, int demographicNo, int formId) {
                return props;
            }

            @Override
            String readBcarHospital() {
                return hospital;
            }
        };
    }

    private BcNewbornFormPageAssembler assemblerThrowing(SQLException failure) {
        return new BcNewbornFormPageAssembler(propertyDao) {
            @Override
            Properties loadFormRecord(LoggedInInfo user, String formClass, int demographicNo, int formId)
                    throws SQLException {
                throw failure;
            }

            @Override
            String readBcarHospital() {
                return null;
            }
        };
    }

    @Test
    void shouldReturnEmpty_forUnrelatedViewOrNullRequest() {
        BcNewbornFormPageAssembler assembler = assemblerReturning(new Properties(), null);

        assertThat(assembler.resolve(null)).isEmpty();
        assertThat(assembler.resolve(requestFor("formbcarpg1", 0, false, "/carlos", Map.of()))).isEmpty();
        verifyNoInteractions(propertyDao);
    }

    @ParameterizedTest
    @CsvSource({
            "formbcnewborn,     BCNewBorn,     form/formbcnewbornpg1,     formbcnewbornpg1.jsp",
            "formBCNewBorn2008, BCNewBorn2008, form/formBCNewBorn2008pg1, formBCNewBorn2008pg1.jsp"
    })
    void shouldResolvePageOne_whenFormIdIsZero(String dispatcher, String formClass, String expectedView,
            String expectedLink) {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", "pg3");
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        FormPageResolution resolution = assemblerReturning(props, null)
                .resolve(requestFor(dispatcher, 0, false, "/carlos", Map.of()))
                .orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo(expectedView);
        BcNewbornPageViewModel model = (BcNewbornPageViewModel) resolution.pageModel();
        assertThat(model.formClass()).isEqualTo(formClass);
        assertThat(model.link()).isEqualTo(expectedLink);
        assertThat(model.resource()).isEqualTo(DEFAULT_RESOURCE);
        assertThat(model.projectHome()).isEqualTo("carlos");
    }

    @ParameterizedTest
    @CsvSource({
            "formbcnewborn,     pg1, form/formbcnewbornpg1",
            "formbcnewborn,     pg2, form/formbcnewbornpg2",
            "formbcnewborn,     pg3, form/formbcnewbornpg3",
            "formBCNewBorn2008, pg1, form/formBCNewBorn2008pg1",
            "formBCNewBorn2008, pg2, form/formBCNewBorn2008pg2",
            "formBCNewBorn2008, pg3, form/formBCNewBorn2008pg3"
    })
    void shouldResolveLastVisitedPage_whenFormIdIsPositive(String dispatcher, String lastVisited, String expectedView) {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", lastVisited);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        FormPageResolution resolution = assemblerReturning(props, null)
                .resolve(requestFor(dispatcher, 7, false, "/carlos", Map.of("historyet", "fake-history")))
                .orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo(expectedView);
        BcNewbornPageViewModel model = (BcNewbornPageViewModel) resolution.pageModel();
        assertThat(model.historyet()).isEqualTo("fake-history");
        assertThat(model.formId()).isEqualTo(7);
        assertThat(model.providerNo()).isEqualTo(FAKE_PROVIDER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "pg0", "pg4", "pg1/../admin", "formbcnewbornpg2"})
    void shouldFallbackToPageOne_whenLastVisitedIsInvalid(String invalidLastVisited) {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", invalidLastVisited);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        FormPageResolution resolution2003 = assemblerReturning(props, null)
                .resolve(requestFor("formbcnewborn", 5, false, "/carlos", Map.of()))
                .orElseThrow();
        FormPageResolution resolution2008 = assemblerReturning(props, null)
                .resolve(requestFor("formBCNewBorn2008", 5, false, "/carlos", Map.of()))
                .orElseThrow();

        assertThat(resolution2003.resolvedView()).isEqualTo("form/formbcnewbornpg1");
        assertThat(resolution2008.resolvedView()).isEqualTo("form/formBCNewBorn2008pg1");
    }

    @ParameterizedTest
    @CsvSource({
            "formbcnewbornpg1,     BCNewBorn",
            "formbcnewbornpg2,     BCNewBorn",
            "formbcnewbornpg3,     BCNewBorn",
            "formBCNewBorn2008pg1, BCNewBorn2008",
            "formBCNewBorn2008pg2, BCNewBorn2008",
            "formBCNewBorn2008pg3, BCNewBorn2008"
    })
    void shouldAssembleDirectPageModel_withoutRedirectingView(String view, String expectedClass) {
        Property resourceProperty = new Property();
        resourceProperty.setName("resource");
        resourceProperty.setValue("  https://example.invalid/resources/  ");
        when(propertyDao.findByName("resource")).thenReturn(List.of(resourceProperty));

        Properties props = new Properties();
        props.setProperty("pg1_delRomVoidY", "checked='checked'");
        props.setProperty("c_riskFactor", "FAKE note");

        FormPageResolution resolution = assemblerReturning(props, "FAKE Hospital")
                .resolve(requestFor(view, 9, true, "", Map.of()))
                .orElseThrow();

        assertThat(resolution.resolvedView()).isNull();
        BcNewbornPageViewModel model = (BcNewbornPageViewModel) resolution.pageModel();
        assertThat(model.formClass()).isEqualTo(expectedClass);
        assertThat(model.link()).isEqualTo(view + ".jsp");
        assertThat(model.pageKey()).isEqualTo(view);
        assertThat(model.viewOnly()).isTrue();
        assertThat(model.projectHome()).isEmpty();
        assertThat(model.resource()).isEqualTo("https://example.invalid/resources/");
        assertThat(model.bcarHospital()).isEqualTo("FAKE Hospital");
        assertThat(model.checked("pg1_delRomVoidY")).isEqualTo("checked");
        assertThat(model.checked("c_riskFactor")).isEmpty();
        assertThat(model.checked("missing")).isEmpty();
    }

    @Test
    void shouldDetectSyncRequired_whenCurrentDemographicDiffersFromSnapshot() {
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        Properties matching = new Properties();
        matching.setProperty("c_surname_cur", "FAKE-NAME");
        matching.setProperty("c_surname", "FAKE-NAME");
        matching.setProperty("c_givenName_cur", "FAKE-GIVEN");
        matching.setProperty("c_givenName", "FAKE-GIVEN");
        matching.setProperty("c_address_cur", "123 FAKE ST");
        matching.setProperty("c_address", "123 FAKE ST");
        matching.setProperty("c_city_cur", "FAKE-CITY");
        matching.setProperty("c_city", "FAKE-CITY");
        matching.setProperty("c_province_cur", "BC");
        matching.setProperty("c_province", "BC");
        matching.setProperty("c_postal_cur", "V0V 0V0");
        matching.setProperty("c_postal", "V0V 0V0");
        matching.setProperty("c_phone_cur", " 604-555-0100 ");
        matching.setProperty("c_phone", "604-555-0100");

        BcNewbornPageViewModel matchedModel = (BcNewbornPageViewModel) assemblerReturning(matching, null)
                .resolve(requestFor("formbcnewbornpg2", 3, false, "/carlos", Map.of()))
                .orElseThrow().pageModel();
        assertThat(matchedModel.syncRequired()).isFalse();

        Properties changed = (Properties) matching.clone();
        changed.setProperty("c_surname_cur", "FAKE-UPDATED");
        BcNewbornPageViewModel changedModel = (BcNewbornPageViewModel) assemblerReturning(changed, null)
                .resolve(requestFor("formbcnewbornpg2", 3, false, "/carlos", Map.of()))
                .orElseThrow().pageModel();
        assertThat(changedModel.syncRequired()).isTrue();
        assertThat(changedModel.settings().syncData().c_surname()).isEqualTo("FAKE-UPDATED");
        assertThat(changedModel.settings().pageKey()).isEqualTo("formbcnewbornpg2");

        Properties blankCur = (Properties) matching.clone();
        blankCur.setProperty("c_surname_cur", "");
        BcNewbornPageViewModel blankModel = (BcNewbornPageViewModel) assemblerReturning(blankCur, null)
                .resolve(requestFor("formbcnewbornpg2", 3, false, "/carlos", Map.of()))
                .orElseThrow().pageModel();
        assertThat(blankModel.syncRequired()).isFalse();
    }

    @Test
    void shouldFallbackSection8DateAndSignature_on2008PageOneWhenUppercaseKeysAbsent() {
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        Properties legacyKeys = new Properties();
        legacyKeys.setProperty("Section8Date", "01/02/2026");
        legacyKeys.setProperty("Section8Signature", "FAKE-MD");

        BcNewbornPageViewModel fallbackModel = (BcNewbornPageViewModel) assemblerReturning(legacyKeys, null)
                .resolve(requestFor("formBCNewBorn2008pg1", 4, false, "/carlos", Map.of()))
                .orElseThrow().pageModel();
        assertThat(fallbackModel.values().get("Section8DATE")).isEqualTo("01/02/2026");
        assertThat(fallbackModel.values().get("Section8SIGNATURE")).isEqualTo("FAKE-MD");

        Properties explicitKeys = new Properties();
        explicitKeys.setProperty("Section8DATE", "");
        explicitKeys.setProperty("Section8Date", "01/02/2026");
        explicitKeys.setProperty("Section8SIGNATURE", "EXPLICIT-MD");
        explicitKeys.setProperty("Section8Signature", "LEGACY-MD");

        BcNewbornPageViewModel explicitModel = (BcNewbornPageViewModel) assemblerReturning(explicitKeys, null)
                .resolve(requestFor("formBCNewBorn2008pg1", 4, false, "/carlos", Map.of()))
                .orElseThrow().pageModel();
        assertThat(explicitModel.values().get("Section8DATE")).isEmpty();
        assertThat(explicitModel.values().get("Section8SIGNATURE")).isEqualTo("EXPLICIT-MD");
    }

    @Test
    void shouldWrapSqlException_withoutPatientIdentifiersInMessage() {
        BcNewbornFormPageAssembler assembler = assemblerThrowing(new SQLException("boom"));

        assertThatThrownBy(() -> assembler.resolve(requestFor("formbcnewbornpg1", 7, false, "/carlos", Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to load BCNewBorn record")
                .hasMessageNotContaining(String.valueOf(FAKE_PATIENT));
    }
}
