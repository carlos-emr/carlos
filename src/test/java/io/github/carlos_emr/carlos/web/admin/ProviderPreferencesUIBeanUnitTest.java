/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.web.admin;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for the billing preference session fallback (issue #5529), and for the
 * preferences only the full Preferences form may write (issue #6911).
 */
@DisplayName("Provider preferences save")
class ProviderPreferencesUIBeanUnitTest extends CarlosUnitTestBase {

    private static final String BILLING_PREFERENCE = "caisiBillingPreferenceNotDelete";
    private MockHttpServletRequest request;
    private ProviderPreference preference;
    private ProviderPreferenceDao preferenceDao;
    private EFormDao eFormDao;
    private URLClassLoader beanLoader;
    private Class<?> beanClass;

    @BeforeEach
    void setUp() throws Exception {
        preferenceDao = createAndRegisterMock(ProviderPreferenceDao.class);
        eFormDao = createAndRegisterMock(EFormDao.class);
        createAndRegisterMock(EncounterFormDao.class);
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);

        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(loggedInInfo, "_pref", "w", null)).thenReturn(true);
        request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        preference = new ProviderPreference();
        preference.setProviderNo("999998");
        preference.setDefaultDoNotDeleteBilling(7);
        when(preferenceDao.find("999998")).thenReturn(preference);

        // The bean caches DAOs in static final fields. Isolate only this class so
        // its mocks neither depend on nor leak into other tests in the same fork.
        String beanName = ProviderPreferencesUIBean.class.getName();
        beanLoader = new URLClassLoader(new URL[] {
                ProviderPreferencesUIBean.class.getProtectionDomain().getCodeSource().getLocation()
        }, getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(beanName)) {
                    return super.loadClass(name, resolve);
                }
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    loaded = findClass(name);
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        };
        beanClass = Class.forName(beanName, true, beanLoader);
    }

    @org.junit.jupiter.api.Test
    void shouldAllowOnlyWebAndLocalDestinations_forAppointmentQuickLinks() throws Exception {
        var check = beanClass.getMethod("allowedQuickLink", String.class);
        for (String url : java.util.List.of("https://example.invalid/test?x=2", "http://localhost:8080/",
                "/provider/new", "../forms", "${contextPath}/patient?id=${demographicId}")) {
            assertThat(check.invoke(null, url)).as(url).isEqualTo(true);
        }
        for (String url : java.util.List.of("", "  ", "//example.invalid", "\\\\server", "file:/tmp/report",
                "data:text/plain,x", "javascript:void(0)", "https://user@example.invalid", "http:/missing",
                "http://example.invalid/\n", "https://example.invalid:70000")) {
            assertThat(check.invoke(null, url)).as(url).isEqualTo(false);
        }
    }

    @org.junit.jupiter.api.Test
    void shouldRejectAnInvalidQuickLinkBeforePersistence() throws Exception {
        var add = beanClass.getMethod("addQuickLink", String.class, String.class, String.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> add.invoke(null, "999998", "Link", "data:,text"))
                .hasCauseInstanceOf(IllegalArgumentException.class);
        org.mockito.Mockito.verifyNoInteractions(preferenceDao);
        add.invoke(null, "999998", "Link", "https://example.invalid/");
        verify(preferenceDao).merge(preference);
    }

    @org.junit.jupiter.api.Test
    void shouldRequireHttps_whenAddingAnExternalQuickLinkWithHealthData() throws Exception {
        var add = beanClass.getMethod("addQuickLink", String.class, String.class, String.class);
        String address = "://example.invalid/?hin=${demographicHin}";

        assertThatThrownBy(() -> add.invoke(null, "999998", "FAKE link", "http" + address))
                .hasCauseInstanceOf(IllegalArgumentException.class);
        org.mockito.Mockito.verifyNoInteractions(preferenceDao);

        add.invoke(null, "999998", "FAKE link", "https" + address);

        assertThat(preference.getAppointmentScreenQuickLinks()).extracting(ProviderPreference.QuickLink::getUrl)
                .containsExactly("https" + address);
        verify(preferenceDao).merge(preference);
    }

    @org.junit.jupiter.api.Test
    void shouldSaveOtherPreferences_whenAStoredQuickLinkRequiresHttps() throws Exception {
        var stored = new ProviderPreference.QuickLink("FAKE link", "http://example.invalid/?ver=${demographicVer}");
        preference.getAppointmentScreenQuickLinks().add(stored);
        request.setParameter(io.github.carlos_emr.carlos.provider.web.ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter("mygroup_no", "Group B");

        savePreferences();

        assertThat(preference.getMyGroupNo()).isEqualTo("Group B");
        assertThat(preference.getAppointmentScreenQuickLinks()).containsExactly(stored);
        verify(preferenceDao).merge(preference);
    }

    @org.junit.jupiter.api.Test
    void shouldStoreAQuickLinkWholeOrNotAtAll_byItsColumnLimits() throws Exception {
        var add = beanClass.getMethod("addQuickLink", String.class, String.class, String.class);
        String longest = "https://example.invalid/" + "a".repeat(231);
        for (String[] link : new String[][] {{"n".repeat(65), longest}, {"n".repeat(64), longest + "a"}}) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> add.invoke(null, "999998", link[0], link[1]))
                    .hasCauseInstanceOf(IllegalArgumentException.class);
        }
        org.mockito.Mockito.verifyNoInteractions(preferenceDao);

        add.invoke(null, "999998", "n".repeat(64), longest);

        assertThat(preference.getAppointmentScreenQuickLinks()).singleElement()
                .satisfies(link -> assertThat(link.getUrl()).hasSize(255).isEqualTo(longest));
    }

    @AfterEach
    void closeBeanLoader() throws Exception {
        if (beanLoader != null) {
            beanLoader.close();
        }
    }

    static Stream<Arguments> sessionValues() {
        return Stream.of(
                Arguments.of(null, 0, false),
                Arguments.of("", 0, false),
                Arguments.of(" \t ", 0, false),
                Arguments.of(Integer.valueOf(0), 0, false),
                Arguments.of(Integer.valueOf(1), 1, false),
                Arguments.of(" 1 ", 1, false),
                Arguments.of("null", 0, true),
                Arguments.of("invalid", 0, true),
                Arguments.of("2147483648", 0, true));
    }

    @ParameterizedTest
    @MethodSource("sessionValues")
    void shouldSaveBillingDefaultAndWarnOnlyForMalformedSessionValues(
            Object sessionValue, int expected, boolean shouldWarn) throws Exception {
        request.getSession().setAttribute(BILLING_PREFERENCE, sessionValue);

        try (LogCapture logs = LogCapture.forLogger(beanClass)) {
            assertThat(savePreferences()).isSameAs(preference);
            assertThat(preference.getDefaultDoNotDeleteBilling()).isEqualTo(expected);
            if (shouldWarn) {
                assertThat(logs.events()).singleElement().satisfies(event -> {
                    assertThat(event.getLevel()).isEqualTo(org.apache.logging.log4j.Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("Invalid caisiBillingPreferenceNotDelete value from session");
                    assertThat(event.getThrown()).isInstanceOf(NumberFormatException.class);
                });
            } else {
                assertThat(logs.events()).isEmpty();
            }
        }
        verify(preferenceDao).merge(preference);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "invalid"})
    void shouldPreferSubmittedBillingValueOverSessionValue(String sessionValue) throws Exception {
        request.getSession().setAttribute(BILLING_PREFERENCE, sessionValue);
        request.setParameter(BILLING_PREFERENCE, " 1 ");

        try (LogCapture logs = LogCapture.forLogger(beanClass)) {
            savePreferences();
            assertThat(preference.getDefaultDoNotDeleteBilling()).isEqualTo(1);
            assertThat(logs.events()).isEmpty();
        }
        verify(preferenceDao).merge(preference);
    }

    /**
     * The schedule's group, site and provider switches post without the full form's marker (issue
     * #6911): the appointment-screen shortcuts and the Rx QR code are not touched, and the group
     * they change is saved.
     */
    @org.junit.jupiter.api.Test
    void shouldKeepShortcutsAndQrCode_whenScheduleSwitchPosts() throws Exception {
        preference.setPrintQrCodeOnPrescriptions(true);
        preference.getAppointmentScreenForms().add("Rourke2020");
        preference.getAppointmentScreenEForms().add(new ProviderPreference.EformLink(7, "Lab Requisition"));
        request.setParameter("mygroup_no", "Group B");
        request.setParameter("site", "Main");

        savePreferences();

        assertThat(preference.getMyGroupNo()).isEqualTo("Group B");
        assertThat(preference.isPrintQrCodeOnPrescriptions()).isTrue();
        assertThat(preference.getAppointmentScreenForms()).containsExactly("Rourke2020");
        assertThat(preference.getAppointmentScreenEForms())
                .extracting(ProviderPreference.EformLink::getAppointmentScreenEForm).containsExactly(7);
        verify(preferenceDao).merge(preference);
    }

    /** The full form still clears an unticked box and an emptied list, as before. */
    @org.junit.jupiter.api.Test
    void shouldClearShortcutsAndQrCode_whenFullFormPostsThemEmpty() throws Exception {
        preference.setPrintQrCodeOnPrescriptions(true);
        preference.getAppointmentScreenForms().add("Rourke2020");
        preference.getAppointmentScreenEForms().add(new ProviderPreference.EformLink(7, "Lab Requisition"));
        request.setParameter(io.github.carlos_emr.carlos.provider.web.ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter("encounterFormName", "BCAR2020");

        savePreferences();

        assertThat(preference.isPrintQrCodeOnPrescriptions()).isFalse();
        assertThat(preference.getAppointmentScreenForms()).containsExactly("BCAR2020");
        assertThat(preference.getAppointmentScreenEForms()).isEmpty();
        verify(preferenceDao).merge(preference);
    }

    /**
     * The full form shows the stored diagnostic code and group, so an emptied box asks to forget them. They become
     * NULL, not blank: the day sheet falls back to its default schedule only for a group that is not there.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void shouldForgetDxCodeAndGroup_whenFullFormPostsThemEmpty(String emptied) throws Exception {
        preference.setDefaultDxCode("250");
        preference.setMyGroupNo("Group A");
        request.setParameter(io.github.carlos_emr.carlos.provider.web.ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter("dxCode", emptied);
        request.setParameter("mygroup_no", emptied);

        savePreferences();

        assertThat(preference.getDefaultDxCode()).isNull();
        assertThat(preference.getMyGroupNo()).isNull();
        verify(preferenceDao).merge(preference);
    }

    /** A post that is not the full form, or a form without the two boxes, does not ask to forget anything. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepDxCodeAndGroup_whenNotEmptiedOnTheFullForm(boolean fullForm) throws Exception {
        preference.setDefaultDxCode("250");
        preference.setMyGroupNo("Group A");
        if (fullForm) {
            request.setParameter(
                    io.github.carlos_emr.carlos.provider.web.ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        } else {
            request.setParameter("dxCode", "");
            request.setParameter("mygroup_no", "");
        }

        savePreferences();

        assertThat(preference.getDefaultDxCode()).isEqualTo("250");
        assertThat(preference.getMyGroupNo()).isEqualTo("Group A");
    }

    /** Codes of the BC table: 05320 cut to the four characters that the column holds is another disease. */
    @org.junit.jupiter.api.Test
    void shouldRefuseDxCode_whenTheColumnCannotHoldIt() throws Exception {
        preference.setDefaultDxCode("250");
        request.addHeader("Accept-Language", "en");
        request.setParameter("dxCode", "05320");

        assertThatThrownBy(this::savePreferences).cause().isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("The default diagnostic code can have at most 4 characters");

        assertThat(preference.getDefaultDxCode()).isEqualTo("250");
        verify(preferenceDao, never()).merge(any());

        request.setParameter("dxCode", " 0532 ");
        savePreferences();

        assertThat(preference.getDefaultDxCode()).isEqualTo("0532");
        verify(preferenceDao).merge(preference);
    }

    /**
     * The full form saves the ticked appointment-screen eForms by id with their current names, skipping an id that
     * no longer names an eForm or is not a number rather than failing the save.
     */
    @org.junit.jupiter.api.Test
    void shouldSaveOnlyEFormsThatExist_whenFullFormPostsEFormIds() throws Exception {
        io.github.carlos_emr.carlos.commn.model.EForm labRequisition = new io.github.carlos_emr.carlos.commn.model.EForm();
        labRequisition.setFormName("Lab Requisition");
        when(eFormDao.find((Object) Integer.valueOf(7))).thenReturn(labRequisition);
        preference.getAppointmentScreenEForms().add(new ProviderPreference.EformLink(3, "Removed by this save"));
        request.setParameter(io.github.carlos_emr.carlos.provider.web.ProviderPropertyAction.FULL_FORM_PARAMETER, "1");
        request.setParameter("eformId", "7", "8", "not-a-number");

        try (LogCapture capture = LogCapture.forLogger(beanClass)) {
            savePreferences();

            assertThat(capture.messages()).anySatisfy(message -> assertThat(message).contains("EForm not found"))
                    .anySatisfy(message -> assertThat(message).contains("Invalid eForm ID value"));
        }

        assertThat(preference.getAppointmentScreenEForms())
                .extracting(ProviderPreference.EformLink::getAppointmentScreenEForm, ProviderPreference.EformLink::geteFormName)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(7, "Lab Requisition"));
        verify(preferenceDao).merge(preference);
    }

    private ProviderPreference savePreferences() throws Exception {
        return (ProviderPreference) beanClass
                .getMethod("updateOrCreateProviderPreferences", HttpServletRequest.class)
                .invoke(null, request);
    }
}
