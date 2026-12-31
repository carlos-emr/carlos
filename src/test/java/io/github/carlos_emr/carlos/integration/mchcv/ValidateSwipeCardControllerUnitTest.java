/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mchcv;

import java.util.stream.Stream;

import io.github.carlos_emr.carlos.integration.IntegrationPages;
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
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
class ValidateSwipeCardControllerUnitTest extends CarlosUnitTestBase {
    private static final String ADDRESS = "/demographic/ValidateSwipeCard";
    private static final String TRACK = "%b6100549267294685^FOX/AMANDA                ^1501799219800407DKJACOB10010101?5";

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final HCValidator validator = mock(HCValidator.class);
    private final IntegrationPages pages = IntegrationPages.around(new ValidateSwipeCardController(), security).as(user);
    private MockedStatic<HCValidationFactory> factory;

    @BeforeEach
    void setUp() {
        factory = mockStatic(HCValidationFactory.class);
        factory.when(HCValidationFactory::getHCValidator).thenReturn(validator);
        when(security.hasPrivilege(user, "_demographic", "r", null)).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        factory.close();
    }

    static Stream<String> malformedTracks() {
        return Stream.of(null, "", TRACK.substring(0, 40), TRACK + "xx", TRACK.replace('/', ' '));
    }

    @ParameterizedTest
    @MethodSource("malformedTracks")
    void shouldAnswerBadRequest_whenTheTrackIsMalformed(String track) throws Exception {
        pages.post(ADDRESS, "magneticStripe", track);

        assertRefusedWithoutValidation(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    void shouldRefuseValidation_whenRequestMethodIsNotPost(String method) throws Exception {
        pages.send(method, ADDRESS, "magneticStripe", TRACK);

        assertRefusedWithoutValidation(405);
        assertThat(pages.response().getHeader("Allow")).contains("POST").doesNotContain("GET");
    }

    @ParameterizedTest
    @ValueSource(strings = {"magneticStripe=FAKE", "%6dagneticStripe=FAKE", "unused=x&magneticStripe=FAKE", "magneticStripe", "malformed%xx=x"})
    void shouldRefuseUrlCarriedTracks_beforeValidation(String query) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", ADDRESS);
        request.setQueryString(query);

        var controller = new ValidateSwipeCardController();
        var page = new ExtendedModelMap();
        ResponseStatusException refusal = catchThrowableOfType(
                ResponseStatusException.class,
                () -> controller.validate(TRACK, request, page));

        assertThat(refusal.getStatusCode().value()).isEqualTo(400);
        assertThat(refusal).hasMessageNotContaining("FOX");
        factory.verifyNoInteractions();
    }

    @Test
    void shouldShowTheCardAndTheVerdict_forAWellFormedTrack() throws Exception {
        HCValidationResult result = verdict("9267294685", "51");

        pages.post(ADDRESS, "magneticStripe", TRACK);

        assertThat(pages.page()).isEqualTo("demographic/demographicswipe");
        HCMagneticStripe card = (HCMagneticStripe) pages.attribute("hcMagneticStripe");
        assertThat(card.getHealthNumber()).isEqualTo("9267294685");
        assertThat(card.getFirstName()).isEqualTo("AMANDA");
        assertThat(card.getBirthDate()).isEqualTo("19800407");
        assertThat(pages.attribute("localCardCheck")).isEqualTo(false);
        assertThat(pages.attribute("validationResult")).isSameAs(result);
    }

    @Test
    void shouldSayThatOnlyTheFormatWasChecked_forTheLocalValidator() throws Exception {
        factory.when(HCValidationFactory::getHCValidator).thenReturn(new SimpleHCValidator());

        pages.post(ADDRESS, "magneticStripe", TRACK);

        assertThat(pages.page()).isEqualTo("demographic/demographicswipe");
        assertThat(pages.attribute("localCardCheck")).isEqualTo(true);
    }

    @Test
    void shouldShowTheVerdict_forAnInvalidHealthNumber() throws Exception {
        HCValidationResult result = verdict("92672X4685", "05");

        pages.post(ADDRESS, "magneticStripe", TRACK.replace("9267294685", "92672X4685"));

        assertThat(pages.page()).isEqualTo("demographic/demographicswipe");
        assertThat(pages.attribute("validationResult")).isSameAs(result);
    }

    @Test
    void shouldAskTheRight_beforeMalformedInput() throws Exception {
        when(security.hasPrivilege(user, "_demographic", "r", null)).thenReturn(false);

        pages.post(ADDRESS, "magneticStripe", "FAKE");

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_demographic)");
        assertRefusedWithoutValidation(403);
    }

    @Test
    void shouldNotMisreportAFailureOfTheValidator_asMalformedInput() throws Exception {
        when(validator.validate("9267294685", "DK")).thenThrow(new IllegalArgumentException("Validator configuration failure"));

        pages.post(ADDRESS, "magneticStripe", TRACK);

        assertThat(pages.response().getStatus()).isEqualTo(500);
    }

    private HCValidationResult verdict(String healthNumber, String code) {
        HCValidationResult result = new HCValidationResult();
        result.setResponseCode(code);
        when(validator.validate(healthNumber, "DK")).thenReturn(result);
        return result;
    }

    private void assertRefusedWithoutValidation(int status) {
        assertThat(pages.response().getStatus()).isEqualTo(status);
        assertThat(pages.attribute("hcMagneticStripe")).isNull();
        factory.verifyNoInteractions();
        verifyNoInteractions(validator);
    }
}
