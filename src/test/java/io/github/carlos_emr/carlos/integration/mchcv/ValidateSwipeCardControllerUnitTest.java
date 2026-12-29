/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mchcv;

import java.util.stream.Stream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ValidateSwipeCardControllerUnitTest extends CarlosUnitTestBase {
    private static final String TRACK = "%b6100549267294685^FOX/AMANDA                ^1501799219800407DKJACOB10010101?5";
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final HCValidator validator = mock(HCValidator.class);
    private MockedStatic<LoggedInInfo> login;
    private MockedStatic<HCValidationFactory> factory;
    private ValidateSwipeCardController action;

    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, security);
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
        factory = mockStatic(HCValidationFactory.class);
        factory.when(HCValidationFactory::getHCValidator).thenReturn(validator);
        when(security.hasPrivilege(user, "_demographic", "r", null)).thenReturn(true);
        when(request.getMethod()).thenReturn("POST");
        action = newController(ValidateSwipeCardController.class);
    }

    @AfterEach
    void tearDown() {
        factory.close();
        login.close();
    }

    static Stream<String> malformedTracks() {
        return Stream.of(null, "", TRACK.substring(0, 40), TRACK + "xx", TRACK.replace('/', ' '));
    }

    @ParameterizedTest
    @MethodSource("malformedTracks")
    void malformedTrackReturnsBadRequestWithoutValidationOrDisclosure(String track) throws Exception {
        String magneticStripe = track;
        assertThat(action.execute(request, response, magneticStripe)).isEqualTo(PageSupport.NONE);
        verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST);
        verify(request, never()).setAttribute(anyString(), any());
        factory.verifyNoInteractions();
        verifyNoInteractions(validator);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH", "OPTIONS"})
    void shouldRefuseValidation_whenRequestMethodIsNotPost(String method) throws Exception {
        when(request.getMethod()).thenReturn(method);
        String magneticStripe = TRACK;

        DeclaredMethods.refuse(action, "execute", request, response);
        verify(response).setHeader("Allow", "POST");
        verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(request, never()).setAttribute(anyString(), any());
        factory.verifyNoInteractions();
        verifyNoInteractions(validator);
    }

    @ParameterizedTest
    @ValueSource(strings = {"magneticStripe=FAKE", "%6dagneticStripe=FAKE", "unused=x&magneticStripe=FAKE", "magneticStripe", "malformed%xx=x"})
    void shouldRefuseUrlCarriedTracks_beforeValidation(String query) throws Exception {
        when(request.getQueryString()).thenReturn(query);
        String magneticStripe = TRACK;
        assertThat(action.execute(request, response, magneticStripe)).isEqualTo(PageSupport.NONE);
        verify(response).sendError(HttpServletResponse.SC_BAD_REQUEST);
        factory.verifyNoInteractions();
        verifyNoInteractions(validator);
    }

    @Test
    void validTrackPreservesParsedCardAndValidatorResult() throws Exception {
        when(request.getQueryString()).thenReturn("method=execute&CSRF_TOKEN=FAKE");
        HCValidationResult result = new HCValidationResult();
        result.setResponseCode("51");
        when(validator.validate("9267294685", "DK")).thenReturn(result);
        String magneticStripe = TRACK;
        assertThat(action.execute(request, response, magneticStripe)).isEqualTo(PageSupport.SUCCESS);
        ArgumentCaptor<HCMagneticStripe> card = ArgumentCaptor.forClass(HCMagneticStripe.class);
        verify(request).setAttribute(eq("hcMagneticStripe"), card.capture());
        verify(request).setAttribute("localCardCheck", false);
        verify(request).setAttribute("validationResult", result);
        assertThat(card.getValue().getHealthNumber()).isEqualTo("9267294685");
        assertThat(card.getValue().getFirstName()).isEqualTo("AMANDA");
        assertThat(card.getValue().getBirthDate()).isEqualTo("19800407");
        verifyNoInteractions(response);
    }

    @Test
    void localValidationIdentifiesFormatOnlyCheck() throws Exception {
        factory.when(HCValidationFactory::getHCValidator).thenReturn(new SimpleHCValidator());
        String magneticStripe = TRACK;
        assertThat(action.execute(request, response, magneticStripe)).isEqualTo(PageSupport.SUCCESS);
        verify(request).setAttribute("localCardCheck", true);
        verifyNoInteractions(response);
    }

    @Test
    void wellFormedTrackWithInvalidHealthNumberStillRendersValidatorVerdict() throws Exception {
        HCValidationResult result = new HCValidationResult();
        result.setResponseCode("05");
        when(validator.validate("92672X4685", "DK")).thenReturn(result);
        String magneticStripe = TRACK.replace("9267294685", "92672X4685");
        assertThat(action.execute(request, response, magneticStripe)).isEqualTo(PageSupport.SUCCESS);
        verify(request).setAttribute("validationResult", result);
        verifyNoInteractions(response);
    }

    @Test
    void deniedPrivilegeIsCheckedBeforeMalformedInput() {
        when(security.hasPrivilege(user, "_demographic", "r", null)).thenReturn(false);
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", security, request)).isInstanceOf(SecurityException.class);
        factory.verifyNoInteractions();
        verifyNoInteractions(response);
    }

    @Test
    void validatorFailureIsNotMisreportedAsMalformedInput() {
        String magneticStripe = TRACK;
        IllegalArgumentException failure = new IllegalArgumentException("Validator configuration failure");
        when(validator.validate("9267294685", "DK")).thenThrow(failure);
        assertThatThrownBy(() -> action.execute(request, response, magneticStripe)).isSameAs(failure);
        verifyNoInteractions(response);
    }
}
