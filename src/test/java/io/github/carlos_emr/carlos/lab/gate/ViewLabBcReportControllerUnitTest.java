/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.lab.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("lab")
class ViewLabBcReportControllerUnitTest extends CarlosUnitTestBase {
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private LoggedInInfo info;

    @BeforeEach
    void prepareRequest() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        info = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(info), eq("_lab"), eq("w"), isNull())).thenReturn(true);
    }

    private String execute() throws Exception {
        try (MockedStatic<CurrentRequest> servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            return newController(ViewLabBcReportController.class).execute();
        }
    }

    @Test
    void shouldRejectReadOnlyStaff_whenPostingNotes() {
        request.setMethod("POST");
        request.setParameter("cmd_save", "Save");
        request.setParameter("pid", "42");
        when(security.hasPrivilege(info, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_lab", "w", null)).thenReturn(false);
        assertThatThrownBy(this::execute).isInstanceOf(SecurityException.class);
        verify(security).hasPrivilege(info, "_lab", "w", null);
    }

    @Test
    void shouldRequirePostAndLabWrite_whenSavingNotes() throws Exception {
        request.setParameter("cmd_save", "Save");
        request.setParameter("pid", "42");
        var links = createAndRegisterMock(Hl7LinkDao.class);
        var link = mock(Hl7Link.class);
        when(link.getDemographicNo()).thenReturn(0);
        when(links.find(42)).thenReturn(link);
        request.setMethod("GET");
        assertThat(execute()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        response = new MockHttpServletResponse();
        request.setMethod("POST");
        assertThat(execute()).isEqualTo("success");
    }
}
