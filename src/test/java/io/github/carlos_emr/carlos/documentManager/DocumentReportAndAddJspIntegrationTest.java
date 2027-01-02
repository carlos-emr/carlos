/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Hashtable;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

/**
 * Render and source tests for {@code documentReport.jsp} and {@code addDocument.jsp} covering
 * DEF-079 (retry form preservation), DEF-085 (read-only {@code _edoc:r} users do not include
 * {@code addDocument.jsp}), and DEF-102 (no dead literal-EL {@code sendRedirect} scriptlets).
 */
@Tag("integration")
@Tag("documentManager")
@Isolated("Mutates EDocUtil static documentDao cache while rendering documentReport.jsp")
class DocumentReportAndAddJspIntegrationTest {
    private static final String REPORT_PAGE = "/WEB-INF/jsp/documentManager/documentReport.jsp";
    private static final String ADD_PAGE = "/WEB-INF/jsp/documentManager/addDocument.jsp";
    private static final String PROVIDER = "999998";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final AtomicBoolean CAN_WRITE_EDOC = new AtomicBoolean(true);
    private static DocumentReportViewModelAssembler ASSEMBLER;

    @BeforeAll
    static void startServer() throws Exception {
        clearCachedDocumentDao();
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_edoc"), eq("w"), isNull()))
                .thenAnswer(call -> CAN_WRITE_EDOC.get());

        DocumentDao documents = mock(DocumentDao.class);
        when(documents.findDocuments(anyString(), anyString(), anyString(), anyBoolean(), anyBoolean(),
                anyBoolean(), any(), isNull())).thenReturn(List.of());

        CtlDocClassDao docClasses = mock(CtlDocClassDao.class);
        when(docClasses.findUniqueReportClasses()).thenReturn(List.of("FAKE Report Class"));
        when(docClasses.findSubClassesByReportClass("FAKE Report Class")).thenReturn(List.of("FAKE SubClass"));

        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProviderName(anyString())).thenReturn("FAKE Provider");

        io.github.carlos_emr.carlos.managers.ProgramManager2 programs =
                mock(io.github.carlos_emr.carlos.managers.ProgramManager2.class);
        when(programs.getProgramDomain(any(), anyString())).thenReturn(List.of());

        UserPropertyDAO userProperties = mock(UserPropertyDAO.class);
        ASSEMBLER = new DocumentReportViewModelAssembler(security, userProperties, docClasses);
        server = JspRenderServer.builder(directory)
                .jsp(REPORT_PAGE, ADD_PAGE)
                .grantRole("doctor", "x", security)
                .bean(UserPropertyDAO.class, userProperties)
                .bean(DocumentDao.class, documents)
                .bean(CtlDocTypeDao.class, mock(CtlDocTypeDao.class))
                .bean(CtlDocClassDao.class, docClasses)
                .bean(ProviderDao.class, providers)
                .bean(io.github.carlos_emr.carlos.managers.ProgramManager2.class, programs)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        clearCachedDocumentDao();
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldOmitAddDocumentPanel_whenUserHasOnlyEdocReadPrivilege() throws Exception {
        CAN_WRITE_EDOC.set(false);
        JspRenderServer.RenderedPage page = server.request(REPORT_PAGE)
                .parameter("function", "provider")
                .parameter("functionid", PROVIDER)
                .render(request -> {
                    signIn(request);
                    request.setAttribute("page", ASSEMBLER.assemble(
                            LoggedInInfo.getLoggedInInfoFromSession(request), java.util.Locale.ENGLISH,
                            new DocumentReportViewModelAssembler.Criteria(
                                    request.getContextPath(), "provider", PROVIDER, "all", "active", "0", null,
                                    null, "", "false", false, null, null, null)));
                })
                .assertOk();

        assertThat(page.document().select("#addDocAccordion")).isEmpty();
        assertThat(page.document().select("table[id^=tblDocs]")).isNotEmpty();
    }

    @Test
    void shouldIncludeAddDocumentFormsWithNewEndpoints_whenUserHasEdocWritePrivilege() throws Exception {
        CAN_WRITE_EDOC.set(true);
        JspRenderServer.RenderedPage page = server.request(REPORT_PAGE)
                .parameter("function", "provider")
                .parameter("functionid", PROVIDER)
                .render(request -> {
                    signIn(request);
                    request.setAttribute("page", ASSEMBLER.assemble(
                            LoggedInInfo.getLoggedInInfoFromSession(request), java.util.Locale.ENGLISH,
                            new DocumentReportViewModelAssembler.Criteria(
                                    request.getContextPath(), "provider", PROVIDER, "all", "active", "0", null,
                                    null, "", "false", false, null, null, null)));
                })
                .assertOk();

        assertThat(page.document().select("#addDocAccordion")).hasSize(1);
        Element addForm = page.document().selectFirst("form[action$=/documentManager/addDocument]");
        assertThat(addForm).isNotNull();
        assertThat(addForm.select("input[name=mode]")).isEmpty();
        Element linkForm = page.document().selectFirst("form[action$=/documentManager/addLink]");
        assertThat(linkForm).isNotNull();
        assertThat(linkForm.select("input[name=mode]")).isEmpty();
    }

    @Test
    void shouldPreserveSubmittedFields_whenAddDocumentRendersRefusedForm() throws Exception {
        CAN_WRITE_EDOC.set(true);
        AddEditDocument2Form completed = new AddEditDocument2Form();
        completed.setFunction("provider");
        completed.setFunctionId(PROVIDER);
        completed.setDocType("FAKE Unsaved Type");
        completed.setDocClass("FAKE Report Class");
        completed.setDocSubClass("FAKE SubClass");
        completed.setDocDesc("FAKE Preserved Title");
        completed.setDocCreator(PROVIDER);
        completed.setObservationDate("2026-05-01");
        completed.setRestrictToProgram(true);
        completed.setAppointmentNo("0");

        JspRenderServer.RenderedPage page = server.request(ADD_PAGE)
                .post()
                .parameter("function", "provider")
                .parameter("functionid", PROVIDER)
                .render(request -> {
                    signIn(request);
                    Hashtable<String, String> errors = new Hashtable<>();
                    errors.put("desctoolong", "dms.error.descriptionTooLong");
                    request.setAttribute("docerrors", errors);
                    request.setAttribute("completedForm", completed);
                    request.setAttribute("page", ASSEMBLER.assemble(
                            LoggedInInfo.getLoggedInInfoFromSession(request), java.util.Locale.ENGLISH,
                            new DocumentReportViewModelAssembler.Criteria(
                                    request.getContextPath(), "provider", PROVIDER, "all", "active", "0", "add",
                                    null, "", "false", false, completed, errors, null)));
                })
                .assertOk();

        Element addForm = page.document().selectFirst("form[action$=/documentManager/addDocument]");
        assertThat(addForm.selectFirst("#docType option[selected]").val()).isEqualTo("FAKE Unsaved Type");
        assertThat(addForm.selectFirst("#docClass option[selected]").val()).isEqualTo("FAKE Report Class");
        assertThat(addForm.selectFirst("#docSubClass").val()).isEqualTo("FAKE SubClass");
        assertThat(addForm.selectFirst("#docDesc").val()).isEqualTo("FAKE Preserved Title");
        assertThat(addForm.selectFirst("#restrictToProgram").hasAttr("checked")).isTrue();
    }

    @Test
    void shouldContainNoDeadLiteralElRedirects_inDocumentReportAndAddDocument() throws Exception {
        String reportSource = Files.readString(Path.of("src/main/webapp" + REPORT_PAGE));
        String addSource = Files.readString(Path.of("src/main/webapp" + ADD_PAGE));

        assertThat(reportSource).doesNotContain("sendRedirect(\"${ pageContext.request.contextPath }");
        assertThat(addSource).doesNotContain("sendRedirect(\"${ pageContext.request.contextPath }");
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", PROVIDER);
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(new Provider(PROVIDER));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
    }

    private static void clearCachedDocumentDao() throws Exception {
        for (String name : new String[]{"documentDao", "programManager2"}) {
            Field field = EDocUtil.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(null, null);
        }
    }
}
