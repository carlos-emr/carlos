/**
 * Copyright (c) 2026 CARLOS Contributors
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 *
 * CARLOS EMR
 */
package io.github.carlos_emr.carlos.provider.web;

import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The general preferences page can also change the provider's password, and checked the
 * password policy only in the browser. A direct POST with the right current password stored any
 * new password. The save now applies the configured policy first and stores nothing on refusal.
 *
 * @since 2026-11-12
 */
@Tag("unit")
@Tag("security")
@DisplayName("General preferences password change policy")
class UserPreferenceControllerPasswordPolicyUnitTest extends CarlosUnitTestBase {

    // Synthetic candidates, never real credentials.
    private static final String CURRENT = new String(new char[] {'F', 'A', 'K', 'E', '-', 'o', 'l', 'd', '1'});
    private static final String COMPLIANT = new String(new char[] {'F', 'a', 'k', 'e', '-', 'P', 'w', '1', 'x'});
    private static final String TOO_SHORT = new String(new char[] {'a', 'b', '1'});
    private static final String TWO_GROUPS = new String(new char[] {'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', '1'});

    private final SecurityManager securityManager = mock(SecurityManager.class);
    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);
    private final io.github.carlos_emr.carlos.security.AccountAccessRevocationService revocationService =
            mock(io.github.carlos_emr.carlos.security.AccountAccessRevocationService.class);
    private final Security stored = new Security();
    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, mock(SecurityInfoManager.class));
        registerMock(ProviderManager2.class, mock(ProviderManager2.class));
        registerMock(SecurityManager.class, securityManager);
        registerMock(SecurityDao.class, securityDao);
        registerMock(UserPropertyDAO.class, userPropertyDao);
        registerMock(PlatformTransactionManager.class,
                new RecordingTransactionManager());
        registerMock(io.github.carlos_emr.carlos.security.AccountAccessRevocationService.class, revocationService);

        registerMock(io.github.carlos_emr.carlos.security.SelfServiceCredentialService.class,
                new io.github.carlos_emr.carlos.security.SelfServiceCredentialService(
                        securityDao, securityManager, revocationService));
        stored.setId(202);
        stored.setProviderNo("999998");
        stored.setPassword("{bcrypt}FAKE-stored-hash");
        when(securityDao.findForUpdate(Integer.valueOf(202))).thenReturn(stored);
        when(securityManager.matchesPassword(CURRENT, "{bcrypt}FAKE-stored-hash")).thenReturn(true);
        when(securityManager.encodePassword(any())).thenReturn("{bcrypt}FAKE-new-hash");
        when(userPropertyDao.getDemographicProperties("999998")).thenReturn(List.of());

        request = new MockHttpServletRequest("POST", "/provider/UserPreference");
        request.addPreferredLocale(Locale.ENGLISH);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(user.getLoggedInSecurity()).thenReturn(stored);
        when(revocationService.updateOwnCredentials(user, stored, "{bcrypt}FAKE-new-hash", null, request))
                .thenReturn(true);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("current_password", CURRENT);
        request.setParameter("pref.colour", "blue");
        response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        servletActionContextMock.close();
    }

    @Test
    @DisplayName("should store a new password that meets the policy and revoke sibling access")
    void shouldStorePassword_whenNewPasswordMeetsPolicy() {
        request.setParameter("new_password", COMPLIANT);

        assertThat(save()).isEqualTo("form");

        assertThat(response.getStatus()).isEqualTo(200);
        verify(securityDao).findForUpdate(Integer.valueOf(202));
        verify(securityDao, never()).getByProviderNo("999998");
        verify(revocationService).updateOwnCredentials(any(LoggedInInfo.class),
                ArgumentMatchers.eq(stored), ArgumentMatchers.eq("{bcrypt}FAKE-new-hash"),
                ArgumentMatchers.isNull(), ArgumentMatchers.eq(request));
        verify(userPropertyDao).saveProp(any(UserProperty.class));
        assertThat(request.getAttribute("preferenceValidationError")).isNull();
    }

    @Test
    void shouldRejectPreferenceChanges_whenGrantDeletionAbortsTheCredentialTransaction() {
        request.setParameter("new_password", COMPLIANT);
        when(revocationService.updateOwnCredentials(any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("FAKE-grant-deletion-failure"));

        assertThat(save()).isEqualTo("form");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(stored.getPassword()).isEqualTo("{bcrypt}FAKE-stored-hash");
        verify(userPropertyDao, never()).saveProp(any(UserProperty.class));
    }

    @Test
    void shouldRefuseTheChange_whenTheSignedInLoginIsMissingOrBelongsToAnotherProvider() {
        request.setParameter("new_password", COMPLIANT);
        var signedIn = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(signedIn.getLoggedInSecurity()).thenReturn(null);
        assertRefusedPasswordChange();

        when(signedIn.getLoggedInSecurity()).thenReturn(stored);
        when(securityDao.findForUpdate(Integer.valueOf(202))).thenReturn(null);
        assertRefusedPasswordChange();

        var rebound = new Security();
        rebound.setProviderNo("222");
        when(securityDao.findForUpdate(Integer.valueOf(202))).thenReturn(rebound);
        assertRefusedPasswordChange();
    }

    @Test
    void shouldRefuseTheChange_whenPasswordVerificationOrTheLockedSnapshotFails() {
        request.setParameter("new_password", COMPLIANT);
        when(securityManager.matchesPassword(CURRENT, "{bcrypt}FAKE-stored-hash")).thenReturn(false);
        assertRefusedPasswordChange();
        when(securityManager.matchesPassword(CURRENT, "{bcrypt}FAKE-stored-hash")).thenReturn(true);
        when(revocationService.updateOwnCredentials(any(), any(), any(), any(), any())).thenReturn(false);
        assertRefusedPasswordChange();

        verify(userPropertyDao, never()).saveProp(any(UserProperty.class));
    }

    private void assertRefusedPasswordChange() {
        assertThat(save()).isEqualTo("form");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("preferenceValidationError")).isNotNull();
    }

    @Test
    @DisplayName("should store nothing when the new password is shorter than the minimum")
    void shouldStoreNothing_whenNewPasswordIsTooShort() {
        request.setParameter("new_password", TOO_SHORT);

        assertThat(save()).isEqualTo("form");

        assertRefused("Password is too short, minimum length is 8 symbols.");
    }

    @Test
    @DisplayName("should store nothing when the new password uses too few character groups")
    void shouldStoreNothing_whenNewPasswordUsesTooFewGroups() {
        request.setParameter("new_password", TWO_GROUPS);

        assertThat(save()).isEqualTo("form");

        assertRefused("Password must contain at least 3"
                + " of the following: capital chars, lower chars, digits, special chars.");
    }

    @Test
    @DisplayName("should keep the submitted preferences on the form when the password is refused")
    void shouldKeepSubmittedPreferences_whenPasswordIsRefused() {
        request.setParameter("new_password", TOO_SHORT);

        save();

        assertThat(request.getAttribute("prefs")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("pref.colour", "blue");
    }

    @Test
    @DisplayName("should leave preferences-only saves alone")
    void shouldSavePreferences_whenNoPasswordIsSubmitted() {
        assertThat(save()).isEqualTo("form");

        assertThat(response.getStatus()).isEqualTo(200);
        verify(userPropertyDao).saveProp(any(UserProperty.class));
        verify(securityDao, never()).merge(any(Security.class));
    }

    @Test
    void shouldKeepExplicitlyClearedInheritedFaxOnReload() {
        var context = mock(jakarta.servlet.ServletContext.class);
        servletActionContextMock.when(CurrentRequest::getServletContext).thenReturn(context);
        when(context.getResourceAsStream("/WEB-INF/classes/pref.defaults"))
                .thenAnswer(invocation -> UserPreferenceController.class.getResourceAsStream("/pref.defaults"));
        request.removeParameter("pref.colour");
        newController(UserPreferenceController.class).form();
        String inherited = (String) ((java.util.Map<?, ?>) request.getAttribute("prefs")).get("pref.fax");
        assertThat(inherited).isNotBlank();

        request.setParameter("pref.fax", inherited);
        assertThat(newController(UserPreferenceController.class).saveGeneral()).isEqualTo("form");
        verify(userPropertyDao, never()).saveProp(any(UserProperty.class));

        request.setParameter("pref.fax", "");
        assertThat(newController(UserPreferenceController.class).saveGeneral()).isEqualTo("form");
        var saved = ArgumentCaptor.forClass(UserProperty.class);
        verify(userPropertyDao).saveProp(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(saved.getValue().getName()).isEqualTo("pref.fax");
        assertThat(saved.getValue().getValue()).isEmpty();

        when(userPropertyDao.getDemographicProperties("999998")).thenReturn(List.of(saved.getValue()));
        request.removeParameter("pref.fax");
        newController(UserPreferenceController.class).form();
        assertThat(request.getAttribute("prefs")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("pref.fax", "");
    }

    private String save() {
        UserPreferenceController action = spy(newController(UserPreferenceController.class));
        doNothing().when(action).init();
        return action.saveGeneral();
    }

    private void assertRefused(String message) {
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("preferenceValidationError")).isEqualTo(message);
        assertThat(stored.getPassword()).isEqualTo("{bcrypt}FAKE-stored-hash");
        verify(securityManager, never()).encodePassword(any());
        verify(securityDao, never()).merge(any(Security.class));
        verify(userPropertyDao, never()).saveProp(any(UserProperty.class));
    }

    @Test
    void shouldRefuseAndSaveNothing_whenAChangedValueIsNotANumber() {
        request.setParameter("pref.fax", "604-555-0123 (mom)");
        request.setParameter("new_password", COMPLIANT);
        assertThat(save()).isEqualTo("form");
        assertThat(request.getAttribute("phoneFormErrors")).isNotNull();
        assertThat(request.getParameter("pref.colour")).isEqualTo("blue");
        Mockito.verifyNoInteractions(securityManager, securityDao);
        verify(userPropertyDao, never()).saveProp(any(UserProperty.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 x22"})
    void shouldSaveTheStoredForm_forEachUsualStyle(String number) throws Exception {

        request.setParameter("pref.fax", number);
        save();
        ArgumentCaptor<UserProperty> rows = ArgumentCaptor.forClass(UserProperty.class);
        Mockito.verify(userPropertyDao, Mockito.atLeastOnce()).saveProp(rows.capture());
        assertThat(rows.getAllValues()).filteredOn(row -> "pref.fax".equals(row.getName())).singleElement()
                .satisfies(row -> assertThat(row.valueAsNumber().stored())
                        .isEqualTo("+16045550123" + (number.endsWith("22") ? ";ext=22" : "")));
    }

    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() {

        UserProperty old = new UserProperty();
        old.setName("pref.fax");
        old.setValue("old desk");
        Mockito.when(userPropertyDao.getProp(ArgumentMatchers.anyString(),
                ArgumentMatchers.eq("pref.fax"))).thenReturn(old);
        request.setParameter("pref.fax", "old desk");
        save();
        Mockito.verify(userPropertyDao, Mockito.never()).saveProp(old);
        assertThat(old.getValue()).isEqualTo("old desk");
    }


    @Test
    void shouldValidateThePhysicalFaxProperty_whenTheDatabaseResolvesASpellingVariant() {
        UserProperty row = new UserProperty();
        row.setName("pref.fax");
        row.setValue("6045550123");
        when(userPropertyDao.getProp("999998", "pref.FAX")).thenReturn(row);
        when(userPropertyDao.getProp("999998", "pref.fax")).thenReturn(row);
        request.setParameter("pref.FAX", "604-555-0124 (mom)");
        request.setParameter("new_password", COMPLIANT);
        assertThat(save()).isEqualTo("form");
        verify(userPropertyDao, never()).saveProp(any(UserProperty.class));
        Mockito.verifyNoInteractions(securityManager, securityDao);
    }
}
