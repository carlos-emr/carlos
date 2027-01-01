/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.ResourceFilterForm;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The Sent tab with a stand-in for the Ministry's service. */
@Tag("unit")
@Tag("mcedt")
class SentFilesControllerUnitTest extends CarlosUnitTestBase {

    private static final ResourceFilterForm SHOWN = new ResourceFilterForm("000123", "CL", ResourceStatus.UPLOADED, 3);
    private static final BigInteger FILE_ID = BigInteger.valueOf(73);

    private final EDTDelegate service = mock(EDTDelegate.class);
    private final DelegateFactory factory = mock(DelegateFactory.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messages();

    /** The third page of the list is on the screen. */
    @BeforeEach
    void showList() throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        when(factory.getEDTDelegateInstance("000123")).thenReturn(service);
        when(service.getTypeList()).thenReturn(new TypeListResult());
        var list = new Detail();
        list.setResultSize(BigInteger.TEN);
        when(service.list(any(), any(), any())).thenReturn(list);
        new SentFilesController(factory).list(request, new ResourceFilterForm("000123", "CL", ResourceStatus.UPLOADED, 1),
                model, messages);
        new SentFilesController(factory).list(request, SHOWN, model, messages);
        assertThat(shownFilter()).isEqualTo(SHOWN);
        clearInvocations(service);
        request.setParameter("resourceId", FILE_ID.toString());
    }

    @ParameterizedTest
    @CsvSource({"000123, CL, UPLOADED, 4, 4", "000123, CL, UPLOADED, 0, 1", "000123, CL, UPLOADED, , 1",
            "000123, CL, , 4, 1", "000123, CL, SUBMITTED, 4, 1", "000123, OB, UPLOADED, 4, 1",
            "000123, , UPLOADED, 4, 1", ", CL, UPLOADED, 4, 1"})
    void shouldKeepThePageNumber_forTheListItWasPickedFrom(String serviceId, String type, ResourceStatus status,
            Integer page, int expected) throws Exception {
        when(factory.getEDTDelegateInstance(null)).thenReturn(service);

        new SentFilesController(factory).list(request, new ResourceFilterForm(serviceId, type, status, page), model, messages);

        verify(service).list(type, status, BigInteger.valueOf(expected));
        assertThat(shownFilter()).isEqualTo(new ResourceFilterForm(serviceId, type, status, expected));
    }

    @Test
    void shouldShowTheSameListAgain_whenFilesWereDeleted() throws Exception {
        when(service.delete(List.of(FILE_ID))).thenReturn(answer("IEDTS0001"));

        assertThat(new SentFilesController(factory).delete(request, SHOWN, model, messages)).isEqualTo("mcedt/mailbox/index");

        verify(service).delete(List.of(FILE_ID));
        verify(service).list("CL", ResourceStatus.UPLOADED, BigInteger.valueOf(3));
        assertThat(shownFilter()).isEqualTo(SHOWN);
        assertThat(messages.notes()).singleElement().asString().contains("73");
    }

    @ParameterizedTest
    @CsvSource({"IEDTS0001, true", "EEDTS0056, false"})
    void shouldTellWhetherTheMinistryTookTheFile_whenItIsSubmitted(String code, boolean taken) throws Exception {
        when(service.submit(List.of(FILE_ID))).thenReturn(answer(code));

        new SentFilesController(factory).submit(request, SHOWN, model, messages);

        assertThat(taken ? messages.notes() : messages.errors()).singleElement().asString().contains("73", code);
        assertThat(taken ? messages.errors() : messages.notes()).isEmpty();
        verify(service).list("CL", ResourceStatus.UPLOADED, BigInteger.valueOf(3));
    }

    @Test
    void shouldShowTheListAndTheReason_whenTheMinistryCannotBeAsked() throws Exception {
        when(service.submit(any())).thenThrow(new IllegalStateException("Synthetic failure"));

        new SentFilesController(factory).submit(request, SHOWN, model, messages);

        assertThat(messages.errors()).singleElement().asString()
                .contains("An unexpected error occurred.").doesNotContain("Synthetic failure");
        assertThat(shownFilter()).isEqualTo(SHOWN);
    }

    @Test
    void shouldLeaveTheListAsItIs_whenTheDetailsOfAFileAreShown() throws Exception {
        var row = new DetailData();
        row.setResourceID(FILE_ID);
        var details = new Detail();
        details.getData().add(row);
        when(service.info(List.of(FILE_ID))).thenReturn(details);

        new SentFilesController(factory).showDetails(request, "000123", model, messages);

        var view = (MailboxViewModel) model.get("page");
        assertThat(view.sent().details()).singleElement()
                .satisfies(item -> assertThat(item.resourceId()).isEqualTo(FILE_ID.toString()));
        assertThat(shownFilter()).isEqualTo(SHOWN);
        verify(service).info(List.of(FILE_ID));
    }

    private ResourceFilterForm shownFilter() {
        var view = (MailboxViewModel) model.get("page");
        assertThat(view.tab()).isEqualTo("sent");
        return view.sent().filter();
    }

    private static ResourceResult answer(String code) {
        var result = new CommonResult();
        result.setCode(code);
        result.setMsg("Synthetic answer");
        var answer = new ResponseResult();
        answer.setResourceID(FILE_ID);
        answer.setResult(result);
        var reply = new ResourceResult();
        reply.getResponse().add(answer);
        return reply;
    }
}
