/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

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
    void shouldRequestTheRightPage_whenStatusChanges(String previous, String submitted, Integer page, int expected)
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
        try (var utils = mockStatic(ActionUtils.class);
             var factory = mockStatic(DelegateFactory.class)) {
            utils.when(ActionUtils::getDefaultServiceId).thenReturn("sent");
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("sent")).thenReturn(delegate);
            var action = new InfoController();
            InfoForm form = new InfoForm();
            form.setServiceIdSent("sent");
            form.setPageNo(page);
            form.setStatus(submitted);
            action.changeDisplay(request, form, new ExtendedModelMap(), PageRequests.messages());
            verify(delegate).list(null, status, BigInteger.valueOf(expected));
            assertThat(form.getPageNo()).isEqualTo(expected);
            assertThat(session.getAttribute("resourceStatus")).isEqualTo(status == null ? "" : status.name());
            assertThat(session.getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST)).isSameAs(other);
            assertThat(session.getAttribute("resultSize")).isEqualTo(BigInteger.TEN);
        }
    }

    @org.junit.jupiter.api.Test
    void shouldResetPageAndKeepRequestResults_whenServiceOrTypeChangesInAnotherTab() throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        var first = new MockHttpServletRequest();
        var second = new MockHttpServletRequest();
        second.setSession(first.getSession());
        first.getSession().setAttribute("resourceStatus", "UPLOADED");
        first.getSession().setAttribute("resourceTypeList", new TypeListResult());
        var initial = mock(EDTDelegate.class);
        var next = mock(EDTDelegate.class);
        var reply = new Detail();
        reply.setResultSize(BigInteger.TEN);
        var later = new Detail();
        later.setResultSize(BigInteger.TWO);
        when(initial.list("X", ResourceStatus.UPLOADED, BigInteger.ONE)).thenReturn(reply);
        when(next.list("X", ResourceStatus.UPLOADED, BigInteger.ONE)).thenReturn(later);
        try (var utils = mockStatic(ActionUtils.class);
             var factory = mockStatic(DelegateFactory.class)) {
            utils.when(ActionUtils::getDefaultServiceId).thenReturn("sent");
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("sent")).thenReturn(initial);
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("other")).thenReturn(next);
            var byType = new InfoController();
            InfoForm form = new InfoForm();
            form.setPageNo(4);
            form.setServiceIdSent("sent");
            form.setResourceType("X");
            form.setStatus("UPLOADED");
            byType.changeDisplay(first, form, new ExtendedModelMap(), PageRequests.messages());
            var byService = new InfoController();
            InfoForm byServiceForm = new InfoForm();
            byServiceForm.setPageNo(4);
            byServiceForm.setServiceIdSent("other");
            byServiceForm.setResourceType("X");
            byServiceForm.setStatus("UPLOADED");
            byService.changeDisplay(second, byServiceForm, new ExtendedModelMap(), PageRequests.messages());
            verify(initial).list("X", ResourceStatus.UPLOADED, BigInteger.ONE);
            verify(next).list("X", ResourceStatus.UPLOADED, BigInteger.ONE);
            assertThat(first.getAttribute("mcedtSentPages")).isEqualTo(BigInteger.TEN);
            assertThat(second.getAttribute("mcedtSentPages")).isEqualTo(BigInteger.TWO);
            assertThat(first.getAttribute("mcedtSentRows")).isNotNull()
                    .isNotSameAs(second.getAttribute("mcedtSentRows"));
        }
    }
}
