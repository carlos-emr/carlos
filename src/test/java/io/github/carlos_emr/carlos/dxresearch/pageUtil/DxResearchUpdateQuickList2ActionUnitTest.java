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
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.Icd10Dao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.Collection;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the diagnosis quick-list editor action
 * ({@code oscarResearch/oscarDxResearch/dxResearchUpdateQuickList}): POST only, the
 * {@code _dxresearch} write check, the {@code forward} dispatch (add, remove, anything else), what
 * is saved for each code and what is removed.
 *
 * <p>The action reads the security manager into a static field when it is first loaded, so this
 * class binds one set of mocks for the whole class (reset before each test).</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("dxResearchUpdateQuickList2Action: method, privilege, dispatch, add and remove")
class DxResearchUpdateQuickList2ActionUnitTest {

    private static final SecurityInfoManager SECURITY_INFO_MANAGER = mock(SecurityInfoManager.class);
    private static final QuickListDao QUICK_LIST_DAO = mock(QuickListDao.class);
    private static final Icd9Dao ICD9_DAO = mock(Icd9Dao.class);
    private static final Icd10Dao ICD10_DAO = mock(Icd10Dao.class);
    private static MockedStatic<SpringUtils> springUtils;

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private MockedStatic<ServletActionContext> servletContext;
    private MockedStatic<LoggedInInfo> loggedInInfoStatic;

    @BeforeAll
    static void bindSpringBeans() {
        springUtils = mockStatic(SpringUtils.class);
        springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(SECURITY_INFO_MANAGER);
        springUtils.when(() -> SpringUtils.getBean(QuickListDao.class)).thenReturn(QUICK_LIST_DAO);
        springUtils.when(() -> SpringUtils.getBean(Icd9Dao.class)).thenReturn(ICD9_DAO);
        springUtils.when(() -> SpringUtils.getBean(Icd10Dao.class)).thenReturn(ICD10_DAO);
    }

    @AfterAll
    static void releaseSpringBeans() {
        springUtils.close();
    }

    @BeforeEach
    void setUp() {
        reset(SECURITY_INFO_MANAGER, QUICK_LIST_DAO, ICD9_DAO, ICD10_DAO);
        request.setMethod("POST");
        request.getSession().setAttribute("user", "u1");
        servletContext = mockStatic(ServletActionContext.class);
        servletContext.when(ServletActionContext::getRequest).thenReturn(request);
        servletContext.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        when(SECURITY_INFO_MANAGER.hasPrivilege(loggedInInfo, "_dxresearch", "w", null)).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoStatic.close();
        servletContext.close();
    }

    /** The action with the message lookup replaced by the key and its arguments: the real one needs a running Struts context. */
    private static dxResearchUpdateQuickList2Action action(String forward, String name) {
        dxResearchUpdateQuickList2Action action = new dxResearchUpdateQuickList2Action() {
            @Override
            public String getText(String key, String[] args) {
                return key + ":" + String.join(",", args);
            }
        };
        action.setForward(forward);
        action.setQuickListName(name);
        action.setSelectedCodingSystem("icd9");
        return action;
    }

    private static QuickList quickListRow(int id) {
        QuickList row = new QuickList();
        row.setId(id);
        return row;
    }

    @ParameterizedTest(name = "a {0} request is answered 405 before anything is asked or changed")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should answer 405 and touch nothing when the request is not a POST")
    void shouldAnswer405_whenTheRequestIsNotAPost(String method) throws Exception {
        request.setMethod(method);

        String result = action("add", "heart").execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verifyNoInteractions(SECURITY_INFO_MANAGER, QUICK_LIST_DAO, ICD9_DAO);
    }

    @Test
    @DisplayName("should accept a lower-case post, because the method is compared ignoring case")
    void shouldAcceptALowerCasePost_asTheMethodIsComparedIgnoringCase() throws Exception {
        request.setMethod("post");
        doReturn(new Icd9()).when(ICD9_DAO).findByCodingSystem("250");
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem("heart", "250", "icd9")).thenReturn(List.of());
        dxResearchUpdateQuickList2Action action = action("add", "heart");
        action.setXml_research1("250");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(QUICK_LIST_DAO).persist(any(QuickList.class));
    }

    @Test
    @DisplayName("should refuse naming _dxresearch w and touch nothing when the write privilege is missing")
    void shouldRefuseNamingTheWritePrivilege_whenItIsMissing() {
        when(SECURITY_INFO_MANAGER.hasPrivilege(loggedInInfo, "_dxresearch", "w", null)).thenReturn(false);

        assertThatThrownBy(() -> action("add", "heart").execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_dxresearch w)");
        verifyNoInteractions(QUICK_LIST_DAO, ICD9_DAO);
    }

    @Test
    @DisplayName("should answer failure and touch nothing when no forward is given")
    void shouldAnswerFailure_whenNoForwardIsGiven() throws Exception {
        String result = action(null, "heart").execute();

        assertThat(result).isEqualTo("failure");
        verifyNoInteractions(QUICK_LIST_DAO, ICD9_DAO);
    }

    @ParameterizedTest(name = "quick list name [{0}] is answered failure")
    @NullAndEmptySource
    @DisplayName("should answer failure and touch nothing when the quick list name is missing or empty")
    void shouldAnswerFailure_whenTheQuickListNameIsMissingOrEmpty(String name) throws Exception {
        dxResearchUpdateQuickList2Action action = action("add", name);
        action.setXml_research1("250");

        String result = action.execute();

        assertThat(result).isEqualTo("failure");
        verifyNoInteractions(QUICK_LIST_DAO, ICD9_DAO);
    }

    @ParameterizedTest(name = "forward=\"{0}\" does nothing")
    @ValueSource(strings = {"", "view", "Add", "REMOVE", "removed"})
    @DisplayName("should answer success and change nothing when forward is not exactly add or remove")
    void shouldAnswerSuccessAndChangeNothing_whenForwardIsNotExactlyAddOrRemove(String forward) throws Exception {
        dxResearchUpdateQuickList2Action action = action(forward, "heart");
        action.setXml_research1("250");
        action.setQuickListItems(new String[]{"icd9,250"});

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(QUICK_LIST_DAO, ICD9_DAO);
    }

    @Test
    @DisplayName("should save a quick list row with the name, code, system and the signed-in user for a known new code")
    void shouldSaveARow_forAKnownNewCode() throws Exception {
        doReturn(new Icd9()).when(ICD10_DAO).findByCodingSystem("E11");
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem("heart", "E11", "icd10")).thenReturn(List.of());
        dxResearchUpdateQuickList2Action action = action("add", "heart");
        action.setSelectedCodingSystem("icd10");
        action.setXml_research1("E11");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        ArgumentCaptor<QuickList> saved = ArgumentCaptor.forClass(QuickList.class);
        verify(QUICK_LIST_DAO).persist(saved.capture());
        assertThat(saved.getValue().getQuickListName()).isEqualTo("heart");
        assertThat(saved.getValue().getDxResearchCode()).isEqualTo("E11");
        assertThat(saved.getValue().getCodingSystem()).isEqualTo("icd10");
        assertThat(saved.getValue().getCreatedByProvider()).isEqualTo("u1");
    }

    @Test
    @DisplayName("should save each filled slot once and look up no empty or missing slot")
    void shouldSaveEachFilledSlotOnce_andSkipEmptyOnes() throws Exception {
        doReturn(new Icd9()).when(ICD9_DAO).findByCodingSystem(any());
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem(any(), any(), any())).thenReturn(List.of());
        dxResearchUpdateQuickList2Action action = action("add", "heart");
        action.setXml_research1("250");
        action.setXml_research2("");
        action.setXml_research3(null);
        action.setXml_research4("401");
        action.setXml_research5("428");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(ICD9_DAO, times(3)).findByCodingSystem(any());
        verify(ICD9_DAO).findByCodingSystem("250");
        verify(ICD9_DAO).findByCodingSystem("401");
        verify(ICD9_DAO).findByCodingSystem("428");
        verify(QUICK_LIST_DAO, times(3)).persist(any(QuickList.class));
    }

    @Test
    @DisplayName("should save nothing and still succeed when the code is already on the list")
    void shouldSaveNothing_whenTheCodeIsAlreadyOnTheList() throws Exception {
        doReturn(new Icd9()).when(ICD9_DAO).findByCodingSystem("250");
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem("heart", "250", "icd9"))
                .thenReturn(List.of(quickListRow(4)));
        dxResearchUpdateQuickList2Action action = action("add", "heart");
        action.setXml_research1("250");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(QUICK_LIST_DAO, never()).persist(any(QuickList.class));
    }

    @Test
    @DisplayName("should answer failure with an action error and save nothing for an unknown code")
    void shouldAnswerFailureWithAnError_forAnUnknownCode() throws Exception {
        when(ICD9_DAO.findByCodingSystem("NOPE")).thenReturn(null);
        dxResearchUpdateQuickList2Action action = action("add", "heart");
        action.setXml_research1("NOPE");

        String result = action.execute();

        assertThat(result).isEqualTo("failure");
        assertThat(((Collection<?>) request.getAttribute("actionErrors")).stream().map(String::valueOf).toList())
                .containsExactly("errors.codeNotFound:NOPE,icd9");
        verify(QUICK_LIST_DAO, never()).persist(any(QuickList.class));
    }

    @Test
    @DisplayName("should save the known code and answer failure when another code in the same request is unknown")
    void shouldSaveTheKnownCode_whenAnotherCodeInTheRequestIsUnknown() throws Exception {
        // Pins the action as it is: each code is checked and saved as it is reached, so one
        // unknown code fails the request after the codes before it have been saved.
        doReturn(new Icd9()).when(ICD9_DAO).findByCodingSystem("250");
        when(ICD9_DAO.findByCodingSystem("NOPE")).thenReturn(null);
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem(any(), any(), any())).thenReturn(List.of());
        dxResearchUpdateQuickList2Action action = action("add", "heart");
        action.setXml_research1("250");
        action.setXml_research2("NOPE");

        String result = action.execute();

        assertThat(result).isEqualTo("failure");
        verify(QUICK_LIST_DAO, times(1)).persist(any(QuickList.class));
        assertThat((Collection<?>) request.getAttribute("actionErrors")).hasSize(1);
    }

    @Test
    @DisplayName("should go on to save a known code and answer failure when an unknown code comes first")
    void shouldSaveTheKnownCode_whenTheUnknownCodeComesFirst() throws Exception {
        // Pins the action as it is: an unknown code is reported and the loop goes on to the codes after it.
        doReturn(new Icd9()).when(ICD9_DAO).findByCodingSystem("250");
        when(ICD9_DAO.findByCodingSystem("NOPE")).thenReturn(null);
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem(any(), any(), any())).thenReturn(List.of());
        dxResearchUpdateQuickList2Action action = action("add", "heart");
        action.setXml_research1("NOPE");
        action.setXml_research2("250");

        String result = action.execute();

        assertThat(result).isEqualTo("failure");
        ArgumentCaptor<QuickList> saved = ArgumentCaptor.forClass(QuickList.class);
        verify(QUICK_LIST_DAO, times(1)).persist(saved.capture());
        assertThat(saved.getValue().getDxResearchCode()).isEqualTo("250");
        assertThat(((Collection<?>) request.getAttribute("actionErrors")).stream().map(String::valueOf).toList())
                .containsExactly("errors.codeNotFound:NOPE,icd9");
    }

    @Test
    @DisplayName("should remove every row found for each item, reading the item as code system then code")
    void shouldRemoveEveryRowFound_forEachItem() throws Exception {
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem("heart", "250", "icd9"))
                .thenReturn(List.of(quickListRow(4), quickListRow(5)));
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem("heart", "E11", "icd10"))
                .thenReturn(List.of(quickListRow(9)));
        dxResearchUpdateQuickList2Action action = action("remove", "heart");
        action.setQuickListItems(new String[]{"icd9,250", "icd10,E11"});

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(QUICK_LIST_DAO).remove((Object) 4);
        verify(QUICK_LIST_DAO).remove((Object) 5);
        verify(QUICK_LIST_DAO).remove((Object) 9);
        verify(QUICK_LIST_DAO, never()).persist(any(QuickList.class));
        verifyNoInteractions(ICD9_DAO);
    }

    @Test
    @DisplayName("should succeed and remove nothing when no items are sent")
    void shouldSucceedAndRemoveNothing_whenNoItemsAreSent() throws Exception {
        String result = action("remove", "heart").execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(QUICK_LIST_DAO);
    }

    @Test
    @DisplayName("should succeed and remove nothing when the item matches no row")
    void shouldSucceedAndRemoveNothing_whenTheItemMatchesNoRow() throws Exception {
        when(QUICK_LIST_DAO.findByNameResearchCodeAndCodingSystem("heart", "250", "icd9")).thenReturn(List.of());
        dxResearchUpdateQuickList2Action action = action("remove", "heart");
        action.setQuickListItems(new String[]{"icd9,250"});

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(QUICK_LIST_DAO, never()).remove((Object) any());
    }
}
