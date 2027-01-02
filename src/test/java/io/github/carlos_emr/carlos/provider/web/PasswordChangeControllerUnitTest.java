/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.SelfServiceCredentialService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What the form checks in the browser is only a help: a request sent without it must not get a weak password stored. */
@Tag("unit")
@Tag("provider")
@Tag("security")
@DisplayName("A provider changes the password")
class PasswordChangeControllerUnitTest {

    // Synthetic candidates, never real credentials.
    private static final String COMPLIANT = new String(new char[] {'F', 'a', 'k', 'e', '-', 'P', 'w', '1', 'x'});
    private static final String TOO_SHORT = new String(new char[] {'A', 'b', '1', '!'});
    private static final String TWO_GROUPS = new String(new char[] {'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', '1'});

    private static final String FORM = "/provider/ViewProviderChangePassword?errormsg=";
    private static final String STORES = "provider/providerupdatepassword";

    private final ProviderChangePasswordViewModelAssembler assembler = mock(ProviderChangePasswordViewModelAssembler.class);
    private final SelfServiceCredentialService credentials = mock(SelfServiceCredentialService.class);
    private final PasswordChangeController controller = new PasswordChangeController(assembler, credentials);
    private final CarlosProperties properties = mock(CarlosProperties.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private MockedStatic<CarlosProperties> configuration;
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void setUp() {
        // The defaults of an installation: eight characters from three of the four groups, a PIN of four digits.
        when(properties.getProperty(anyString(), anyString())).thenAnswer(asked -> asked.getArgument(1));
        when(properties.getProperty("password_min_length")).thenReturn("8");
        when(properties.getProperty("password_min_groups")).thenReturn("3");
        when(properties.getProperty("password_pin_min_length")).thenReturn("4");
        configuration = mockStatic(CarlosProperties.class);
        configuration.when(CarlosProperties::getInstance).thenReturn(properties);
        audit = mockStatic(LogAction.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(credentials.change(any(), any())).thenReturn(true);
        request.addPreferredLocale(Locale.ENGLISH);
    }

    @AfterEach
    void tearDown() {
        audit.close();
        configuration.close();
    }

    private String update(String newPassword, String newPin) {
        return controller.update(newPassword, newPin, user, request);
    }

    /** What the form will say, read from the address that the browser is sent to. */
    private static String refusal(String address) {
        assertThat(address).contains(FORM);
        return URLDecoder.decode(address.substring(address.indexOf(FORM) + FORM.length()), StandardCharsets.UTF_8);
    }

    @ParameterizedTest
    @CsvSource({"show,r", "update,w", "showRenewalSteps,r"})
    void shouldNeedARightToTheSchedule_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_appointment");
    }

    @Test
    void shouldGoToThePageThatStoresIt_whenThePasswordKeepsTheRules() {
        assertThat(update(COMPLIANT, null)).isEqualTo(STORES);
        verify(credentials).change(user, request);
    }

    @Test
    void shouldReturnToTheForm_whenCredentialVerificationFails() {
        when(credentials.change(any(), any())).thenReturn(false);

        assertThat(refusal(update(COMPLIANT, null)))
                .startsWith("Credentials unchanged.");
    }

    @Test
    void shouldSayWhichRuleIsBroken_whenThePasswordIsWeak() {
        assertThat(refusal(update(TOO_SHORT, null))).isEqualTo("Password is too short, minimum length is 8 symbols.");
        assertThat(refusal(update(TWO_GROUPS, null))).isEqualTo("Password must contain at least 3"
                + " of the following: capital chars, lower chars, digits, special chars.");
        verifyNoInteractions(credentials);
    }

    @Test
    void shouldUseTheRulesOfTheClinic_whenTheyDifferFromTheDefault() {
        when(properties.getProperty("password_min_length")).thenReturn("12");
        assertThat(refusal(update(COMPLIANT, null))).isEqualTo("Password is too short, minimum length is 12 symbols.");

        when(properties.getProperty("IGNORE_PASSWORD_REQUIREMENTS")).thenReturn("true");
        assertThat(update(TOO_SHORT, null)).isEqualTo(STORES);
    }

    /** The page takes an empty field as "do not change this one". */
    @Test
    void shouldNotJudgeAnEmptyField_whenOnlyTheOtherOneIsChanged() {
        assertThat(update("", "4821")).isEqualTo(STORES);
        assertThat(update(COMPLIANT, "")).isEqualTo(STORES);
    }

    @Test
    void shouldRefuseTheWholeForm_whenOnlyThePinKeepsTheRules() {
        assertThat(refusal(update(TOO_SHORT, "4821"))).startsWith("Password is too short");
    }

    @Test
    void shouldKeepThePasswordToItself_whenItIsRefused() {
        try (LogCapture log = LogCapture.forLogger(PasswordChangeController.class)) {
            assertThat(refusal(update(TOO_SHORT, null))).doesNotContain(TOO_SHORT);

            assertThat(log.messages()).singleElement().satisfies(line ->
                    assertThat(line).contains("provider=999998").doesNotContain(TOO_SHORT));
        }
    }

    @Test
    void shouldGoBackToTheForm_whenAPostedValueBreaksARule() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, PasswordChangeController.class, () -> controller)) {
            MockHttpServletRequest form = pages.signedIn("POST", "/provider/ViewProviderUpdatePassword");
            form.addPreferredLocale(Locale.ENGLISH);
            form.setParameter("mypassword", TOO_SHORT);
            String address = pages.send(form).getRedirectedUrl();
            assertThat(address).startsWith("/carlos" + FORM);
            assertThat(refusal(address)).startsWith("Password is too short");

            form.setParameter("mypassword", "");
            form.setParameter("newpin", "12");
            assertThat(refusal(pages.send(form).getRedirectedUrl()))
                    .isEqualTo("PIN is too short, minimum length is 4 digits.");
        }
    }

    /** The page stores the first value of the field, so this is the one that has to keep the rules. */
    @Test
    void shouldJudgeThePasswordThatWouldBeStored_whenTheFieldIsSentTwice() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, PasswordChangeController.class, () -> controller)) {
            MockHttpServletRequest form = pages.signedIn("POST", "/provider/ViewProviderUpdatePassword");
            form.addPreferredLocale(Locale.ENGLISH);
            form.setParameter("mypassword", TOO_SHORT, COMPLIANT);

            assertThat(refusal(pages.send(form).getRedirectedUrl())).startsWith("Password is too short");
        }
    }
}
