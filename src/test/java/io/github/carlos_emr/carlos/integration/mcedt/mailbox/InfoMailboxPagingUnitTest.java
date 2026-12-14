/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class InfoMailboxPagingUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @CsvSource({",UPLOADED,5,1", "UPLOADED,uploaded,4,4", "UPLOADED,DOWNLOADABLE,3,1",
            "UPLOADED,UPLOADED,0,1", "UPLOADED,'',2,1", "'','',2,2", "UPLOADED,UPLOADED,,1"})
    void shouldRequestTheRightPageWhenStatusChanges(String previous, String submitted, Integer page, int expected)
            throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        var request = new MockHttpServletRequest();
        var session = request.getSession();
        session.setAttribute("resourceStatus", previous);
        session.setAttribute("resourceTypeList", new TypeListResult());
        var other = new Detail();
        session.setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, other);
        var delegate = mock(EDTDelegate.class);
        ResourceStatus status = submitted.isEmpty() ? null : ResourceStatus.valueOf(submitted.toUpperCase(java.util.Locale.ROOT));
        var reply = new Detail();
        reply.setResultSize(BigInteger.TEN);
        when(delegate.list(null, status, BigInteger.valueOf(expected))).thenReturn(reply);
        try (var servlet = mockStatic(ServletActionContext.class);
             var factory = mockStatic(DelegateFactory.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("sent")).thenReturn(delegate);
            var action = new Info2Action();
            action.setServiceIdSent("sent");
            action.setPageNo(page);
            action.setStatus(submitted);
            action.changeDisplay();
            verify(delegate).list(null, status, BigInteger.valueOf(expected));
            assertThat(action.getPageNo()).isEqualTo(expected);
            assertThat(session.getAttribute("resourceStatus")).isEqualTo(status == null ? "" : status.name());
            assertThat(session.getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST)).isSameAs(other);
            assertThat(session.getAttribute("resultSize")).isEqualTo(BigInteger.TEN);
        }
    }
}
