/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

/** Preference operations must belong to the page that can display their result. */
@Tag("unit")
class ProviderPreferenceRoutesUnitTest extends CarlosUnitTestBase {
    private static final String STALE = "/setProviderStaleDate";
    private static final String TICKLER = "/setTicklerPreferences";
    private static final String ASSIGNEE_PAGE = "/WEB-INF/jsp/provider/setTicklerPreferences.jsp";

    private UserPropertyDAO properties;
    private ProviderDao providers;
    private PageServletFixture pages;

    @BeforeEach
    void openPreferences() {
        SecurityInfoManager rights = authorizeEndpoint(SecurityInfoManager.READ, "_pref");
        grantEndpointPrivileges(rights, SecurityInfoManager.WRITE, "_pref");
        properties = createAndRegisterMock(UserPropertyDAO.class);
        providers = createAndRegisterMock(ProviderDao.class);
        pages = PageServletFixture.withRegisteredMocks(ProviderPropertyController.class);
    }

    @AfterEach
    void closePreferences() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({
            STALE + ", GET, viewTicklerTaskAssignee",
            STALE + ", POST, saveTicklerTaskAssignee",
            STALE + ", GET, viewHideOldEchartLinkInAppt",
            STALE + ", POST, saveHideOldEchartLinkInAppt",
            TICKLER + ", GET, viewHideOldEchartLinkInAppt",
            TICKLER + ", POST, saveHideOldEchartLinkInAppt"
    })
    void shouldRefuseBeforeOpeningOrChangingPreferences_whenPageHasNoSuchOperation(
            String address, String verb, String operation) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, address);
        request.setParameter("method", operation);
        if ("saveTicklerTaskAssignee".equals(operation)) {
            request.setParameter("taskAssigneeSelection.value", "provider");
            request.setParameter("taskAssigneeMRP.value", "12");
        } else if ("saveHideOldEchartLinkInAppt".equals(operation)) {
            request.setParameter("hideOldEchartLinkInApptProperty.checked", "on");
        }

        assertRefused(request);
    }

    @Test
    void shouldRefuseEvenAValidAssignee_whenSubmittedOnStaleDatePage() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", STALE);
        request.setParameter("method", "saveTicklerTaskAssignee");
        request.setParameter("taskAssigneeMRP.value", "mrp");

        assertRefused(request);
    }

    private void assertRefused(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = pages.send(request);
        assertAll(() -> assertThat(response.getStatus()).isEqualTo(400),
                () -> assertThat(response.getForwardedUrl()).isNull(),
                () -> verifyNoInteractions(properties, providers));
    }

    @Test
    void shouldOpenAssigneeForm_onTicklerPage() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", TICKLER);
        request.setParameter("method", "viewTicklerTaskAssignee");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(ASSIGNEE_PAGE);
        assertThat(request.getAttribute("method")).isEqualTo("saveTicklerTaskAssignee");
        assertThat(request.getAttribute("taskAssigneeMRPValue")).isEqualTo("default");
        verify(properties).getProp("999998", UserProperty.TICKLER_TASK_ASSIGNEE);
    }

    @Test
    void shouldSaveForSignedInProvider_onTicklerPage() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", TICKLER);
        request.setParameter("method", "saveTicklerTaskAssignee");
        request.setParameter("taskAssigneeMRP.value", "mrp");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(ASSIGNEE_PAGE);
        assertThat(request.getAttribute("status")).isEqualTo("success");
        verify(properties).replaceTicklerTaskAssignee("999998", "mrp");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "nope")
    void shouldKeepStaleDateDefault_whenNoKnownOperationWasChosen(String operation) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", STALE);
        if (operation != null) {
            request.setParameter("method", operation);
        }

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/setNoteStaleDate.jsp");
        verify(properties).getProp("999998", UserProperty.STALE_NOTEDATE);
    }

    @Test
    void shouldNotStoreStaleDateOrFormat_whenSubmittedOnTicklerPage() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", TICKLER);
        request.setParameter("method", "save");
        request.setParameter("dateProperty.value", "-3");
        request.setParameter("singleViewProperty.value", "yes");

        assertRefused(request);
    }

    @Test
    void shouldStillStoreStaleDateAndFormat_onTheirOwnPage() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", STALE);
        request.setParameter("method", "save");
        request.setParameter("dateProperty.value", "-3");
        request.setParameter("singleViewProperty.value", "yes");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        ArgumentCaptor<UserProperty> saved = ArgumentCaptor.forClass(UserProperty.class);
        verify(properties, times(2)).saveProp(saved.capture());
        assertThat(saved.getAllValues()).extracting(UserProperty::getProviderNo, UserProperty::getName, UserProperty::getValue)
                .containsExactlyInAnyOrder(tuple("999998", UserProperty.STALE_NOTEDATE, "-3"),
                        tuple("999998", UserProperty.STALE_FORMAT, "yes"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    void shouldRefuseEveryOtherRegisteredPreference_onTicklerPage(String verb) throws Exception {
        // The dispatcher still knows every preference until the individual addresses replace it.
        ProviderPropertyController controller = newController(ProviderPropertyController.class);
        controller.init();
        Map<?, ?> dispatch = (Map<?, ?>) ReflectionTestUtils.getField(controller, "methodMap");
        assertThat(dispatch).isNotNull();
        List<String> other = dispatch.keySet().stream().map(String.class::cast)
                .filter(name -> !name.equals("viewTicklerTaskAssignee") && !name.equals("saveTicklerTaskAssignee"))
                .sorted().toList();
        assertThat(other).hasSizeGreaterThanOrEqualTo(59).contains("save", "remove", "viewQuickChartSize");

        SoftAssertions checks = new SoftAssertions();
        for (String operation : other) {
            MockHttpServletRequest request = pages.signedIn(verb, TICKLER);
            request.setParameter("method", operation);
            MockHttpServletResponse response = pages.send(request);

            boolean wrongVerb = !verb.equals("POST") && !operation.startsWith("view");
            checks.assertThat(response.getStatus()).as("%s %s", verb, operation).isEqualTo(wrongVerb ? 405 : 400);
            checks.assertThat(response.getHeader("Allow")).as("%s %s Allow", verb, operation)
                    .isEqualTo(wrongVerb ? "POST" : null);
            checks.assertThat(response.getForwardedUrl()).as("%s %s view", verb, operation).isNull();
        }
        checks.assertAll();
        verifyNoInteractions(properties, providers);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "nope", "viewTicklerTaskAssignee ", "SAVETICKLERTASKASSIGNEE"})
    void shouldRefuseMissingOrUnknownTicklerOperation(String operation) throws Exception {
        for (String verb : List.of("GET", "POST")) {
            MockHttpServletRequest request = pages.signedIn(verb, TICKLER);
            if (operation != null) {
                request.setParameter("method", operation);
            }
            assertRefused(request);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "viewTicklerTaskAssignee, viewTicklerTaskAssignee",
            "saveTicklerTaskAssignee, saveTicklerTaskAssignee",
            "saveTicklerTaskAssignee, viewTicklerTaskAssignee",
            "viewTicklerTaskAssignee, saveTicklerTaskAssignee",
            "saveTicklerTaskAssignee, save",
            "save, saveTicklerTaskAssignee",
            "saveTicklerTaskAssignee, ''",
            "nope, viewTicklerTaskAssignee"
    })
    void shouldRefuseRepeatedTicklerOperation_evenIfTheFirstIsValid(String first, String second) throws Exception {
        for (String verb : List.of("GET", "POST")) {
            MockHttpServletRequest request = pages.signedIn(verb, TICKLER);
            request.setParameter("method", new String[]{first, second});
            request.setParameter("taskAssigneeMRP.value", "mrp");
            assertRefused(request);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "GET, saveTicklerTaskAssignee", "HEAD, saveTicklerTaskAssignee",
            "GET, saveHideOldEchartLinkInAppt", "HEAD, saveHideOldEchartLinkInAppt"
    })
    void shouldRequirePostBeforeCheckingThePreferencePage(String verb, String operation) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, STALE);
        request.setParameter("method", operation);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(response.getForwardedUrl()).isNull();
        verifyNoInteractions(properties, providers);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldStillRequirePost_toSaveAnAssignee(String verb) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, TICKLER);
        request.setParameter("method", "saveTicklerTaskAssignee");
        request.setParameter("taskAssigneeMRP.value", "mrp");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(properties, providers);
    }

    @Test
    void shouldKeepAssigneeView_whenOpenedByPost() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", TICKLER);
        request.setParameter("method", "viewTicklerTaskAssignee");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(ASSIGNEE_PAGE);
        assertThat(request.getAttribute("method")).isEqualTo("saveTicklerTaskAssignee");
        verify(properties).getProp("999998", UserProperty.TICKLER_TASK_ASSIGNEE);
    }

    @Test
    void shouldReopenAssigneeForm_whenChoiceIsInvalid() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", TICKLER);
        request.setParameter("method", "saveTicklerTaskAssignee");
        request.setParameter("taskAssigneeMRP.value", "12");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(ASSIGNEE_PAGE + "?error");
        assertThat(request.getAttribute("ticklerPreferenceError")).isEqualTo(true);
        assertThat(request.getAttribute("method")).isEqualTo("saveTicklerTaskAssignee");
        verify(properties).getProp("999998", UserProperty.TICKLER_TASK_ASSIGNEE);
        verifyNoMoreInteractions(properties);
    }
}
