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
package io.github.carlos_emr.carlos.providers.pageUtil;

import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.List;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Only authenticated, authorized POST requests may change a provider's fax number (#7110).
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("security")
@DisplayName("ProEditFaxNum2Action method gate and value check")
class ProEditFaxNum2ActionUnitTest {

    private static final String PROVIDER_NO = "999998";

    /** The outcome of one run: the action's result, the response, and the property DAO the updater used. */
    private record Run(String result, MockHttpServletRequest request, MockHttpServletResponse response,
                       PropertyDao properties, SecurityInfoManager security) {
    }

    private static Run run(String method, String value, boolean asParameter) throws Exception {
        return run(method, value, asParameter, true);
    }

    private static Run run(String method, String value, boolean asParameter, boolean loggedIn) throws Exception {
        return run(method, value, asParameter, loggedIn, List.of());
    }

    private static Run run(String method, String value, boolean asParameter, boolean loggedIn, List<Property> stored)
            throws Exception {
        return run(method, value, asParameter, loggedIn, stored, true, PROVIDER_NO);
    }

    private static Run run(String method, String value, boolean asParameter, boolean loggedIn, List<Property> stored,
                           boolean canWrite, String providerNo) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(method);
        if (asParameter && value != null) {
            request.setParameter("faxNumber", value);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        PropertyDao properties = mock(PropertyDao.class);
        when(properties.findByNameAndProvider(any(String.class), eq(PROVIDER_NO))).thenReturn(stored);

        try (MockedStatic<ServletActionContext> servlet = mockStatic(ServletActionContext.class);
             MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
             MockedStatic<LoggedInInfo> login = mockStatic(LoggedInInfo.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            spring.when(() -> SpringUtils.getBean(any(Class.class))).thenAnswer(call -> {
                Class<?> type = call.getArgument(0);
                if (type.equals(SecurityInfoManager.class)) {
                    return security;
                }
                if (type.equals(PropertyDao.class)) {
                    return properties;
                }
                if (type.equals(PlatformTransactionManager.class)) {
                    return new RecordingTransactionManager();
                }
                return mock(type);
            });
            LoggedInInfo user = mock(LoggedInInfo.class);
            when(user.getLoggedInProviderNo()).thenReturn(providerNo);
            login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(loggedIn ? user : null);
            when(security.hasPrivilege(any(LoggedInInfo.class), eq("_pref"), eq("w"), nullable(String.class)))
                    .thenReturn(canWrite);

            ProEditFaxNum2Action action = new ProEditFaxNum2Action();
            action.setFaxNumber(value);
            return new Run(action.execute(), request, response, properties, security);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should refuse a save sent by GET or HEAD with 405 before any lookup or write")
    void shouldRefuseSave_whenSentByGetOrHead(String method) throws Exception {
        Run run = run(method, "905-555-0100", true);

        assertThat(run.result()).isEqualTo(ActionSupport.NONE);
        assertThat(run.response().getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(run.response().getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(run.properties(), run.security());
    }

    @Test
    @DisplayName("should refuse any other method with the methods the route accepts")
    void shouldRefuseOtherMethods_withAllowedMethods() throws Exception {
        Run run = run("PUT", "905-555-0100", true);

        assertThat(run.result()).isEqualTo(ActionSupport.NONE);
        assertThat(run.response().getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(run.response().getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(run.properties());
    }

    @Test
    @DisplayName("should refuse a bare GET without writing anything")
    void shouldRefuseGet_whenGetCarriesNoValue() throws Exception {
        Run run = run("GET", null, false);

        assertThat(run.result()).isEqualTo(ActionSupport.NONE);
        assertThat(run.response().getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(run.request().getAttribute("status")).isNull();
        verifyNoInteractions(run.properties());
    }

    @ParameterizedTest
    @ValueSource(strings = {"<img src=x onerror=alert(1)>", "416\r\n555", "12345678901234567890123456789012345678901"})
    @DisplayName("should refuse a posted value that is not a fax number and write nothing")
    void shouldRefusePostedValue_whenMalformed(String value) throws Exception {
        Run run = run("POST", value, true);

        assertThat(run.result()).isEqualTo("phoneError");
        assertThat(run.request().getAttribute("status")).isNull();
        verify(run.properties(), Mockito.never()).persist(any());
        verify(run.properties(), Mockito.never()).merge(any());
        assertThat(run.request().getAttribute("phoneFormErrors")).isNotNull();
    }

    @Test
    @DisplayName("should send a request without a logged-in user to the login page and write nothing")
    void shouldEjectAndWriteNothing_whenNoUserIsLoggedIn() throws Exception {
        Run run = run("POST", "905-555-0100", true, false);

        assertThat(run.result()).isEqualTo("eject");
        verifyNoInteractions(run.properties(), run.security());
    }

    @ParameterizedTest
    @ValueSource(strings = {"6045550123", "(604) 555-0123", "1-604-555-0123 x22"})
    @DisplayName("should save a well-formed posted value")
    void shouldSaveTheStoredForm_forEachUsualStyle(String value) throws Exception {
        Run run = run("POST", value, true);

        assertThat(run.result()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(run.request().getAttribute("status")).isEqualTo("complete");
        var row = ArgumentCaptor.forClass(Property.class);
        verify(run.properties()).persist(row.capture());
        assertThat(row.getValue().valueAsNumber().stored())
                .isEqualTo("+16045550123" + (value.endsWith("22") ? ";ext=22" : ""));
    }

    @Test
    void shouldThrowSecurityException_whenPostLacksPrefWrite() {
        assertThatThrownBy(() -> run("POST", "905-555-0100", true, true, List.of(), false, PROVIDER_NO))
                .isInstanceOf(SecurityException.class).hasMessageContaining("_pref");
    }

    @Test
    void shouldEject_whenProviderNumberIsMissing() throws Exception {
        Run result = run("POST", "905-555-0100", true, true, List.of(), true, null);
        assertThat(result.result()).isEqualTo("eject");
        verifyNoInteractions(result.properties());
    }

    @Test
    void shouldRejectMissingParameter_withoutClearingExistingFax() throws Exception {
        Run result = run("POST", null, false);
        assertThat(result.result()).isEqualTo(ActionSupport.ERROR);
        verifyNoInteractions(result.properties());
    }

    @Test
    void shouldAcceptAnEmptyFax_whenPosted() throws Exception {
        Run result = run("POST", "", true);
        assertThat(result.result()).isEqualTo(ActionSupport.SUCCESS);
    }

    @Test
    void shouldAcceptAnExtension_whenWrittenWithItsLabel() throws Exception {
        Run result = run("POST", "604-555-0123 ext. 22", true);
        assertThat(result.result()).isEqualTo(ActionSupport.SUCCESS);
    }


    @Test
    void shouldWriteNoContactField_whenNoneWasChanged() throws Exception {
        Property first = new Property();
        first.setName("faxnumber");
        first.setValue("legacy fax");
        ReflectionTestUtils.setField(first, "id", 1);
        Property second = new Property();
        second.setName("faxnumber");
        second.setValue("6045550123");
        ReflectionTestUtils.setField(second, "id", 2);
        Run result = run("POST", "legacy fax", true, true, List.of(second, first));
        assertThat(result.result()).isEqualTo(ActionSupport.SUCCESS);
        verify(result.properties(), Mockito.never()).merge(any());
        verify(result.properties(), Mockito.never()).persist(any());
        assertThat(second.getValue()).isEqualTo("604-555-0123");
    }

    @Test
    void shouldSkipAnEarlierUnrelatedKey_whenSelectingTheEditableFax() throws Exception {
        Property unrelated = new Property("FAXNUMBER");
        unrelated.setValue("legacy");
        ReflectionTestUtils.setField(unrelated, "id", 1);
        Property fax = new Property("faxnumber");
        fax.setValue("416-555-0100");
        ReflectionTestUtils.setField(fax, "id", 2);

        Run result = run("POST", "416-555-0101", true, true, List.of(unrelated, fax));
        assertThat(result.result()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(fax.valueAsNumber().stored()).isEqualTo("+14165550101");
        assertThat(unrelated.getValue()).isEqualTo("legacy");
        verify(result.properties(), Mockito.never()).merge(unrelated);
    }

    @Test
    void shouldUpdateEveryEquivalentDuplicate_whenTheProviderChangesFax() throws Exception {
        Property first = new Property();
        first.setName("faxnumber");
        first.setValue("416-555-0100");
        ReflectionTestUtils.setField(first, "id", 1);
        Property second = new Property();
        second.setName("faxnumber");
        second.setValue("+14165550100");
        ReflectionTestUtils.setField(second, "id", 2);

        Run result = run("POST", "416-555-0101", true, true, List.of(second, first));
        assertThat(result.result()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(first.valueAsNumber().stored()).isEqualTo("+14165550101");
        assertThat(second.valueAsNumber().stored()).isEqualTo("+14165550101");
        verify(result.properties()).merge(first);
        verify(result.properties()).merge(second);
    }
}
