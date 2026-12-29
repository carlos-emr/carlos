/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.util.List;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@Tag("unit")
class ResourceRefreshUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"submit", "delete", "reset", "changeDisplay"})
    void shouldRefreshTheListOnce_afterHandlingTheSelectedMethod(String method) throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.addParameter("method", method);
        BigInteger resource = new BigInteger("4294967306");
        request.addParameter("resourceId", resource.toString());
        var delegate = mock(EDTDelegate.class);
        var reply = new ResourceResult();
        when(delegate.list(null, null, null)).thenReturn(new Detail());
        when(delegate.getTypeList()).thenReturn(new TypeListResult());
        when(delegate.submit(List.of(resource))).thenReturn(reply);
        when(delegate.delete(List.of(resource))).thenReturn(reply);
        try (var servlet = mockStatic(ServletActionContext.class);
             var factory = mockStatic(DelegateFactory.class);
             var security = mockStatic(McedtSecurity.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            factory.when(DelegateFactory::getEDTDelegateInstance).thenReturn(delegate);
            var action = spy(new Resource2Action());
            doReturn("Updated").when(action).getText(anyString(), any(String[].class));

            assertThat(action.execute()).isEqualTo("success");

            verify(delegate, times("submit".equals(method) ? 1 : 0)).submit(List.of(resource));
            verify(delegate, times("delete".equals(method) ? 1 : 0)).delete(List.of(resource));
            verify(delegate).list(null, null, null);
            verify(delegate).getTypeList();
            security.verify(() -> McedtSecurity.requireRead(request));
            if (method.equals("submit") || method.equals("delete")) {
                security.verify(() -> McedtSecurity.requireWrite(request));
                security.verify(() -> McedtSecurity.requirePost(request));
            }
        }
    }
}
