/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.ByteArrayInputStream;
import java.io.Serializable;
import java.math.BigInteger;
import java.util.List;
import java.util.zip.ZipInputStream;
import javax.xml.datatype.DatatypeFactory;
import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The list of the older MCEDT interface with a stand-in for the Ministry's service. */
@Tag("unit")
@Tag("mcedt")
class ResourceControllerUnitTest extends CarlosUnitTestBase {

    private static final ResourceFilterForm FILTER = new ResourceFilterForm(null, "CL", ResourceStatus.UPLOADED, 2);
    private static final BigInteger FILE_ID = BigInteger.valueOf(4294967306L);

    private final DelegateFactory factory = mock(DelegateFactory.class);
    private final ResourceController controller = new ResourceController(factory);
    private final EDTDelegate service = mock(EDTDelegate.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messages();

    /** A list is on the screen, and one of its files is ticked. */
    @BeforeEach
    void showList() throws Exception {
        when(factory.getEDTDelegateInstance()).thenReturn(service);
        when(service.getTypeList()).thenReturn(new TypeListResult());
        when(service.list(any(), any(), any())).thenAnswer(_ -> new Detail());
        controller.show(request, FILTER, model, messages);
        verify(service).list("CL", ResourceStatus.UPLOADED, BigInteger.TWO);
        clearInvocations(service);
        request.setParameter("resourceId", FILE_ID.toString());
    }

    @Test
    void shouldNotAskTheMinistryAgain_whenThePageIsOpenedAgain() throws Exception {
        Object cached = request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST);
        Object list = model.get("page");

        controller.show(request, FILTER, model, messages);

        assertThat(request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST)).isSameAs(cached);
        assertThat(model.get("page")).isEqualTo(list);
        verify(service, never()).list(any(), any(), any());
        verify(service, never()).getTypeList();
    }

    @Test
    void shouldShowTheSameList_afterTheSessionWasPassivated() throws Exception {
        when(service.list(any(), any(), any())).thenReturn(listOfOneFile());
        controller.reload(request, FILTER, model, messages);
        Object list = model.get("page");
        var session = request.getSession();
        Object kept = session.getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST);

        session.setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, SerializationUtils.clone((Serializable) kept));
        clearInvocations(service);
        controller.show(request, FILTER, model, messages);

        assertThat(model.get("page")).isEqualTo(list).isNotSameAs(list);
        verify(service, never()).list(any(), any(), any());
    }

    @Test
    void shouldShowAFreshList_whenFilesWereDeleted() throws Exception {
        Object before = request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST);
        when(service.delete(List.of(FILE_ID))).thenReturn(answer());

        assertThat(controller.delete(request, FILTER, model, messages)).isEqualTo("mcedt/index");

        assertThat(messages.notes()).singleElement().asString().contains("4294967306", "IEDTS0001");
        assertThat(request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST))
                .isNotNull().isNotSameAs(before);
        assertThat(model.get("page")).isInstanceOf(McedtIndexViewModel.class);
    }

    @Test
    void shouldShowTheReasonAboveTheList_whenFilesCouldNotBeSubmitted() throws Exception {
        when(service.submit(List.of(FILE_ID))).thenThrow(new McedtNoticeException("FAKE reason"));

        assertThat(controller.submit(request, FILTER, model, messages)).isEqualTo("mcedt/index");

        assertThat(messages.errors()).singleElement().asString().contains("FAKE reason");
        assertThat(messages.notes()).isEmpty();
        assertThat(model.get("page")).isInstanceOf(McedtIndexViewModel.class);
    }

    @Test
    void shouldSendTheFilesInOneArchive_whenTheyAreDownloaded() throws Exception {
        when(service.download(List.of(FILE_ID))).thenReturn(files(file("FAKE content")));

        assertThat(controller.download(request, response, FILTER, model, messages)).isNull();

        assertThat(response.getContentType()).isEqualTo("application/zip");
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment; filename=\"mcedt_download_");
        try (var archive = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(archive.getNextEntry().getName()).isEqualTo("4294967306");
            assertThat(archive.readAllBytes()).asString().isEqualTo("FAKE content");
            assertThat(archive.getNextEntry()).isNull();
        }
    }

    @Test
    void shouldShowTheAnswerOfTheMinistry_whenItHoldsOneOfTheFilesBack() throws Exception {
        when(service.download(any())).thenReturn(files(file("FAKE content"), file(null)));

        assertThat(controller.download(request, response, FILTER, model, messages)).isEqualTo("mcedt/index");

        assertThat(messages.errors()).singleElement().asString().contains("4294967306", "FAKE description");
        assertThat(response.getHeaderNames()).isEmpty();
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(model.get("page")).isInstanceOf(McedtIndexViewModel.class);
    }

    private static Detail listOfOneFile() throws Exception {
        var file = new DetailData();
        file.setResourceID(FILE_ID);
        file.setCreateTimestamp(DatatypeFactory.newInstance().newXMLGregorianCalendar("2026-08-07T16:34:56Z"));
        file.setResult(new CommonResult());
        var list = new Detail();
        list.setResultSize(BigInteger.ONE);
        list.getData().add(file);
        return list;
    }

    private static ResourceResult answer() {
        var result = new CommonResult();
        result.setCode("IEDTS0001");
        var answer = new ResponseResult();
        answer.setResourceID(FILE_ID);
        answer.setResult(result);
        var answers = new ResourceResult();
        answers.getResponse().add(answer);
        return answers;
    }

    private static DownloadData file(String content) {
        var file = new DownloadData();
        file.setResourceID(FILE_ID);
        file.setDescription("FAKE description");
        file.setContent(content == null ? null : content.getBytes());
        return file;
    }

    private static DownloadResult files(DownloadData... files) {
        var result = new DownloadResult();
        result.getData().addAll(List.of(files));
        return result;
    }
}
