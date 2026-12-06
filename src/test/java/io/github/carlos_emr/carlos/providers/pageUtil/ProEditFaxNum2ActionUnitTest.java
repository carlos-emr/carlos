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

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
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
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProEditFaxNum2Action}, the route that stores the signed-in provider's own
 * fax number.
 *
 * <p>The route changes state, its only caller posts a form, and CSRFGuard does not validate GET,
 * so every method but POST is refused with 405 and {@code Allow: POST} before the privilege check
 * and before anything is stored. A POST needs {@code _pref} write, acts on the logged-in provider
 * only, and stores a number only when one was sent.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("ProEditFaxNum2Action method, privilege and store rules")
class ProEditFaxNum2ActionUnitTest {

    private static final String PROVIDER_NO = "999998";

    @ParameterizedTest
    // "post" is not POST: HTTP method names are case-sensitive.
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "post"})
    @DisplayName("should answer 405 with Allow POST and touch nothing when the method is not POST")
    void shouldAnswer405AndTouchNothing_whenMethodIsNotPost(String method) throws Exception {
        try (Scenario scenario = new Scenario(method, true, PROVIDER_NO)) {
            // A number is present, so a missing method gate would store it.
            scenario.action.setFaxNumber("5550100");

            String result = scenario.action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(scenario.securityInfoManager, scenario.propertyDao);
        }
    }

    @Test
    @DisplayName("should throw the paren-form SecurityException and store nothing when _pref write is missing")
    void shouldThrowSecurityException_whenPostLacksPrefWrite() throws Exception {
        try (Scenario scenario = new Scenario("POST", false, PROVIDER_NO)) {
            scenario.action.setFaxNumber("5550100");

            assertThatThrownBy(scenario.action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_pref)");

            verify(scenario.securityInfoManager)
                    .hasPrivilege(any(LoggedInInfo.class), eq("_pref"), eq("w"), nullable(String.class));
            verifyNoInteractions(scenario.propertyDao);
        }
    }

    @Test
    @DisplayName("should eject and store nothing when no provider number is logged in")
    void shouldEject_whenNoProviderNumberIsLoggedIn() throws Exception {
        try (Scenario scenario = new Scenario("POST", true, null)) {
            scenario.action.setFaxNumber("5550100");

            String result = scenario.action.execute();

            assertThat(result).isEqualTo("eject");
            verifyNoInteractions(scenario.propertyDao);
        }
    }

    @Test
    @DisplayName("should store a new faxnumber property for the logged-in provider on a POST with a number")
    void shouldStoreNewProperty_whenPostCarriesFaxNumber() throws Exception {
        try (Scenario scenario = new Scenario("POST", true, PROVIDER_NO)) {
            scenario.action.setFaxNumber("5550100");

            String result = scenario.action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("status")).isEqualTo("complete");
            ArgumentCaptor<Property> stored = ArgumentCaptor.forClass(Property.class);
            verify(scenario.propertyDao).persist(stored.capture());
            assertThat(stored.getValue().getName()).isEqualTo("faxnumber");
            assertThat(stored.getValue().getValue()).isEqualTo("5550100");
            assertThat(stored.getValue().getProviderNo()).isEqualTo(PROVIDER_NO);
        }
    }

    @Test
    @DisplayName("should update the existing faxnumber property instead of adding another on a POST")
    void shouldUpdateExistingProperty_whenPostCarriesFaxNumber() throws Exception {
        try (Scenario scenario = new Scenario("POST", true, PROVIDER_NO)) {
            Property existing = new Property();
            existing.setName("faxnumber");
            existing.setValue("4165550000");
            existing.setProviderNo(PROVIDER_NO);
            when(scenario.propertyDao.findByNameAndProvider("faxnumber", PROVIDER_NO))
                    .thenReturn(List.of(existing));
            scenario.action.setFaxNumber("5550100");

            String result = scenario.action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(existing.getValue()).isEqualTo("5550100");
            verify(scenario.propertyDao).merge(existing);
            verify(scenario.propertyDao, never()).persist(any(Property.class));
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("should answer the error page and store nothing when a POST sends no fax number")
    void shouldAnswerError_whenPostSendsNoFaxNumber(String faxNumber) throws Exception {
        try (Scenario scenario = new Scenario("POST", true, PROVIDER_NO)) {
            scenario.action.setFaxNumber(faxNumber);

            String result = scenario.action.execute();

            assertThat(result).isEqualTo(ActionSupport.ERROR);
            assertThat(scenario.request.getAttribute("status")).isNull();
            verify(scenario.propertyDao, never()).persist(any(Property.class));
            verify(scenario.propertyDao, never()).merge(any(Property.class));
        }
    }

    /** One request, one action and its mocks; the static mocks live until it is closed. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final PropertyDao propertyDao = mock(PropertyDao.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfo = mockStatic(LoggedInInfo.class);
        final ProEditFaxNum2Action action;

        Scenario(String method, boolean grantPrefWrite, String providerNo) {
            request.setMethod(method);
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(any(Class.class))).thenAnswer(invocation -> {
                Class<?> beanType = invocation.getArgument(0);
                if (beanType.equals(SecurityInfoManager.class)) {
                    return securityInfoManager;
                }
                if (beanType.equals(PropertyDao.class)) {
                    return propertyDao;
                }
                if (beanType.equals(ClinicDAO.class)) {
                    return mock(ClinicDAO.class);
                }
                return mock(beanType);
            });
            LoggedInInfo session = mock(LoggedInInfo.class);
            when(session.getLoggedInProviderNo()).thenReturn(providerNo);
            loggedInInfo.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(session);
            when(securityInfoManager.hasPrivilege(
                    any(LoggedInInfo.class), eq("_pref"), eq("w"), nullable(String.class)))
                    .thenReturn(grantPrefWrite);
            action = new ProEditFaxNum2Action();
        }

        @Override
        public void close() {
            loggedInInfo.close();
            springUtils.close();
            servletContext.close();
        }
    }
}
