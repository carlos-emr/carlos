/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.util.List;
import javax.xml.datatype.DatatypeFactory;
import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
class DownloadMailboxSessionUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldRestoreDownloadRowsAndServiceResults_whenTheSessionIsPassivated() throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        var request = new MockHttpServletRequest();
        request.setParameter("method", "changeDisplay");
        var delegate = mock(EDTDelegate.class);
        var reply = new Detail();
        reply.setResultSize(BigInteger.TWO);
        var row = new DetailData();
        var calendars = DatatypeFactory.newDefaultInstance();
        row.setCreateTimestamp(calendars.newXMLGregorianCalendar("2026-08-07T12:34:56.123456-04:00"));
        row.setModifyTimestamp(calendars.newXMLGregorianCalendar("2026-08-08"));
        row.setResourceID(new BigInteger("4294967306"));
        row.setDescription("Synthetic document");
        row.setStatus(ResourceStatus.DOWNLOADABLE);
        var receipt = new CommonResult();
        receipt.setCode("OK");
        receipt.setMsg("Synthetic receipt");
        row.setResult(receipt);
        reply.getData().add(row);
        reply.getData().add(new DetailData());
        when(delegate.list(null, ResourceStatus.DOWNLOADABLE, null)).thenReturn(reply);
        when(delegate.getTypeList()).thenReturn(new TypeListResult());

        try (var factory = mockStatic(DelegateFactory.class);
             var security = mockStatic(McedtSecurity.class)) {
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("000123")).thenReturn(delegate);
            var action = new DownloadController();
            DownloadForm form = new DownloadForm();
            form.setServiceId("000123");
            assertThat(action.execute(request, form, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
            security.verify(() -> McedtSecurity.requireRead(request));
        }

        var session = (MockHttpSession) request.getSession();
        var restored = new MockHttpSession();
        restored.deserializeState(SerializationUtils.roundtrip(session.serializeState()));
        var rows = (List<?>) restored.getAttribute("resourceListDL");
        assertThat(rows).hasSize(2);
        var first = (DetailDataCustom) rows.get(0);
        assertThat(first.getResourceID()).isEqualTo(row.getResourceID());
        assertThat(first.getServiceId()).isEqualTo("000123");
        assertThat(first.getDescription()).isEqualTo(row.getDescription());
        assertThat(first.getStatus()).isEqualTo(ResourceStatus.DOWNLOADABLE);
        assertThat(first.getCreateTimestamp().toXMLFormat()).isEqualTo(row.getCreateTimestamp().toXMLFormat());
        assertThat(first.getModifyTimestamp().toXMLFormat()).isEqualTo(row.getModifyTimestamp().toXMLFormat());
        assertThat(first.getResult().getCode()).isEqualTo(receipt.getCode());
        assertThat(first.getResult().getMsg()).isEqualTo(receipt.getMsg());
        var empty = (DetailDataCustom) rows.get(1);
        assertThat(empty.getCreateTimestamp()).isNull();
        assertThat(empty.getModifyTimestamp()).isNull();
        assertThat(empty.getResult()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"missing, ''", "denied, Synthetic refusal", "failed, Synthetic transport failure"})
    void shouldClearPreviousDownloadRows_whenTheServiceReturnsNoList(String response, String message) throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        var request = new MockHttpServletRequest();
        var session = request.getSession();
        session.setAttribute("resourceListDL", List.of(new DetailDataCustom()));
        session.setAttribute("resultSize", BigInteger.ONE);
        var delegate = mock(EDTDelegate.class);
        var listing = when(delegate.list(null, ResourceStatus.DOWNLOADABLE, null));
        if ("denied".equals(response)) {
            var receipt = new CommonResult();
            receipt.setMsg(message);
            var row = new DetailData();
            row.setResult(receipt);
            var denied = new Detail();
            denied.getData().add(row);
            listing.thenReturn(denied);
        } else if ("failed".equals(response)) {
            listing.thenThrow(new IllegalStateException(message));
        } else {
            listing.thenReturn(null);
        }
        when(delegate.getTypeList()).thenReturn(new TypeListResult());
        try (var factory = mockStatic(DelegateFactory.class)) {
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("000123")).thenReturn(delegate);
            var action = new DownloadController();
            DownloadForm form = new DownloadForm();
            PageMessages messages = PageRequests.messages();
            form.setServiceId("000123");
            assertThat(action.changeDisplay(request, form, messages)).isEqualTo(PageSupport.SUCCESS);
            assertThat(messages.errors()).containsExactlyElementsOf(message.isEmpty() ? List.of() : List.of("Unable to load resource list: " + message));
        }
        assertThat((List<?>) session.getAttribute("resourceListDL")).isEmpty();
        assertThat(session.getAttribute("resultSize")).isNull();
    }
}
