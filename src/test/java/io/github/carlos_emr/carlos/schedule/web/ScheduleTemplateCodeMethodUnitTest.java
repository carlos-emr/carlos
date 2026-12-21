/* SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.schedule.web;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
@DisplayName("Schedule template code method boundaries")
class ScheduleTemplateCodeMethodUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "post", "PoSt", "POſT"})
    @DisplayName("should reject non-POST schedule template writes before the mutation JSP")
    void shouldRejectNonPost_beforeMutationView(String method) throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        var request = new MockHttpServletRequest(method, "/schedule/templateCode");
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            for (String operation : new String[] {"Save", "Delete"}) {
                var response = new MockHttpServletResponse();
                servlet.when(ServletActionContext::getResponse).thenReturn(response);
                request.setParameter("dboperation", operation);
                assertThat(new ScheduleTemplateCodeSetting2Action().execute()).isEqualTo(ActionSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(405);
                assertThat(response.getHeader("Allow")).isEqualTo("POST");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"POST,Save", "POST,Delete", "GET,Edit", "GET,''", "HEAD,Edit"})
    @DisplayName("should preserve authorized exact-POST writes and read-only schedule views")
    void shouldPreserveAllowedMethods_whenAuthorized(String method, String operation) throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        var request = new MockHttpServletRequest(method, "/schedule/templateCode");
        var dao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao.class);
        var references = createAndRegisterMock(
                io.github.carlos_emr.carlos.schedule.workspace.ScheduleReferenceLoader.class);
        if ("Delete".equals(operation)) {
            var existing = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode.class);
            when(existing.getId()).thenReturn(23);
            when(dao.getByCode('A')).thenReturn(existing);
        }
        request.addPreferredLocale(java.util.Locale.CANADA_FRENCH);
        request.setParameter("code", "A");
        request.setParameter("color", "#00ddCC");
        request.setParameter("bookinglimit", "2");
        request.setParameter("dboperation", operation);
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new ScheduleTemplateCodeSetting2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(response.getStatus()).isEqualTo(200);
            if ("Save".equals(operation)) {
                org.mockito.Mockito.verify(dao).persist(any());
                // The Schedule Workspace's cached codes are dropped so the change shows at once.
                org.mockito.Mockito.verify(references).invalidate();
            } else if ("Delete".equals(operation)) {
                org.mockito.Mockito.verify(dao).remove(23);
                org.mockito.Mockito.verify(references).invalidate();
            } else {
                org.mockito.Mockito.verifyNoInteractions(dao);
                org.mockito.Mockito.verifyNoInteractions(references);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"#12345", "#abc;", "blue ", "white\"", "red;x", "#", "rebeccapurple", "url(x)", "#ivory"})
    void shouldRejectUnsafeColours_beforeChangingStoredTemplate(String colour) throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        var dao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao.class);
        var request = new MockHttpServletRequest("POST", "/schedule/templateCode");
        request.addPreferredLocale(java.util.Locale.CANADA);
        request.setParameter("code", "A");
        request.setParameter("color", colour);
        request.setParameter("bookinglimit", "2");
        request.setParameter("dboperation", "Save");
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new ScheduleTemplateCodeSetting2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(request.getAttribute("colourRefused")).isEqualTo(Boolean.TRUE);
            org.mockito.Mockito.verifyNoInteractions(dao);
        }
    }

    /** The form's hint offers names, and the Ontario seed stores bare hex and "green". */
    @ParameterizedTest
    @CsvSource({"ivory,ivory", "green,green", "EED2EE,#EED2EE", "FFF68F,#FFF68F", "#1b2c3d,#1b2c3d", "#abc,#abc", "'',''"})
    void shouldStoreLegacyAndNamedColours_withHexNormalized(String colour, String stored) throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        var dao = createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.schedule.workspace.ScheduleReferenceLoader.class);
        var request = new MockHttpServletRequest("POST", "/schedule/templateCode");
        request.setParameter("code", "A");
        request.setParameter("color", colour);
        request.setParameter("bookinglimit", "2");
        request.setParameter("dboperation", "Save");
        var response = new MockHttpServletResponse();
        var saved = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode.class);
        try (var servlet = mockStatic(ServletActionContext.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            assertThat(new ScheduleTemplateCodeSetting2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(response.getStatus()).isEqualTo(200);
            org.mockito.Mockito.verify(dao).persist(saved.capture());
        }
        assertThat(saved.getValue().getColor()).isEqualTo(stored);
    }
}
