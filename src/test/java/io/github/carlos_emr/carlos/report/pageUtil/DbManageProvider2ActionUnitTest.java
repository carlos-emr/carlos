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
package io.github.carlos_emr.carlos.report.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.ReportProvider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Level;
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
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the action that replaces the list of providers a report action is run for
 * ({@code oscarReport/DbManageProvider}): the POST-only answer that comes first, the
 * {@code _admin.reporting} or {@code _admin} write right that comes second, the required
 * {@code action} parameter, and
 * the replace itself, which deletes every stored entry for the action and then stores one entry per
 * request parameter whose name contains {@code provider} and whose value reads {@code providerNo|group}.
 *
 * <p>This class pins the action as it is, FAKE data only. Two behaviours are pinned that a
 * maintainer may want to change: the old entries are deleted before the new ones are stored with no
 * transaction around the two steps, so a failure part way leaves the entries removed so far removed;
 * and a lower-case {@code post} is accepted as a POST. Full {@code _admin} write is accepted beside
 * {@code _admin.reporting} write, as every other reporting gate does, because a role-level
 * {@code o} on {@code _admin.reporting} (the doctor role's default) otherwise refuses an
 * administrator who is also a doctor. The route's GET/HEAD refusal is also driven by
 * {@code MutatorActionGetRejectionContractUnitTest}.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Report provider list action: method, privilege, parameters and replace")
class DbManageProvider2ActionUnitTest {

    /** One request, the mocked collaborators and the static mocks the action reads when it is built. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final ReportProviderDao reportProviderDao = mock(ReportProviderDao.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);

        Scenario(String method) {
            request.setMethod(method);
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            springUtils.when(() -> SpringUtils.getBean(ReportProviderDao.class)).thenReturn(reportProviderDao);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
        }

        /** Only the one object and right is granted; every other question is answered no. */
        void grantOnly(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        ReportProvider stored(int id, String action) {
            ReportProvider rp = new ReportProvider();
            rp.setId(id);
            rp.setAction(action);
            return rp;
        }

        List<ReportProvider> persisted(int times) {
            ArgumentCaptor<ReportProvider> captor = ArgumentCaptor.forClass(ReportProvider.class);
            verify(reportProviderDao, times(times)).persist(captor.capture());
            return captor.getAllValues();
        }

        @Override
        public void close() {
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    // ---- method ----

    @ParameterizedTest(name = "{0} is answered 405 \"POST required\" before any right is asked")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "OPTIONS"})
    @DisplayName("should answer 405 and touch nothing when the method is not a POST")
    void shouldAnswer405BeforeThePrivilege_whenTheMethodIsNotPost(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getErrorMessage()).isEqualTo("POST required");
            assertThat(scenario.response.getHeader("Allow")).isNull();
            verifyNoInteractions(scenario.securityInfoManager, scenario.reportProviderDao);
        }
    }

    @ParameterizedTest(name = "{0} is accepted as a POST")
    @ValueSource(strings = {"post", "Post"})
    @DisplayName("should accept a POST whatever the case of the method")
    void shouldAcceptThePost_whenTheMethodIsPostInAnyCase(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.reportProviderDao).persist(any(ReportProvider.class));
        }
    }

    // ---- privilege ----

    @Test
    @DisplayName("should refuse with the parenthesis-form message and touch nothing when nothing is granted")
    void shouldRefuseWithTheParenthesisForm_whenNothingIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_none", "w");
            scenario.request.setParameter("action", "report1");
            DbManageProvider2Action action = new DbManageProvider2Action();

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.reporting)");
            verifyNoInteractions(scenario.reportProviderDao);
        }
    }

    @Test
    @DisplayName("should refuse when only the _admin.reporting read right is granted")
    void shouldRefuse_whenOnlyTheReportingReadRightIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "r");
            scenario.request.setParameter("action", "report1");
            DbManageProvider2Action action = new DbManageProvider2Action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            verifyNoInteractions(scenario.reportProviderDao);
        }
    }

    @Test
    @DisplayName("should admit a caller granted only _admin write, as every other reporting gate does")
    void shouldAdmit_whenOnlyTheAdminWriteRightIsGranted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            scenario.request.setParameter("action", "report1");

            assertThat(new DbManageProvider2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_admin", "w", null);
        }
    }

    @Test
    @DisplayName("should refuse when every right but _admin write and _admin.reporting write is granted")
    void shouldRefuse_whenEveryRightButAdminAndReportingWriteIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            when(scenario.securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> !"w".equals(call.getArgument(2))
                            || !("_admin".equals(call.getArgument(1))
                                    || "_admin.reporting".equals(call.getArgument(1))));
            scenario.request.setParameter("action", "report1");
            DbManageProvider2Action action = new DbManageProvider2Action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            verifyNoInteractions(scenario.reportProviderDao);
        }
    }

    @Test
    @DisplayName("should admit a caller granted only _admin.reporting write, asking it with the signed-in user and no patient")
    void shouldAdmit_whenOnlyReportingWriteIsGranted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_admin.reporting", "w", null);
        }
    }

    // ---- action parameter ----

    @Test
    @DisplayName("should answer 400 with the message and touch no entry when no action is posted")
    void shouldAnswer400_whenNoActionIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("provider1", "111|A");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(scenario.response.getErrorMessage()).isEqualTo("Missing required 'action' parameter");
            verifyNoInteractions(scenario.reportProviderDao);
        }
    }

    @ParameterizedTest(name = "action=\"{0}\" is blank: 400 and nothing is touched")
    @ValueSource(strings = {"", "  ", "\t"})
    @DisplayName("should answer 400 when the action is blank")
    void shouldAnswer400_whenTheActionIsBlank(String action) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", action);

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verifyNoInteractions(scenario.reportProviderDao);
        }
    }

    @Test
    @DisplayName("should ask the right before it looks at the action parameter")
    void shouldRefuseBeforeTheActionCheck_whenNothingIsGrantedAndNoActionIsPosted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_none", "w");
            DbManageProvider2Action action = new DbManageProvider2Action();

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    // ---- delete ----

    @Test
    @DisplayName("should remove every stored entry of the action by id")
    void shouldRemoveEveryStoredEntry_whenTheActionHasSome() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            when(scenario.reportProviderDao.findByAction("report1"))
                    .thenReturn(List.of(scenario.stored(3, "report1"), scenario.stored(5, "report1")));
            scenario.request.setParameter("action", "report1");

            new DbManageProvider2Action().execute();

            verify(scenario.reportProviderDao).remove((Object) 3);
            verify(scenario.reportProviderDao).remove((Object) 5);
        }
    }

    @Test
    @DisplayName("should look the entries up by the action exactly as posted, not trimmed")
    void shouldLookUpTheActionUntrimmed_whenItHasSurroundingSpaces() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", " report1 ");

            new DbManageProvider2Action().execute();

            verify(scenario.reportProviderDao).findByAction(" report1 ");
            verify(scenario.reportProviderDao, never()).findByAction("report1");
        }
    }

    @Test
    @DisplayName("should remove the old entries before it stores the new ones")
    void shouldRemoveBeforeItStores_whenBothHappen() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            when(scenario.reportProviderDao.findByAction("report1"))
                    .thenReturn(List.of(scenario.stored(3, "report1")));
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");

            new DbManageProvider2Action().execute();

            InOrder order = inOrder(scenario.reportProviderDao);
            order.verify(scenario.reportProviderDao).remove((Object) 3);
            order.verify(scenario.reportProviderDao).persist(any(ReportProvider.class));
        }
    }

    @Test
    @DisplayName("should remove nothing when the action has no stored entry")
    void shouldRemoveNothing_whenTheActionHasNoStoredEntry() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");

            new DbManageProvider2Action().execute();

            verify(scenario.reportProviderDao, never()).remove(any(Object.class));
            verify(scenario.reportProviderDao).persist(any(ReportProvider.class));
        }
    }

    @Test
    @DisplayName("should empty the action's list and succeed when no provider parameter is posted")
    void shouldEmptyTheList_whenNoProviderParameterIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            when(scenario.reportProviderDao.findByAction("report1"))
                    .thenReturn(List.of(scenario.stored(3, "report1")));
            scenario.request.setParameter("action", "report1");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.reportProviderDao).remove((Object) 3);
            verify(scenario.reportProviderDao, never()).persist(any(ReportProvider.class));
        }
    }

    // ---- recreate ----

    @Test
    @DisplayName("should store one active entry with the action, the provider number and the group")
    void shouldStoreOneActiveEntry_whenOneProviderIsPosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|TeamA");

            new DbManageProvider2Action().execute();

            ReportProvider rp = scenario.persisted(1).get(0);
            assertThat(rp.getAction()).isEqualTo("report1");
            assertThat(rp.getProviderNo()).isEqualTo("111");
            assertThat(rp.getStatus()).isEqualTo("A");
            assertThat(rp.getTeam()).isEqualTo("TeamA");
        }
    }

    @Test
    @DisplayName("should store the posted providers in the order they were posted")
    void shouldStoreInTheOrderPosted_whenSeveralProvidersArePosted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");
            scenario.request.setParameter("provider2", "222|B");
            scenario.request.setParameter("provider3", "333|C");

            new DbManageProvider2Action().execute();

            assertThat(scenario.persisted(3)).extracting(ReportProvider::getProviderNo)
                    .containsExactly("111", "222", "333");
            assertThat(scenario.persisted(3)).extracting(ReportProvider::getTeam)
                    .containsExactly("A", "B", "C");
        }
    }

    @Test
    @DisplayName("should split at the first bar only, keeping any later bar in the group")
    void shouldSplitAtTheFirstBar_whenTheGroupHasAnotherBar() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "222|a|b");

            new DbManageProvider2Action().execute();

            ReportProvider rp = scenario.persisted(1).get(0);
            assertThat(rp.getProviderNo()).isEqualTo("222");
            assertThat(rp.getTeam()).isEqualTo("a|b");
        }
    }

    @Test
    @DisplayName("should skip a provider value that has no bar")
    void shouldSkipTheValue_whenItHasNoBar() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "333");
            scenario.request.setParameter("provider2", "444|B");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.persisted(1)).extracting(ReportProvider::getProviderNo).containsExactly("444");
        }
    }

    @Test
    @DisplayName("should store an entry with an empty provider number when the value starts with a bar")
    void shouldStoreAnEmptyProviderNumber_whenTheValueStartsWithABar() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "|G");

            new DbManageProvider2Action().execute();

            ReportProvider rp = scenario.persisted(1).get(0);
            assertThat(rp.getProviderNo()).isEmpty();
            assertThat(rp.getTeam()).isEqualTo("G");
        }
    }

    @Test
    @DisplayName("should store an entry with an empty group when the value ends with a bar")
    void shouldStoreAnEmptyGroup_whenTheValueEndsWithABar() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|");

            new DbManageProvider2Action().execute();

            ReportProvider rp = scenario.persisted(1).get(0);
            assertThat(rp.getProviderNo()).isEqualTo("111");
            assertThat(rp.getTeam()).isEmpty();
        }
    }

    @Test
    @DisplayName("should keep spaces around the provider number and the group exactly as posted")
    void shouldKeepTheSpaces_whenTheValueIsPadded() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", " 111 | A ");

            new DbManageProvider2Action().execute();

            ReportProvider rp = scenario.persisted(1).get(0);
            assertThat(rp.getProviderNo()).isEqualTo(" 111 ");
            assertThat(rp.getTeam()).isEqualTo(" A ");
        }
    }

    @Test
    @DisplayName("should store each entry and hand the view the action exactly as posted, not trimmed")
    void shouldKeepThePaddedAction_whenItIsStoredAndHandedToTheView() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", " report1 ");
            scenario.request.setParameter("provider1", "111|A");

            new DbManageProvider2Action().execute();

            assertThat(scenario.persisted(1).get(0).getAction()).isEqualTo(" report1 ");
            assertThat(scenario.request.getAttribute("action")).isEqualTo(" report1 ");
        }
    }

    @Test
    @DisplayName("should skip a listed provider parameter that has no value")
    void shouldSkipTheParameter_whenItIsListedButHasNoValue() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");
            scenario.request.setParameter("provider2", "222|B");
            MockHttpServletRequest spy = spy(scenario.request);
            doReturn(null).when(spy).getParameter("provider1");
            scenario.servletContext.when(ServletActionContext::getRequest).thenReturn(spy);

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.persisted(1)).extracting(ReportProvider::getProviderNo).containsExactly("222");
        }
    }

    @ParameterizedTest(name = "a parameter named \"{0}\" is not read")
    @ValueSource(strings = {"prov1", "Provider1", "providr"})
    @DisplayName("should skip a parameter whose name does not contain provider in lower case")
    void shouldSkipTheParameter_whenItsNameDoesNotContainProvider(String name) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter(name, "111|A");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.reportProviderDao, never()).persist(any(ReportProvider.class));
        }
    }

    @ParameterizedTest(name = "a parameter named \"{0}\" is read")
    @ValueSource(strings = {"provider", "myprovider2", "providerX"})
    @DisplayName("should read a parameter whose name contains provider anywhere")
    void shouldReadTheParameter_whenItsNameContainsProvider(String name) throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter(name, "111|A");

            new DbManageProvider2Action().execute();

            assertThat(scenario.persisted(1)).extracting(ReportProvider::getProviderNo).containsExactly("111");
        }
    }

    @Test
    @DisplayName("should read the first value when a provider parameter is posted twice")
    void shouldReadTheFirstValue_whenAProviderParameterIsPostedTwice() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");
            scenario.request.addParameter("provider1", "111|A");
            scenario.request.addParameter("provider1", "222|B");

            new DbManageProvider2Action().execute();

            assertThat(scenario.persisted(1)).extracting(ReportProvider::getProviderNo).containsExactly("111");
        }
    }

    // ---- result and failures ----

    @Test
    @DisplayName("should succeed and hand the action to the view as a request attribute")
    void shouldSucceedAndSetTheActionAttribute_whenTheReplaceWorks() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            scenario.request.setParameter("action", "report1");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("action")).isEqualTo("report1");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    @Test
    @DisplayName("should answer 500 and set no attribute when the stored entries cannot be read")
    void shouldAnswer500_whenTheStoredEntriesCannotBeRead() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            when(scenario.reportProviderDao.findByAction("report1")).thenThrow(new IllegalStateException("db"));
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(scenario.response.getErrorMessage()).isEqualTo("Failed to update report providers");
            assertThat(scenario.request.getAttribute("action")).isNull();
            verify(scenario.reportProviderDao, never()).persist(any(ReportProvider.class));
        }
    }

    @Test
    @DisplayName("should answer 500 and store nothing when removing an entry fails")
    void shouldAnswer500_whenRemovingAnEntryFails() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            when(scenario.reportProviderDao.findByAction("report1"))
                    .thenReturn(List.of(scenario.stored(3, "report1")));
            doThrow(new IllegalStateException("db")).when(scenario.reportProviderDao).remove((Object) 3);
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(scenario.request.getAttribute("action")).isNull();
            verify(scenario.reportProviderDao, never()).persist(any(ReportProvider.class));
        }
    }

    @Test
    @DisplayName("should log the failure at ERROR with the action named when the replace fails")
    void shouldLogTheFailureWithTheAction_whenTheReplaceFails() throws Exception {
        try (Scenario scenario = new Scenario("POST");
                LogCapture logs = LogCapture.forLogger(DbManageProvider2Action.class)) {
            scenario.grantOnly("_admin.reporting", "w");
            when(scenario.reportProviderDao.findByAction("report1")).thenThrow(new IllegalStateException("db"));
            scenario.request.setParameter("action", "report1");

            new DbManageProvider2Action().execute();

            assertThat(logs.events()).hasSize(1);
            assertThat(logs.events().get(0).getLevel()).isEqualTo(Level.ERROR);
            assertThat(logs.messages().get(0)).contains("action=report1");
        }
    }

    @Test
    @DisplayName("should write the posted action into the failure log as it came, line breaks included")
    void shouldLogTheActionRaw_whenItHasALineBreak() throws Exception {
        try (Scenario scenario = new Scenario("POST");
                LogCapture logs = LogCapture.forLogger(DbManageProvider2Action.class)) {
            scenario.grantOnly("_admin.reporting", "w");
            when(scenario.reportProviderDao.findByAction("report1\nFAKE forged line"))
                    .thenThrow(new IllegalStateException("db"));
            scenario.request.setParameter("action", "report1\nFAKE forged line");

            new DbManageProvider2Action().execute();

            assertThat(logs.messages()).hasSize(1);
            assertThat(logs.messages().get(0)).contains("action=report1\nFAKE forged line");
        }
    }

    @Test
    @DisplayName("should answer 500 and keep the earlier removals when storing an entry fails")
    void shouldAnswer500AndKeepTheRemovals_whenStoringAnEntryFails() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.reporting", "w");
            when(scenario.reportProviderDao.findByAction("report1"))
                    .thenReturn(List.of(scenario.stored(3, "report1")));
            doThrow(new IllegalStateException("db")).when(scenario.reportProviderDao).persist(any(ReportProvider.class));
            scenario.request.setParameter("action", "report1");
            scenario.request.setParameter("provider1", "111|A");

            String result = new DbManageProvider2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(scenario.response.getErrorMessage()).isEqualTo("Failed to update report providers");
            assertThat(scenario.request.getAttribute("action")).isNull();
            verify(scenario.reportProviderDao).remove((Object) 3);
        }
    }
}
