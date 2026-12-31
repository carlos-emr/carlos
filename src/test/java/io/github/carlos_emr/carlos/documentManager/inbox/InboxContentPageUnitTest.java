/**
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.documentManager.inbox.InboxPageRowViewModel.ItemKind;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.ResponseSanitizationFilter;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Renders {@code oscarMDS/Page.jsp}, the page of results the classic inbox script asks for, and checks
 * what that script relies on.
 *
 * @since 2026-12-24
 */
@DisplayName("Classic inbox result page")
@Tag("unit")
@Tag("lab")
class InboxContentPageUnitTest {

    private static final String PAGE_JSP = "/WEB-INF/jsp/oscarMDS/Page.jsp";
    /** The same page behind the response filter every CARLOS answer goes through. */
    private static final String FILTERED_PAGE = "/FilteredInboxPage";
    private static final String ERROR_PAGE = "/FakeErrorPage";
    private static final String FAILING_VIEWER = "/FakeFailingViewer";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        JspRenderServer.Builder builder = JspRenderServer.builder(directory).jsp(PAGE_JSP).grantRole("doctor", "x")
                .file(FILTERED_PAGE, "").servlet(FILTERED_PAGE, new FilteredPage())
                .servlet(ERROR_PAGE, new ErrorPage()).controller(FailingViewer.class, FailingViewer::new);
        for (String viewer : List.of("/documentManager/ViewShowDocument", "/hospitalReportManager/Display",
                "/oscarMDS/ViewSegmentDisplay", "/lab/CA/ON/ViewCMLDisplay", "/lab/CA/ALL/ViewLabDisplayAjax",
                "/lab/CA/BC/ViewLabDisplay", "/encounter/ViewRequest")) {
            builder.servlet(viewer, new Viewer());
        }
        server = builder.start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static final class FilteredPage extends HttpServlet {
        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            new ResponseSanitizationFilter().doFilter(request, response, (filtered, answer) ->
                    filtered.getRequestDispatcher(PAGE_JSP).forward(filtered, answer));
        }
    }

    /** Like the CARLOS error page: a page of its own with an error status. */
    private static final class ErrorPage extends HttpServlet {
        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().print("<p data-viewer=\"error page\">FAKE error page</p>");
        }
    }

    /** Stands in for the viewers a preview includes. The item number chooses how it answers. */
    private static final class Viewer extends HttpServlet {
        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response)
                throws ServletException, IOException {
            response.getWriter().print("<p data-viewer=\"" + request.getAttribute(RequestDispatcher.INCLUDE_SERVLET_PATH)
                    + "\" data-query=\"" + SafeEncode.forHtmlAttribute(new TreeMap<>(request.getParameterMap())
                            .entrySet().stream().map(entry -> entry.getKey() + "=" + String.join(",", entry.getValue()))
                            .collect(Collectors.joining(";"))) + "\">FAKE item</p>");
            switch (request.getParameter("segmentID") == null ? "" : request.getParameter("segmentID")) {
                case "9404" -> response.sendError(HttpServletResponse.SC_NOT_FOUND);
                case "9403" -> response.sendError(HttpServletResponse.SC_FORBIDDEN, "FAKE refusal");
                case "9302" -> response.sendRedirect(JspRenderServer.CONTEXT_PATH + "/securityError?type=_lab");
                case "9400" -> response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                case "9500" -> throw new ServletException("FAKE failure");
                case "9501" -> request.getRequestDispatcher(ERROR_PAGE).forward(request, response);
                case "9502" -> {
                    request.getRequestDispatcher(FAILING_VIEWER).include(request, response);
                    // The controller was found, and it failed.
                    assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                }
                case "9204" -> response.resetBuffer();
                default -> { }
            }
        }
    }

    /** A viewer that fails where every real one runs, behind the page servlet. */
    @PageController
    @PublicPage
    public static class FailingViewer {
        @RequestMapping(path = FAILING_VIEWER, method = RequestMethod.GET)
        public String show() {
            throw new IllegalStateException("FAKE failure");
        }
    }

    private static InboxPageRowViewModel item(ItemKind kind, String labType, String segmentId) {
        return new InboxPageRowViewModel(segmentId, labType, "N", "FAKE-Pat, FAKE-Sample", "F", false, true, "",
                "2026-08-01", "2026-08-01", "", "", "", "F", 0, -1, false, "HL7lab", "NormalRes", "", kind, "");
    }

    private static Document render(boolean listView, int page, boolean filtered, List<InboxPageRowViewModel> items)
            throws Exception {
        return render(PAGE_JSP, listView, page, filtered, items);
    }

    private static Document render(String path, boolean listView, int page, boolean filtered,
            List<InboxPageRowViewModel> items) throws Exception {
        InboxPageViewModel viewModel = new InboxPageViewModel(listView, page, 20, "999998", "999998", "N", false,
                filtered, "serviceObservation", items.isEmpty() && !filtered, items);
        return server.render(path, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("inboxPageViewModel", viewModel);
        }).assertOk().document();
    }

    @Test
    @DisplayName("should mark every answer as an inbox page, an empty one included")
    void shouldMarkEveryAnswer_asAnInboxPage() throws Exception {
        List<InboxPageRowViewModel> one = List.of(item(ItemKind.DOCUMENT, "DOC", "202"));

        assertThat(render(true, 0, false, one).select("[data-carlos-inbox-page=1]")).hasSize(1);
        assertThat(render(true, 2, false, one).select("[data-carlos-inbox-page=3]")).hasSize(1);
        assertThat(render(true, 1, true, List.of()).select("[data-carlos-inbox-page=2]")).hasSize(1);
        assertThat(render(false, 1, true, List.of()).select("[data-carlos-inbox-page=2]")).hasSize(1);
        assertThat(render(false, 0, false, List.of()).select("[data-carlos-inbox-page=1]")).hasSize(1);
    }

    @Test
    @DisplayName("should show the end of the inbox in the element the script takes as the end")
    void shouldShowTheEndText_onThePageBeyondTheLastItem() throws Exception {
        for (boolean listView : new boolean[]{true, false}) {
            Elements last = render(listView, 1, false, List.of()).select("[data-carlos-inbox-end=true]");
            assertThat(last).hasSize(1);
            assertThat(last.hasAttr("hidden")).isFalse();
            assertThat(last.text()).isEqualTo("--- no more reports found matching the selected criteria ---");
            assertThat(render(listView, 0, false, List.of()).select("[data-carlos-inbox-end=true]").text())
                    .isEqualTo("--- no reports found matching the selected criteria ---");
            assertThat(render(listView, 0, true, List.of()).select("[data-carlos-inbox-end]")).isEmpty();
        }
    }

    @Test
    @DisplayName("should open a stored electronic referral in the HL7 viewer, never as a consultation of the same number")
    void shouldShowStoredReferrals_inTheHl7Viewer() throws Exception {
        List<InboxPageRowViewModel> referral = List.of(item(ItemKind.HL7_REF_I12, "HL7", "404"));

        String link = render(true, 0, false, referral).selectFirst("tr#labdoc_404 a").attr("href");
        assertThat(link).matches("/carlos/lab/CA/ALL/ViewLabDisplay[?;].*").contains("segmentID=404", "showLatest=false")
                .doesNotContainIgnoringCase("requestId");

        Elements shown = render(false, 0, false, referral).select("#labdoc_404 [data-viewer]");
        assertThat(shown).hasSize(1);
        assertThat(shown.attr("data-viewer")).isEqualTo("/lab/CA/ALL/ViewLabDisplayAjax");
        assertThat(shown.attr("data-query")).doesNotContainIgnoringCase("requestId");
    }

    @ParameterizedTest(name = "item {0}")
    @ValueSource(strings = {"9404", "9403", "9302", "9400", "9500", "9501", "9502", "9204"})
    @DisplayName("should put a notice in the place of an item that is refused, missing or broken and show the others")
    void shouldShowTheOtherItems_whenOneCannotBeShown(String broken) throws Exception {
        for (String path : List.of(FILTERED_PAGE, PAGE_JSP)) {
            Document page = render(path, false, 0, false, List.of(item(ItemKind.HL7_TEXT, "HL7", "101"),
                    item(ItemKind.HL7_TEXT, "HL7", broken), item(ItemKind.DOCUMENT, "DOC", "103")));

            assertThat(page.select("#labdoc_101 > [data-viewer]")).as(path).hasSize(1);
            assertThat(page.select("#document_103 > [data-viewer]")).as(path).hasSize(1);
            assertThat(page.select("[role=alert]")).as(path).hasSize(1);
            assertThat(page.select("#labdoc_" + broken + " > [role=alert]").text()).as(path).contains("could not be loaded");
            assertThat(page.select("#labdoc_" + broken + " > [data-viewer]")).as(path).isEmpty();
        }
    }

    @Test
    @DisplayName("should send each viewer the values it needs, unchanged")
    void shouldPassTheItemValues_toEachViewer() throws Exception {
        InboxPageRowViewModel report = new InboxPageRowViewModel("303", "HRM", "N", "FAKE-Zoë, Anne & Marie", "F", false,
                true, "", "2026-08-01", "2026-08-01", "", "", "", "F", 0, -1, false, "HRM", "NormalRes", "",
                ItemKind.HRM, "301,302");
        Document page = render(false, 0, false, List.of(item(ItemKind.DOCUMENT, "DOC", "202"), report,
                item(ItemKind.MDS, "MDS", "404"), item(ItemKind.CML, "CML", "405"), item(ItemKind.HL7_TEXT, "HL7", "406"),
                item(ItemKind.BC_LAB, "BCP", "407")));
        String common = "providerNo=999998;searchProviderNo=999998;segmentID=";

        assertThat(page.select("[data-viewer]").eachAttr("data-viewer")).containsExactly(
                "/documentManager/ViewShowDocument", "/hospitalReportManager/Display", "/oscarMDS/ViewSegmentDisplay",
                "/lab/CA/ON/ViewCMLDisplay", "/lab/CA/ALL/ViewLabDisplayAjax", "/lab/CA/BC/ViewLabDisplay");
        assertThat(page.select("[data-viewer]").eachAttr("data-query")).containsExactly(
                "inPreview=true;" + common + "202;status=N",
                "demoName=FAKE-Zoë, Anne & Marie;duplicateLabIds=301,302;id=303;inboxInline=true;" + common + "303;status=N",
                "inPreview=true;" + common + "404;status=N",
                "inPreview=true;" + common + "405;status=N",
                "inPreview=true;" + common + "406;status=N",
                "inPreview=true;" + common + "407;status=N");
    }
}
