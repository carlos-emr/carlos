/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFavouriteViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService.FavouriteMutationRequest;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService.FavouriteMutationResult;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFavouriteViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the Ontario billing favourites gate ({@code billing/CA/ON/ViewBillingONFavourite}): the privilege
 * and request-method rules around a favourite-list save or delete, the way the request is handed to
 * {@link BillingOnLookupService#saveOrDeleteFavourite}, and that the page is built after the write.
 *
 * <p>What the service does with the submission (the stored service-code list) is pinned by
 * {@code BillingOnLookupServiceUnitTest}; here the service is a mock.</p>
 *
 * <p>The order of the checks, as the action has it: read right {@code _billing} first; then, for a
 * submission that would change something, POST only; then, for any request whose {@code action} starts
 * with add, edit or delete (any case), POST only; then the write right for a submission that would change
 * something. A caller with only the read right who sends such a submission by GET is therefore told 405,
 * and by POST is refused naming {@code _billing}.</p>
 */
@Tag("unit")
@Tag("billing")
@Tag("security")
@DisplayName("Ontario billing favourites gate: privileges, method rules and the write hand-off")
class ViewBillingOnFavourite2ActionUnitTest {

    private static final String PROVIDER_NO = "FAKE-PROV";

    /** One request, the mocked collaborators and the static mocks the action reads. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request;
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final BillingOnFavouriteViewModelAssembler assembler = mock(BillingOnFavouriteViewModelAssembler.class);
        final BillingOnLookupService lookupService = mock(BillingOnLookupService.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final BillingOnFavouriteViewModel model = mock(BillingOnFavouriteViewModel.class);
        final FavouriteMutationResult mutationResult =
                new FavouriteMutationResult("key", "heart", "success", "search", Map.of());
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request = new MockHttpServletRequest(method, "/billing/CA/ON/ViewBillingONFavourite");
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
            when(lookupService.saveOrDeleteFavourite(any())).thenReturn(mutationResult);
            when(assembler.assemble(any(), any(), any())).thenReturn(model);
        }

        /** Grants {@code _billing} read, and write when asked, and nothing else. */
        void grant(boolean write) {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> "_billing".equals(call.getArgument(1))
                            && ("r".equals(call.getArgument(2)) || (write && "w".equals(call.getArgument(2)))));
        }

        void grantNothing() {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(false);
        }

        Scenario with(String name, String... values) {
            request.setParameter(name, values);
            return this;
        }

        ViewBillingOnFavourite2Action action() {
            return new ViewBillingOnFavourite2Action(securityInfoManager, assembler, lookupService);
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            servletContext.close();
        }
    }

    // ------------------------------------------------------------------ the read right

    @Test
    @DisplayName("should ask for the _billing read right and render the page when nothing is submitted")
    void shouldRenderThePage_whenNothingIsSubmitted() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant(false);

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_billing", "r", null);
            verify(scenario.assembler).assemble(same(scenario.request), same(scenario.loggedInInfo), isNull());
            assertThat(scenario.request.getAttribute("favouriteModel")).isSameAs(scenario.model);
            verifyNoInteractions(scenario.lookupService);
        }
    }

    @ParameterizedTest(name = "a {0} with no read right is refused naming _billing")
    @ValueSource(strings = {"GET", "POST"})
    @DisplayName("should refuse naming _billing and touch nothing when the read right is missing")
    void shouldRefuseNamingBilling_whenTheReadRightIsMissing(String method) {
        try (Scenario scenario = new Scenario(method)) {
            scenario.grantNothing();
            scenario.with("submit", "Save").with("action", "addheart");
            ViewBillingOnFavourite2Action action = scenario.action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            verifyNoInteractions(scenario.lookupService, scenario.assembler);
        }
    }

    // ------------------------------------------------------------------ what counts as a change

    @Test
    @DisplayName("should save through the service, then build the page from the saved result, when Save is posted")
    void shouldSaveThenAssemble_whenSaveIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(true);
            scenario.with("submit", "Save").with("action", "addheart");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            InOrder order = inOrder(scenario.lookupService, scenario.assembler);
            order.verify(scenario.lookupService).saveOrDeleteFavourite(any());
            order.verify(scenario.assembler)
                    .assemble(same(scenario.request), same(scenario.loggedInInfo), same(scenario.mutationResult));
            assertThat(scenario.request.getAttribute("favouriteModel")).isSameAs(scenario.model);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_billing", "w", null);
        }
    }

    @Test
    @DisplayName("should delete through the service when Search is posted with the action Delete")
    void shouldDelete_whenSearchIsPostedWithActionDelete() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(true);
            scenario.with("submit", "Search").with("action", "Delete").with("name", "heart");

            scenario.action().execute();

            ArgumentCaptor<FavouriteMutationRequest> sent = ArgumentCaptor.forClass(FavouriteMutationRequest.class);
            verify(scenario.lookupService).saveOrDeleteFavourite(sent.capture());
            assertThat(sent.getValue().submit()).isEqualTo("Search");
            assertThat(sent.getValue().action()).isEqualTo("Delete");
            assertThat(sent.getValue().name()).isEqualTo("heart");
        }
    }

    @Test
    @DisplayName("should save when Save is posted with no action at all")
    void shouldSave_whenSaveIsPostedWithNoAction() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(true);
            scenario.with("submit", "Save");

            scenario.action().execute();

            verify(scenario.lookupService).saveOrDeleteFavourite(any());
        }
    }

    @ParameterizedTest(name = "submit={0} posted with action=addheart is not a change")
    @ValueSource(strings = {"save", "SAVE", " Save", "Save ", "Search", "", "Delete"})
    @DisplayName("should not call the service when the submit value is not exactly Save")
    void shouldNotCallTheService_whenTheSubmitValueIsNotExactlySave(String submit) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(true);
            scenario.with("submit", submit).with("action", "addheart");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.lookupService, never()).saveOrDeleteFavourite(any());
            verify(scenario.assembler).assemble(same(scenario.request), same(scenario.loggedInInfo), isNull());
        }
    }

    @ParameterizedTest(name = "Search posted with action={0} is not a delete")
    @ValueSource(strings = {"delete", "DELETE", "Delete ", " Delete", "Deleted", "", "search"})
    @DisplayName("should not call the service when Search is posted with an action that is not exactly Delete")
    void shouldNotCallTheService_whenTheActionIsNotExactlyDelete(String action) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(true);
            scenario.with("submit", "Search").with("action", action);

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.lookupService, never()).saveOrDeleteFavourite(any());
        }
    }

    // ------------------------------------------------------------------ method rules

    @ParameterizedTest(name = "a change sent by {0} is answered 405 with Allow POST")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
    @DisplayName("should answer 405 with Allow POST and change nothing when a change is not sent by POST")
    void shouldAnswer405_whenAChangeIsNotPosted(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            scenario.grant(true);
            scenario.with("submit", "Save").with("action", "addheart");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(scenario.lookupService, scenario.assembler);
        }
    }

    @Test
    @DisplayName("should answer 405 for a delete by GET, as for a save by GET")
    void shouldAnswer405_whenADeleteIsSentByGet() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant(true);
            scenario.with("submit", "Search").with("action", "Delete").with("name", "heart");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verifyNoInteractions(scenario.lookupService);
        }
    }

    @ParameterizedTest(name = "a GET with action={0} and no change is answered 405")
    @ValueSource(strings = {"addheart", "editheart", "deleteheart", "ADDheart", "Editheart", "DELETEheart", "addendum", "add",
            "edit", "delete"})
    @DisplayName("should answer 405 when a non-POST carries an action that starts with add, edit or delete, in any case")
    void shouldAnswer405_whenANonPostCarriesAnAddEditOrDeleteAction(String action) throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant(false);
            scenario.with("submit", "Search").with("action", action);

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(scenario.lookupService, scenario.assembler);
        }
    }

    @ParameterizedTest(name = "a GET with action={0} renders the page")
    @ValueSource(strings = {"search", "ed", "xadd", " add", "remove", "view", ""})
    @DisplayName("should render the page when a GET carries an action that does not start with add, edit or delete")
    void shouldRenderThePage_whenTheActionDoesNotStartWithAddEditOrDelete(String action) throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant(false);
            scenario.with("submit", "Search").with("action", action);

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.assembler).assemble(same(scenario.request), same(scenario.loggedInInfo), isNull());
            verifyNoInteractions(scenario.lookupService);
        }
    }

    @Test
    @DisplayName("should render the page without a change when an add action is posted with a submit that is not a change")
    void shouldRenderWithoutAChange_whenAnAddActionIsPostedAsASearch() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(false);
            scenario.with("submit", "Search").with("action", "addheart");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verifyNoInteractions(scenario.lookupService);
        }
    }

    @ParameterizedTest(name = "a Save by GET with action={0} is answered 405")
    @ValueSource(strings = {"heart", "search", "view"})
    @DisplayName("should answer 405 and change nothing when Save is sent by GET with an action that has no add, edit or delete prefix")
    void shouldAnswer405_whenSaveIsGottenWithAnUnprefixedAction(String action) throws Exception {
        // Only the first method rule (the one for a change) stops this request: the prefix rule does not apply.
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant(true);
            scenario.with("submit", "Save").with("action", action);

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(scenario.lookupService, scenario.assembler);
        }
    }

    @Test
    @DisplayName("should answer 405 and change nothing when Save is sent by GET with no action at all")
    void shouldAnswer405_whenSaveIsGottenWithNoAction() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant(true);
            scenario.with("submit", "Save");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verifyNoInteractions(scenario.lookupService, scenario.assembler);
        }
    }

    @ParameterizedTest(name = "a Save sent by {0} is a POST")
    @ValueSource(strings = {"post", "Post", "pOsT"})
    @DisplayName("should save when the request method is POST in any letter case")
    void shouldSave_whenTheMethodIsPostInAnyCase(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            scenario.grant(true);
            scenario.with("submit", "Save").with("action", "addheart");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.lookupService).saveOrDeleteFavourite(any());
        }
    }

    @Test
    @DisplayName("should not answer 405 for an add action when the request method is a lower-case post")
    void shouldNotAnswer405_whenAnAddActionComesByALowerCasePost() throws Exception {
        try (Scenario scenario = new Scenario("post")) {
            scenario.grant(false);
            scenario.with("submit", "Search").with("action", "addheart");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            verifyNoInteractions(scenario.lookupService);
        }
    }

    @ParameterizedTest(name = "action=Delete posted with submit={0} is not a delete")
    @ValueSource(strings = {"search", "SEARCH", "", "Delete"})
    @DisplayName("should not call the service when the action is Delete but the submit value is not Search or Save")
    void shouldNotCallTheService_whenDeleteComesWithAnotherSubmitValue(String submit) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(true);
            scenario.with("submit", submit).with("action", "Delete");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.lookupService, never()).saveOrDeleteFavourite(any());
        }
    }

    @Test
    @DisplayName("should not call the service when the action is Delete and no submit value is sent")
    void shouldNotCallTheService_whenDeleteComesWithNoSubmitValue() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(true);
            scenario.with("action", "Delete");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.lookupService, never()).saveOrDeleteFavourite(any());
        }
    }

    // ------------------------------------------------------------------ the write right

    @Test
    @DisplayName("should answer 405, not a refusal, when a read-only caller sends a change by GET")
    void shouldAnswer405_whenAReadOnlyCallerSendsAChangeByGet() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant(false);
            scenario.with("submit", "Save").with("action", "addheart");

            String result = scenario.action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        }
    }

    @ParameterizedTest(name = "a read-only caller posting {0} is refused naming _billing")
    @ValueSource(strings = {"Save|addheart", "Save|editheart", "Save|", "Search|Delete"})
    @DisplayName("should refuse naming _billing and change nothing when a read-only caller posts a change")
    void shouldRefuseNamingBilling_whenAReadOnlyCallerPostsAChange(String submitAndAction) {
        String[] parts = submitAndAction.split("\\|", -1);
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(false);
            scenario.with("submit", parts[0]).with("action", parts[1]).with("name", "heart");
            ViewBillingOnFavourite2Action action = scenario.action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_billing)");
            verifyNoInteractions(scenario.lookupService, scenario.assembler);
        }
    }

    @Test
    @DisplayName("should not ask for the write right when nothing is changed")
    void shouldNotAskForTheWriteRight_whenNothingIsChanged() throws Exception {
        try (Scenario scenario = new Scenario("GET")) {
            scenario.grant(false);

            scenario.action().execute();

            verify(scenario.securityInfoManager, never()).hasPrivilege(any(), anyString(), eq("w"), isNull());
        }
    }

    // ------------------------------------------------------------------ the hand-off to the service

    @Test
    @DisplayName("should hand the service the submit, action, name, signed-in provider and the first value of every parameter")
    void shouldHandTheServiceTheWholeSubmission_withTheFirstValueOfEachParameter() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grant(true);
            scenario.with("submit", "Save").with("action", "addheart").with("name", "heart")
                    .with("serviceCode0", "A001A", "B002B").with("serviceUnit0", "2").with("dx", "");

            scenario.action().execute();

            ArgumentCaptor<FavouriteMutationRequest> sent = ArgumentCaptor.forClass(FavouriteMutationRequest.class);
            verify(scenario.lookupService).saveOrDeleteFavourite(sent.capture());
            Map<String, String> expectedFields = new LinkedHashMap<>();
            expectedFields.put("submit", "Save");
            expectedFields.put("action", "addheart");
            expectedFields.put("name", "heart");
            expectedFields.put("serviceCode0", "A001A");
            expectedFields.put("serviceUnit0", "2");
            expectedFields.put("dx", "");
            assertThat(sent.getValue()).isEqualTo(
                    new FavouriteMutationRequest("Save", "addheart", "heart", PROVIDER_NO, expectedFields));
        }
    }

    @Test
    @DisplayName("should hand the service an empty provider number when no user is signed in")
    void shouldHandAnEmptyProviderNumber_whenNoUserIsSignedIn() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(null);
            scenario.grant(true);
            scenario.with("submit", "Save").with("action", "addheart");

            scenario.action().execute();

            ArgumentCaptor<FavouriteMutationRequest> sent = ArgumentCaptor.forClass(FavouriteMutationRequest.class);
            verify(scenario.lookupService).saveOrDeleteFavourite(sent.capture());
            assertThat(sent.getValue().providerNo()).isEmpty();
        }
    }

    @Test
    @DisplayName("should hand the service an empty provider number when the signed-in user has none")
    void shouldHandAnEmptyProviderNumber_whenTheSignedInUserHasNone() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            when(scenario.loggedInInfo.getLoggedInProviderNo()).thenReturn(null);
            scenario.grant(true);
            scenario.with("submit", "Save").with("action", "addheart");

            scenario.action().execute();

            ArgumentCaptor<FavouriteMutationRequest> sent = ArgumentCaptor.forClass(FavouriteMutationRequest.class);
            verify(scenario.lookupService).saveOrDeleteFavourite(sent.capture());
            assertThat(sent.getValue().providerNo()).isEmpty();
        }
    }
}
