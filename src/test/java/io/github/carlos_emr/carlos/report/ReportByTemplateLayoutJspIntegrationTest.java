/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportCsvDownloads;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObjectGeneric;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.ReportTemplateGroupsController;
import io.github.carlos_emr.carlos.report.reportByTemplate.actions.ReportTemplateLibraryController;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;


/**
 * Renders the six Report by Template pages, each the way its route's action leaves the request,
 * and checks the page layout 829c8033b91e (#6236) gave them: every page links the scoped
 * {@code reportByTemplateLayout.css} once, in its head, and marks its body {@code rbt-page}, the
 * class every rule of that stylesheet is scoped to; the shared {@code rbtTopNav.jspf} bar is
 * {@code sticky-top} with an opaque {@code bg-body}, a border and spacing instead of
 * {@code fixed-top}, so it stays in the page flow directly above the page heading rather than
 * covering it; and the result page's heading carries the id {@code rbtReportHeading}, which names
 * the result's focusable {@code role="region"} (the region the stylesheet lets scroll sideways).
 * The groups page also shows the action's error encoded in an alert (7230348d4233, #6232).
 *
 * <p>Before #6336 only {@code ReportByTemplateLayoutJspRegressionUnitTest} read the JSP text, and
 * the packaged checks never looked at layout. Computed styles (the bar's {@code position},
 * {@code overflow-x}, print hiding) need a browser and are outside this render test.</p>
 *
 * <p>The pages' data comes from a mocked {@link ReportTemplatesDao}, read through the real
 * {@code ReportManager}, and a mocked {@link RBTGroupManager}; none of the classes the pages run
 * keeps a {@code SpringUtils} bean in a static field.</p>
 */
@Tag("integration")
@Tag("report")
class ReportByTemplateLayoutJspIntegrationTest {
    private static final String DIRECTORY = "/WEB-INF/jsp/oscarReport/reportByTemplate/";
    private static final String STYLESHEET = "/oscarReport/reportByTemplate/reportByTemplateLayout.css";
    private static final String CONTEXT = JspRenderServer.CONTEXT_PATH;
    private static final String BAR_CLASSES = "navbar sticky-top bg-body border-bottom mb-2 noprint";
    private static final Integer TEMPLATE_NUMBER = 7;
    private static final String TEMPLATE_ID = "7";
    private static final String TITLE = "FAKE <i>Template</i> & Co";
    private static final String DESCRIPTION = "FAKE description";
    private static final String GROUP = "FAKE Group";
    private static final String GROUP_WITH_A_DELETED_TEMPLATE = "FAKE Group with a deleted template";
    private static final String RESULT_TABLE = "<table class=\"reportTable\"><thead><tr><th>FAKE column</th></tr></thead>"
            + "<tbody><tr><td>FAKE value</td></tr></tbody></table>";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final LoggedInInfo DELEGATED_AUTHOR = loggedInAs("999997");
    private static final LoggedInInfo OUTSIDER = loggedInAs("999996");
    private static final ReportTemplatesDao TEMPLATES = mock(ReportTemplatesDao.class);

    private static LoggedInInfo loggedInAs(String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        io.github.carlos_emr.carlos.commn.model.Provider provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo(providerNo);
        info.setLoggedInProvider(provider);
        return info;
    }

    @BeforeAll
    static void startServer() throws Exception {
        ReportTemplates template = new ReportTemplates();
        template.setId(TEMPLATE_NUMBER);
        template.setTemplateTitle(TITLE);
        template.setTemplateDescription(DESCRIPTION);
        template.setTemplateSql("SELECT 1");
        template.setTemplateXml("");
        template.setType("");
        template.setSequence(Boolean.FALSE);
        template.setActive(1);
        template.setUuid("FAKE-template-uuid");
        when(TEMPLATES.findActive()).thenReturn(List.of(template));
        when(TEMPLATES.find((Object) TEMPLATE_NUMBER)).thenReturn(template);

        RBTGroupManager groups = mock(RBTGroupManager.class);
        when(groups.getTemplateGroups(any())).thenReturn(List.of(GROUP));
        when(groups.getGroup(any(), eq(GROUP))).thenReturn(List.of(member(GROUP, TEMPLATE_NUMBER)));
        when(groups.getGroup(any(), eq(GROUP_WITH_A_DELETED_TEMPLATE))).thenReturn(List.of(
                member(GROUP_WITH_A_DELETED_TEMPLATE, 0), member(GROUP_WITH_A_DELETED_TEMPLATE, TEMPLATE_NUMBER),
                member(GROUP_WITH_A_DELETED_TEMPLATE, 8)));

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        io.github.carlos_emr.carlos.model.security.Secuserrole adminRole = new io.github.carlos_emr.carlos.model.security.Secuserrole();
        adminRole.setRoleName("admin");
        when(security.getRoles(any())).thenAnswer(call -> call.getArgument(0) == OUTSIDER ? List.of() : List.of(adminRole));
        when(security.hasPrivilegeReadOnly(any(), eq("_admin"),
                eq(SecurityInfoManager.WRITE), isNull()))
                .thenAnswer(call -> call.getArgument(0) != DELEGATED_AUTHOR && call.getArgument(0) != OUTSIDER);

        when(security.hasPrivilegeReadOnly(any(), eq("_admin"),
                eq(SecurityInfoManager.READ), isNull()))
                .thenAnswer(call -> call.getArgument(0) != DELEGATED_AUTHOR && call.getArgument(0) != OUTSIDER);
        when(security.hasPrivilegeReadOnly(org.mockito.ArgumentMatchers.same(DELEGATED_AUTHOR),
                eq("_admin.reporting"),
                eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);

        when(security.hasPrivilege(any(), eq("_admin"),
                eq(SecurityInfoManager.WRITE), isNull()))
                .thenAnswer(call -> call.getArgument(0) != DELEGATED_AUTHOR && call.getArgument(0) != OUTSIDER);

        when(security.hasPrivilege(any(), eq("_admin"), eq(SecurityInfoManager.READ), isNull()))
                .thenAnswer(call -> call.getArgument(0) != DELEGATED_AUTHOR && call.getArgument(0) != OUTSIDER);
        when(security.hasPrivilege(any(), eq("_report"), eq(SecurityInfoManager.READ), isNull()))
                .thenAnswer(call -> call.getArgument(0) != DELEGATED_AUTHOR && call.getArgument(0) != OUTSIDER);
        ReportManager templates = new ReportManager(TEMPLATES, mock(RBTGroupDao.class), security,
                mock(PlatformTransactionManager.class));

        server = JspRenderServer.builder(directory)
                .jsp(DIRECTORY + "homePage.jsp", DIRECTORY + "addEditTemplate.jsp", DIRECTORY + "reportConfiguration.jsp",
                        DIRECTORY + "viewTemplate.jsp", DIRECTORY + "resultReport.jsp", DIRECTORY + "templateGroups.jsp",
                        STYLESHEET)
                .controller(ReportTemplateLibraryController.class,
                        () -> new ReportTemplateLibraryController(templates, groups, security))
                .controller(ReportTemplateGroupsController.class,
                        () -> new ReportTemplateGroupsController(groups, templates, security))
                .grantRole("admin", "x", security)
                .bean(ReportTemplatesDao.class, TEMPLATES)
                .bean(RBTGroupManager.class, groups)
                .start();
    }

    private static RBTGroup member(String group, int template) {
        RBTGroup member = new RBTGroup();
        member.setGroupName(group);
        member.setTemplateId(template);
        return member;
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldLinkToTemplateEditing_whenTheLibraryOpensForADelegatedAuthor() throws Exception {
        Document html = server.open("/oscarReport/reportByTemplate/ViewHomePage")
                .render(request -> {
                    signIn(request);
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), DELEGATED_AUTHOR);
                }).assertOk().document();

        assertThat(html.select("#rbtTable a[href$='ViewAddEditTemplate?templateid=" + TEMPLATE_ID + "']").text())
                .isEqualTo(TITLE);
        assertThat(html.select("#rbtTable a[href*=ViewReportConfiguration]")).isEmpty();
        assertThat(html.select("a[href$='/rbtGroup']")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"homePage.jsp", "addEditTemplate.jsp", "reportConfiguration.jsp", "viewTemplate.jsp",
            "resultReport.jsp", "templateGroups.jsp"})
    void shouldLinkTheScopedStylesheetOnce_andMarkTheBodyForIt(String page) throws Exception {
        Document html = render(page).assertOk().document();

        List<Element> layout = html.select("link").stream()
                .filter(link -> link.attr("href").startsWith(CONTEXT + STYLESHEET)).toList();
        assertThat(layout).hasSize(1);
        assertThat(layout.get(0).attr("rel")).isEqualTo("stylesheet");
        assertThat(layout.get(0).parent()).isSameAs(html.head());
        assertThat(html.body().attr("class")).isEqualTo("rbt-page");

        // The link names a file the application serves, written for that body class.
        JspRenderServer.RenderedPage stylesheet = server.render(STYLESHEET, request -> { }).assertOk();
        assertThat(stylesheet.header("Content-Type").orElse("")).startsWith("text/css");
        assertThat(stylesheet.body()).contains(".rbt-page ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"homePage.jsp", "addEditTemplate.jsp", "reportConfiguration.jsp", "viewTemplate.jsp",
            "resultReport.jsp", "templateGroups.jsp"})
    void shouldKeepTheStickyBarInThePageFlow_directlyAboveTheHeading(String page) throws Exception {
        Document html = render(page).assertOk().document();

        Elements bars = html.select("div.navbar");
        assertThat(bars).hasSize(1);
        Element bar = bars.first();
        assertThat(bar.attr("class")).isEqualTo(BAR_CLASSES);
        assertThat(html.select(".fixed-top")).isEmpty();
        assertThat(html.body().child(0)).isSameAs(bar);
        assertThat(bar.nextElementSibling().tagName()).isEqualTo("h3");

        assertThat(bar.child(0).attr("class")).isEqualTo("container-fluid px-0");
        Element menu = bar.selectFirst("ul");
        assertThat(menu.attr("class")).isEqualTo("nav gap-3");
        assertThat(menu.select("a").stream().map(link -> link.attr("href")).toList()).containsExactly(
                CONTEXT + "/oscarReport/reportByTemplate/ViewHomePage",
                CONTEXT + "/oscarReport/reportByTemplate/rbtGroup",
                CONTEXT + "/oscarReport/reportByTemplate/ViewAddEditTemplate");
    }

    @Test
    void shouldNameTheScrollingResultRegion_byTheReportHeading() throws Exception {
        Document html = render("resultReport.jsp").assertOk().document();

        Elements headings = html.select("#rbtReportHeading");
        assertThat(headings).hasSize(1);
        Element heading = headings.first();
        assertThat(heading.tagName()).isEqualTo("h3");
        assertThat(heading.text()).isEqualTo(TITLE + " " + DESCRIPTION);
        assertThat(heading.select("i")).isEmpty();

        Elements regions = html.select("div.reportBorderDiv");
        assertThat(regions).hasSize(1);
        Element region = regions.first();
        assertThat(region.attr("role")).isEqualTo("region");
        assertThat(region.attr("aria-labelledby")).isEqualTo(heading.id());
        assertThat(region.attr("tabindex")).isEqualTo("0");
        assertThat(region.select("table.reportTable td").text()).isEqualTo("FAKE value");
        // Keep the export result while the page is cached for back/forward navigation.
        assertThat(html.body().attr("data-start")).isEqualTo("rbt.result");
        assertThat(html.body().attr("data-clear-session-url"))
                .isEqualTo(CONTEXT + "/oscarReport/reportByTemplate/ViewClearSession");
        assertThat(html.body().hasAttr("onunload")).isFalse();
    }

    /** One form for a query, with an address for each kind of file. */
    @Test
    void shouldNameTheAddressOfEachFile_onTheResultPage() throws Exception {
        Document html = server.render(DIRECTORY + "resultReport.jsp", request -> {
            signIn(request);
            request.setAttribute("rbtCanAuthor", true);
            request.setAttribute("rbtCanViewGroups", true);
            request.setAttribute("reportobject", new ReportObjectGeneric(TEMPLATE_ID, TITLE, DESCRIPTION));
            request.setAttribute("sql", "SELECT 1");
            request.setAttribute("resultsethtml", RESULT_TABLE);
            request.setAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE, "FAKE-token");
            request.setAttribute(ReportCsvDownloads.DOWNLOADS_ATTRIBUTE, List.of(true));
            request.setAttribute("reportResult",
                    io.github.carlos_emr.carlos.report.reportByTemplate.actions.ReportTemplateResultViewModel.from(request));
        }).assertOk().document();

        Element form = html.select("form:has(input[name=resultToken])").first();
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo(CONTEXT + "/oscarReport/reportByTemplate/ReportResultExportCsv");
        assertThat(form.select("input[value='Export to CSV']").hasAttr("formaction")).isFalse();
        assertThat(form.select("input[value='Export to XLSX']").attr("formaction"))
                .isEqualTo(CONTEXT + "/oscarReport/reportByTemplate/ReportResultExportSpreadsheet");
        assertThat(form.select("input[type=hidden]").eachAttr("name")).contains("resultToken", "resultIndex", "templateid");
    }

    @Test
    void shouldTellThatTheServiceIsGone_onTheAddressOfTheExport() throws Exception {
        Document html = server.open("/oscarReport/reportByTemplate/exportTemplateAction").parameter("templateid", TEMPLATE_ID)
                .render(ReportByTemplateLayoutJspIntegrationTest::signIn).assertOk().document();

        assertThat(html.select(".alert").text())
                .contains("The K2A export service has been discontinued and is no longer available");
        assertThat(html.select("h3").text()).contains(TITLE);
    }

    @Test
    void shouldShowTheActionErrorEncoded_onTheGroupsPage() throws Exception {
        String error = "FAKE <b onmouseover=x>group</b> & \"name\" already exists";

        JspRenderServer.RenderedPage page = server.render(DIRECTORY + "templateGroups.jsp", request -> {
            request.setAttribute("rbtCanAuthor", true);
            request.setAttribute("rbtCanViewGroups", true);
            request.setAttribute("rbtGroups", List.of(GROUP));
            request.setAttribute("errormsg", error);
        }).assertOk();

        Elements alerts = page.document().select("div.alert-danger[role=alert]");
        assertThat(alerts).hasSize(1);
        assertThat(alerts.first().text()).isEqualTo(error);
        assertThat(alerts.first().children()).isEmpty();
        assertThat(page.body()).contains("&lt;b onmouseover=x&gt;group&lt;/b&gt; &amp;")
                .doesNotContain("<b onmouseover");
        assertThat(render("templateGroups.jsp").assertOk().document().select("div.alert-danger[role=alert]")).isEmpty();
    }

    /** The group has no row of its own, only the one of its template. */
    @Test
    void shouldShowTheTemplate_whenItIsTheOnlyRowOfTheGroup() throws Exception {
        Document html = openGroup(GROUP);

        assertThat(html.select("#groupData tbody tr").eachText()).containsExactly(TITLE + " " + DESCRIPTION);
        assertThat(html.select("#groupData form[action$='/actions/remFromGroup'] input[name=tid]").eachAttr("value"))
                .containsExactly(TEMPLATE_ID);
    }

    @Test
    void shouldOfferToRemoveATemplate_thatHasBeenDeleted() throws Exception {
        Document html = openGroup(GROUP_WITH_A_DELETED_TEMPLATE);

        assertThat(html.select("#groupData tbody tr").eachText()).containsExactly(TITLE + " " + DESCRIPTION,
                "Error in retrieving template. The template may have been deleted.");
        assertThat(html.select("#groupData form[action$='/actions/remFromGroup'] input[name=tid]").eachAttr("value"))
                .containsExactly(TEMPLATE_ID, "8");
    }

    @Test
    void shouldShowTheOtherGroups_whenTheGroupHasBeenDeleted() throws Exception {
        Document html = openGroup("FAKE Group of yesterday");

        assertThat(html.select("div.alert-danger[role=alert]").text())
                .isEqualTo("This Report by Template group no longer exists");
        assertThat(html.select("#groupListTbl tbody tr td:first-child").eachText()).containsExactly(GROUP);
    }

    private static Document openGroup(String group) throws Exception {
        return server.open("/oscarReport/reportByTemplate/actions/tempInGroup").parameter("groupName", group)
                .render(ReportByTemplateLayoutJspIntegrationTest::signIn).assertOk().document();
    }

    /** The servlet refuses an empty file before the upload action runs; only the page can say why. */
    @Test
    void shouldSayWhyAFileWasRefused_onTheEditor() throws Exception {
        Document html = server.open("/oscarReport/reportByTemplate/uploadNewTemplate")
                .file("templateFile", "FAKE <b>empty.xml", "text/xml", "")
                .render(ReportByTemplateLayoutJspIntegrationTest::signIn).assertOk().document();

        assertThat(html.select("div.alert-danger[role=alert] > ul.errorMessage > li").eachText())
                .containsExactly("The file \"FAKE <b>empty.xml\" is empty.");
        assertThat(html.select("ul.errorMessage b")).isEmpty();
        assertThat(render("addEditTemplate.jsp").assertOk().document().select("ul.errorMessage")).isEmpty();
    }

    @Test
    void shouldShowTheTextOfARefusedFile_toBePutRight() throws Exception {
        String xml = "<report-list><report title=\"FAKE A &amp; B\"></report></report-list>";

        Document html = server.open("/oscarReport/reportByTemplate/uploadNewTemplate")
                .file("templateFile", "report-template.xml", "text/xml", xml)
                .render(ReportByTemplateLayoutJspIntegrationTest::signIn).assertOk().document();

        assertThat(html.select("div.alert-danger").text()).contains("Error: Attribute 'description' missing in <report> tag");
        assertThat(html.select("form[action$=/addTemplate] textarea[name=xmltext]").eachText()).containsExactly(xml);
        assertThat(html.select("#uploadReportXml")).isEmpty();
    }

    /** Each form of the editor names the operation in its address. */
    @ParameterizedTest
    @CsvSource({"'','',uploadNewTemplate,Upload & Add,Add Template", "'',1,addTemplate,Save,Add Template",
            "7,'',uploadChangedTemplate,Upload & Edit,Edit : FAKE <i>Template</i> & Co FAKE description",
            "7,1,updateTemplate,Save,Edit : FAKE <i>Template</i> & Co FAKE description"})
    void shouldPostToTheAddressOfTheOperation_fromTheEditor(String template, String asText, String operation, String button,
            String heading) throws Exception {
        Document html = server.open("/oscarReport/reportByTemplate/ViewAddEditTemplate").parameter("templateid", template)
                .parameter("opentext", asText).render(ReportByTemplateLayoutJspIntegrationTest::signIn).assertOk().document();

        Element form = html.selectFirst("form[method=post]");
        assertThat(form.attr("action")).isEqualTo(CONTEXT + "/oscarReport/reportByTemplate/" + operation);
        assertThat(form.select("input[type=submit]").first().attr("value")).isEqualTo(button);
        assertThat(form.select("input[name=action]")).isEmpty();
        assertThat(html.select("h3").text()).isEqualTo(heading);
        assertThat(form.select("textarea[name=xmltext]")).hasSize(asText.isEmpty() ? 0 : 1);
        if (!template.isEmpty()) {
            assertThat(form.select("input[name=templateid]").attr("value")).isEqualTo(TEMPLATE_ID);
        }
    }

    @Test
    void shouldPostTheDeletion_fromTheConfigurationOfATemplate() throws Exception {
        Document html = render("reportConfiguration.jsp").assertOk().document();
        Element deleteLink = html.selectFirst("[data-on-click='rbt.config.delete']");
        assertThat(deleteLink).isNotNull();
        assertThat(deleteLink.attr("data-template-id")).isEqualTo(TEMPLATE_ID);
        assertThat(deleteLink.attr("data-delete-url"))
                .isEqualTo(CONTEXT + "/oscarReport/reportByTemplate/deleteTemplate");
        String js = java.nio.file.Files.readString(
                Path.of("src/main/webapp/js/report/reportTemplateConfig.js"),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(js).contains("window.carlosPostForm(deleteUrl, {templateid: templateId});");
    }

    /** The controller refuses an unauthorized user before reading the template. */
    @Test
    void shouldLeaveTemplateAlone_whenUserHasNoRight() throws Exception {
        clearInvocations(TEMPLATES);

        JspRenderServer.RenderedPage page = server.open("/oscarReport/reportByTemplate/ViewAddEditTemplate")
                .parameter("templateid", TEMPLATE_ID)
                .render(request -> {
                    signIn(request);
                    request.getSession().setAttribute("userrole", "receptionist");
                    LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), OUTSIDER);
                });

        assertThat(page.status()).isEqualTo(403);
        verifyNoInteractions(TEMPLATES);
    }

    /** Renders a page with the request its route's action leaves. */
    private static JspRenderServer.RenderedPage render(String page) throws Exception {
        String jsp = DIRECTORY + page;
        return switch (page) {
            case "homePage.jsp" -> server.open("/oscarReport/reportByTemplate/ViewHomePage")
                    .render(ReportByTemplateLayoutJspIntegrationTest::signIn);
            case "addEditTemplate.jsp" -> server.open("/oscarReport/reportByTemplate/ViewAddEditTemplate")
                    .render(ReportByTemplateLayoutJspIntegrationTest::signIn);
            case "reportConfiguration.jsp" -> server.open("/oscarReport/reportByTemplate/ViewReportConfiguration")
                    .parameter("templateid", TEMPLATE_ID)
                    .render(ReportByTemplateLayoutJspIntegrationTest::signIn);
            case "viewTemplate.jsp" -> server.open("/oscarReport/reportByTemplate/ViewViewTemplate")
                    .parameter("templateid", TEMPLATE_ID)
                    .render(ReportByTemplateLayoutJspIntegrationTest::signIn);
            case "resultReport.jsp" -> server.render(jsp, request -> {
                signIn(request);
                request.setAttribute("rbtCanAuthor", true);
                request.setAttribute("rbtCanViewGroups", true);
                request.setAttribute("reportobject", new ReportObjectGeneric(TEMPLATE_ID, TITLE, DESCRIPTION));
                request.setAttribute("sql", "SELECT 1");
                request.setAttribute("resultsethtml", RESULT_TABLE);
                request.setAttribute("reportResult",
                        io.github.carlos_emr.carlos.report.reportByTemplate.actions.ReportTemplateResultViewModel.from(request));
            });
            case "templateGroups.jsp" -> server.render(jsp, request -> {
                signIn(request);
                request.setAttribute("rbtCanAuthor", true);
                request.setAttribute("rbtCanViewGroups", true);
                request.setAttribute("rbtGroups", List.of(GROUP));
            });
            default -> server.render(jsp, ReportByTemplateLayoutJspIntegrationTest::signIn);
        };
    }

    /** The session the pages' {@code _admin,_report} check reads; the bean grants the role every right. */
    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "admin");
        request.getSession().setAttribute("user", "999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInAs("999998"));
    }
}
