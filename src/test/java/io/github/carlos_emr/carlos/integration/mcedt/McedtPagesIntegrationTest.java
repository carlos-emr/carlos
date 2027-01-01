/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.PageLinks;
import java.math.BigInteger;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.xml.datatype.DatatypeFactory;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Renders the pages of the older MCEDT interface with what their controllers give them. */
@Tag("integration")
@Tag("mcedt")
class McedtPagesIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/mcedt/";
    private static final String REASON = "FAKE the ministry <b>refused</b> the sign-in";

    private static JspRenderServer server;

    @BeforeAll
    static void startServer(@TempDir Path directory) throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGES + "index.jsp", PAGES + "update.jsp",
                PAGES + "updateUpload.jsp", PAGES + "uploads.jsp", PAGES + "info.jsp").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Draws a page with these values in the request, the reason of a failure among them. */
    private static Document page(String name, Map<String, Object> model, Map<String, Object> session) throws Exception {
        Document page = server.render(PAGES + name, request -> {
            request.setAttribute("actionErrors", List.of(REASON));
            model.forEach(request::setAttribute);
            session.forEach(request.getSession()::setAttribute);
        }).assertOk().document();
        PageLinks.assertAnswered(page);
        return page;
    }

    @Test
    void shouldOfferTheOperationsForTheFilesOfTheMinistry_onTheList() throws Exception {
        var type = new TypeListData();
        type.setResourceType("CL");
        type.setDescriptionEn("Claims");
        var types = new TypeListResult();
        types.getData().add(type);
        var model = McedtIndexViewModel.of(ResourcePage.of(files(57)), types, ResourceStatus.values(), null);

        Document page = page("index.jsp", Map.of("page", model), Map.of());

        assertThat(page.select(".alert-danger").eachText()).containsExactly(REASON);
        assertThat(page.select("input[name=resourceId]").eachAttr("value")).containsExactly("57");
        assertThat(page.select("tbody a").eachAttr("href"))
                .containsExactly("/carlos/mcedt/update?resourceId=57", "/carlos/mcedt/info?resourceId=57");
        assertThat(page.select("tbody td").eachText())
                .contains("57", "Aug 7, 2026", "CL", "IEDTS0001 - FAKE <answer>", "UPLOADED", "FAKE claims");
        assertThat(page.select("select[name=pageNo] option").eachAttr("value")).containsExactly("1");
        assertThat(page.select("select[name=resourceType] option").eachAttr("value")).containsExactly("", "CL");
        assertThat(page.selectFirst("form").attr("action")).isEqualTo("/carlos/mcedt/mcedtChangeDisplay");
        assertThat(page.select("button[formaction]").eachAttr("formaction")).containsExactly(
                "/carlos/mcedt/mcedtDelete", "/carlos/mcedt/mcedtSubmit", "/carlos/mcedt/mcedtDownload");
    }

    @Test
    void shouldOfferANewContentOnlyForFilesWithoutOne_onTheUpdatePage() throws Exception {
        var model = McedtUpdateViewModel.of(files(42, 43).getData(), Set.of(BigInteger.valueOf(42)));
        Document page = page("update.jsp", Map.of("page", model), Map.of());

        assertThat(page.select("tr:contains(42) button[disabled]")).hasSize(1);
        assertThat(page.select("tr:contains(43) a").eachAttr("href"))
                .containsExactly("/carlos/mcedt/openUpdateUpload?resourceId=43");
        assertThat(page.selectFirst("form").attr("action")).isEqualTo("/carlos/mcedt/updateSend");
    }

    @Test
    void shouldSendTheContentWithTheNumberOfItsFile_onTheUploadForm() throws Exception {
        Document page = server.request(PAGES + "updateUpload.jsp")
                .render(request -> request.setAttribute("page", new McedtUpdateUploadViewModel("42")))
                .assertOk().document();

        PageLinks.assertAnswered(page);
        assertThat(page.selectFirst("form").attr("enctype")).isEqualTo("multipart/form-data");
        assertThat(page.select("form input").eachAttr("name")).containsExactly("resourceId", "content");
        assertThat(page.selectFirst("input[name=resourceId]").val()).isEqualTo("42");
    }

    @Test
    void shouldListTheFilesByTheirPosition_onTheUploadPage() throws Exception {
        assertThat(page("uploads.jsp", Map.of("page", McedtUploadsViewModel.of(List.of())), Map.of()).select("table"))
                .isEmpty();
        var file = new UploadData();
        file.setDescription("FAKE <claims>");

        Document page = page("uploads.jsp", Map.of("page", McedtUploadsViewModel.of(List.of(file, file))), Map.of());

        assertThat(page.select("input[name=resourceId]").eachAttr("value")).containsExactly("0", "1");
        assertThat(page.select("tbody").text()).contains("FAKE <claims>");
        assertThat(page.selectFirst("form").attr("action")).isEqualTo("/carlos/mcedt/uploadsSendToMcedt");
    }

    @Test
    void shouldShowEveryFile_onTheDetailsPage() throws Exception {
        assertThat(page("info.jsp", Map.of("page", McedtInfoViewModel.of(files(42, 43))), Map.of()).text())
                .contains("ID 42", "ID 43");
    }

    private static Detail files(long... ids) throws Exception {
        var list = new Detail();
        list.setResultSize(BigInteger.ONE);
        for (long id : ids) {
            var file = new DetailData();
            file.setResourceID(BigInteger.valueOf(id));
            file.setDescription("FAKE claims");
            file.setResourceType("CL");
            file.setStatus(ResourceStatus.UPLOADED);
            file.setCreateTimestamp(DatatypeFactory.newInstance().newXMLGregorianCalendar("2026-08-07T16:34:56Z"));
            var result = new CommonResult();
            result.setCode("IEDTS0001");
            result.setMsg("FAKE <answer>");
            file.setResult(result);
            list.getData().add(file);
        }
        return list;
    }
}
