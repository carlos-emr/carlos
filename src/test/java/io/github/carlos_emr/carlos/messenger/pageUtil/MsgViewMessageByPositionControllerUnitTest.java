/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;
import jakarta.persistence.Query;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Patient-bound message-position navigation distinguishes absent results from database failures
 * and never resolves message identifiers for an inaccessible patient.
 *
 * @since 2026-10-24
 */
@Tag("unit")
@Tag("messenger")
@Tag("security")
class MsgViewMessageByPositionControllerUnitTest extends CarlosUnitTestBase {
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private FormsDao forms;
    private Query query;
    private MockHttpServletResponse response;
    private MockedStatic<LoggedInInfo> loginContext;
    private MockHttpServletRequest request;

    @BeforeEach
    void prepare() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("101");
        when(security.hasPrivilege(eq(login), eq("_msg"), eq("r"), nullable(String.class))).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "r", "42")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 42)).thenReturn(true);
        forms = createAndRegisterMock(FormsDao.class);
        var entityManager = mock(EntityManager.class);
        when(forms.getEntityManager()).thenReturn(entityManager);
        query = mock(Query.class);
        when(entityManager.createNativeQuery(anyString())).thenReturn(query);

        request = new MockHttpServletRequest("GET", "/messenger/ViewMessageByPosition");
        request.addParameter("demographic_no", "42");
        request.addParameter("messagePosition", "1");
        request.getSession().setAttribute("user", "101");
        request.getSession().setAttribute("msgSessionBean", new MsgSessionBean());
        response = new MockHttpServletResponse();
        loginContext = mockStatic(LoggedInInfo.class);
        loginContext.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(login);
    }

    @AfterEach
    void closeContexts() {
        loginContext.close();
    }

    @Test
    void shouldReturnNativeNumericIdentifier_whenPatientAccessIsAuthorized() throws Exception {
        when(query.getSingleResult()).thenReturn(1000000000L);

        var action = newController(MsgViewMessageByPositionController.class);
        MsgViewMessageByPositionForm form = new MsgViewMessageByPositionForm();

        assertThat(action.execute(request, response, form)).isEqualTo(redirectToMessage("1000000000"));
        assertThat(form.getMessageID()).isEqualTo("1000000000");
        verify(query).setParameter("demographic_no", "42");
        verify(query).setFirstResult(1);
        verify(query).setMaxResults(1);
    }

    @Test
    void shouldReturnQuiet404WithoutPreviousIdentifier_whenPositionHasNoMessage() throws Exception {
        when(query.getSingleResult()).thenReturn(100L).thenThrow(new NoResultException());
        var action = newController(MsgViewMessageByPositionController.class);
        MsgViewMessageByPositionForm form = new MsgViewMessageByPositionForm();
        assertThat(action.execute(request, response, form)).isEqualTo(redirectToMessage("100"));

        try (var logs = LogCapture.forLogger(MsgViewMessageByPositionController.class)) {
            assertThat(action.execute(request, response, form)).isEqualTo(PageSupport.NONE);
            assertThat(logs.messages()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(form.getMessageID()).isNull();
    }

    @Test
    void shouldReturn500_whenDatabaseLookupFails() throws Exception {
        when(query.getSingleResult()).thenThrow(new jakarta.persistence.PersistenceException("FAKE database failure"));

        assertThat(newController(MsgViewMessageByPositionController.class).execute(request, response, new MsgViewMessageByPositionForm())).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(500);
    }

    @Test
    void shouldAvoidQueryingMessageIdentifiers_whenPatientAccessIsDenied() throws Exception {
        when(security.isAllowedAccessToPatientRecord(login, 42)).thenReturn(false);

        assertThat(newController(MsgViewMessageByPositionController.class).execute(request, response, new MsgViewMessageByPositionForm())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        verifyNoInteractions(forms, query);
    }

    /** The message page, told that it was opened from the chart of the patient. */
    private static String redirectToMessage(String messageId) {
        return "redirect:/messenger/ViewMessage?messageID=" + messageId + "&from=encounter&demographic_no=42&messagePosition=1";
    }
}
