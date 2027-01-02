/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.managers.RxFavoriteGroupService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The page servlet answers, so what counts are the addresses, the declared rights and the page that is shown. */
@Tag("unit")
@Tag("prescript")
class RxFavoriteGroupsControllerUnitTest extends CarlosUnitTestBase {

    private static final String USER = "997001";
    private static final int PATIENT = 1001;

    private final RxFavoriteGroupService groups = mock(RxFavoriteGroupService.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "");
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> signedIn;

    @BeforeEach
    void openPrescriptions() {
        registerMock(SecurityInfoManager.class, rights);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(rights.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(USER);
        signedIn = mockStatic(LoggedInInfo.class);
        signedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(user);
        doAnswer(call -> {
            call.<Runnable>getArgument(0).run();
            call.<Runnable>getArgument(1).run();
            return null;
        }).when(groups).store(any(), any());
        RxSessionBean open = new RxSessionBean();
        open.setDemographicNo(PATIENT);
        open.setProviderNo(USER);
        RxSessionBeanResolver.register(request.getSession(), open);
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        request.setParameter("groupId", "2");
        request.setParameter("name", "Synthetic group");
        request.setParameter("favoriteId", "7");
    }

    @AfterEach
    void close() {
        signedIn.close();
    }

    private void send(String address) throws Exception {
        response = send(request, address);
    }

    private MockHttpServletResponse send(MockHttpServletRequest sent, String address) throws Exception {
        sent.setContextPath(PageServletFixture.CONTEXT_PATH);
        sent.setServletPath(address);
        sent.setRequestURI(PageServletFixture.CONTEXT_PATH + address);
        if (address.startsWith("/carlosrx/")) {
            sent.setAttribute(CarlosRxFilter.class.getName(), Boolean.TRUE);
        }
        try (var pages = PageServletFixture.with(rights, RxFavoriteGroupsController.class,
                () -> new RxFavoriteGroupsController(groups))) {
            return pages.send(sent);
        }
    }

    @ParameterizedTest
    @CsvSource({"GET,createFavoriteGroup", "HEAD,createFavoriteGroup", "GET,deleteFavoriteGroup", "GET,moveFavoriteGroupUp"})
    void shouldChangeNothing_whenTheRequestIsNoPost(String method, String operation) throws Exception {
        request.setMethod(method);

        send("/rx/" + operation);

        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @ValueSource(strings = {"createFavoriteGroup", "renameFavoriteGroup", "moveFavoriteGroupUp", "moveFavoriteGroupDown",
            "deleteFavoriteGroup", "assignFavoriteGroups"})
    void shouldChangeNothing_withoutTheRightToChangePrescriptions(String operation) throws Exception {
        when(rights.hasPrivilege(any(), anyString(), org.mockito.ArgumentMatchers.eq("u"), nullable(String.class)))
                .thenReturn(false);

        send("/rx/" + operation);

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/favoriteGroups", "/rx/createFavoriteGroup"})
    void shouldAnswerNotFound_withoutTheRightToThePatient(String address) throws Exception {
        request.setMethod(address.endsWith("Groups") ? "GET" : "POST");
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        send(address);

        assertThat(response.getStatus()).isEqualTo(404);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAssignOnlyAuthenticatedProvidersFavorite_andRedirectAfterCommit(boolean carlosRx) throws Exception {
        String directory = carlosRx ? "/carlosrx" : "/rx";
        String expected = "/carlos" + directory + "/favoriteGroups?demographicNo=1001";
        var chart = new MockHttpServletRequest();
        if (carlosRx) {
            chart.setSession(request.getSession());
            chart.addParameter("demographicNo", "1001");
            ChartProgramContext.remember(chart, "17");
            String token = ChartProgramContext.token(chart);
            request.addParameter("chartContext", token);
            expected += "&chartContext=" + token;
            ChartProgramContext.remember(chart, "18"); // Another window opened for the same patient.
        }
        request.addParameter("providerNo", "VICTIM");
        request.addParameter("groupIds", "2", "3");

        send(directory + "/assignFavoriteGroups");

        verify(groups).assign(USER, 7, List.of(2, 3));
        assertThat(response.getRedirectedUrl()).isEqualTo(expected);

        // Follow the redirect. A group edit must not change which chart the Back link reopens.
        var next = new MockHttpServletRequest("GET", "");
        next.setSession(request.getSession());
        next.addParameter("demographicNo", "1001");
        if (carlosRx) {
            next.addParameter("chartContext", request.getParameter("chartContext"));
        }
        assertThat(send(next, directory + "/favoriteGroups").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp" + directory + "/FavoriteGroups.jsp");
        assertThat(next.getAttribute("favoriteGroupChartContext")).isEqualTo(request.getParameter("chartContext"));
        assertThat(next.getAttribute("favoriteGroupPatient")).isEqualTo(PATIENT);
        if (carlosRx) {
            assertThat(ChartProgramContext.resolve(next)).isEqualTo("17");
        }
    }

    @Test
    void shouldTakeTheFavouriteOutOfAllGroups_whenNoneIsTicked() throws Exception {
        send("/rx/assignFavoriteGroups");

        verify(groups).assign(USER, 7, List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"createFavoriteGroup", "renameFavoriteGroup", "moveFavoriteGroupUp", "moveFavoriteGroupDown",
            "deleteFavoriteGroup"})
    void shouldApplyMutationOnce_whenRenderingIsSubmittedTwice(String operation) throws Exception {
        request.addParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.RX_FAVORITE_GROUP, USER + ":" + PATIENT));

        send("/rx/" + operation);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/rx/favoriteGroups?demographicNo=1001");
        send("/rx/" + operation);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/rx/favoriteGroups?demographicNo=1001");

        verify(groups, times(1)).store(any(), any());
        switch (operation) {
            case "createFavoriteGroup" -> verify(groups).create(USER, "Synthetic group");
            case "renameFavoriteGroup" -> verify(groups).rename(USER, 2, "Synthetic group");
            case "moveFavoriteGroupUp" -> verify(groups).move(USER, 2, -1);
            case "moveFavoriteGroupDown" -> verify(groups).move(USER, 2, 1);
            default -> verify(groups).delete(USER, 2);
        }
    }

    /** A form that was made for another patient, or for nobody, says so and stores nothing. */
    @Test
    void shouldExplainTheRefusal_ofAFormThatIsNoLongerValid() throws Exception {
        request.addParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.RX_FAVORITE_GROUP, USER + ":" + (PATIENT + 1)));

        send("/rx/createFavoriteGroup");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verify(groups, never()).store(any(), any());
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(new CannotAcquireLockException("synthetic"), 409, "oscarRx.groups.retry"),
                Arguments.of(new DuplicateKeyException("synthetic"), 409, "oscarRx.groups.duplicate"),
                Arguments.of(new RxFavoriteGroupService.GroupLimitException(), 400, "oscarRx.groups.limit"),
                Arguments.of(new IllegalArgumentException("synthetic"), 400, "oscarRx.groups.invalid"));
    }

    @ParameterizedTest
    @MethodSource("refusals")
    void shouldShowThePageWithTheReason_whenAGroupCannotBeStored(RuntimeException problem, int status, String reason)
            throws Exception {
        doThrow(problem).when(groups).create(USER, "Synthetic group");

        send("/rx/createFavoriteGroup");

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/FavoriteGroups.jsp");
        assertThat(request.getAttribute("favoriteGroupError")).isEqualTo(reason);
    }

    @Test
    void shouldNotTell_whetherAForeignGroupExists() throws Exception {
        doThrow(new NoSuchElementException()).when(groups).delete(USER, 2);

        send("/rx/deleteFavoriteGroup");

        assertThat(response.getStatus()).isEqualTo(404);
    }
}
