/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocType;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.documentManager.actions.IncomingDocumentsController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Draws the page with a real PDF in the queue, in both filing modes. */
@Tag("integration")
@Tag("documentManager")
class IncomingDocsJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/documentManager/incomingDocs.jsp";
    private static final String NAME = "FAKE \"scan\" & <b>'2'<i>.pdf";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static String directoryBefore;

    @BeforeAll
    static void startServer() throws Exception {
        directoryBefore = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", directory.toString());
        Files.createDirectories(directory.resolve("1/Fax"));
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage());
            pdf.addPage(new PDPage());
            pdf.save(Files.createDirectories(directory.resolve("1/File")).resolve(NAME).toFile());
        }
        CtlDocTypeDao dao = mock(CtlDocTypeDao.class);
        List<CtlDocType> types = List.of(type("Lab", "A"), type("Retired", "I"), type("Other", "H"));
        when(dao.findByStatusAndModule(any(String[].class), eq("demographic"))).thenAnswer(call -> {
            List<String> statuses = Arrays.asList(call.getArgument(0, String[].class));
            return types.stream().filter(type -> statuses.contains(type.getStatus())).toList();
        });
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        QueueDao queues = mock(QueueDao.class);
        when(queues.getQueues()).thenReturn(List.of(new Hashtable<>(Map.of("id", 1, "queue", "default")),
                new Hashtable<>(Map.of("id", 7, "queue", "FAKE <i>North</i>"))));
        DemographicDao patients = mock(DemographicDao.class);
        Demographic patient = new Demographic();
        patient.setLastName("FAKE-O'Neil");
        patient.setFirstName("\"Test\"");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        patient.setProviderNo("101");
        when(patients.getDemographic("11")).thenReturn(patient);
        UserPropertyDAO properties = mock(UserPropertyDAO.class);
        IncomingDocumentsViewModelAssembler assembler = new IncomingDocumentsViewModelAssembler(queues,
                mock(CtlDocClassDao.class), mock(ProviderLabRoutingDao.class), patients, properties);
        server = JspRenderServer.builder(Files.createDirectories(directory.resolve("web"))).jsp(PAGE).grantRole("doctor", "x", rights)
                .bean(CtlDocTypeDao.class, dao)
                .controller(IncomingDocumentsController.class, () -> new IncomingDocumentsController(assembler,
                        new IncomingDocumentPreferencesService(properties), rights))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        if (directoryBefore == null) {
            CarlosProperties.getInstance().remove("INCOMINGDOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", directoryBefore);
        }
    }

    private static Document page(String... parameters) throws Exception {
        JspRenderServer.Request request = server.open("/documentManager/ViewIncomingDocs");
        for (int i = 0; i < parameters.length; i += 2) {
            request = request.parameter(parameters[i], parameters[i + 1]);
        }
        return request.render(setup -> {
            PageServletFixture.signIn(setup.getSession());
            setup.getSession().setAttribute("userrole", "doctor");
        }).assertOk().document();
    }

    @ParameterizedTest
    @CsvSource({"Normal,0", "Fast,2"})
    void shouldExcludeRetiredTypesFromOptionsAndShortcuts_whenRenderingBothModes(String mode, int shortcuts) throws Exception {
        assertThat(EDocUtil.getDoctypes("demographic")).contains("Retired");

        Document page = page("queueId", "1", "entryMode", mode);

        assertThat(page.select("#docType option").eachAttr("value")).containsExactly("", "Lab", "Other");
        var buttons = page.select("input[data-on-click=documentManager.incomingDocs.selectDocType]");
        assertThat(buttons).hasSize(shortcuts);
        for (var button : buttons) {
            // The number of a button is the place of its type in the list below.
            int place = Integer.parseInt(button.attr("data-index"));
            assertThat(page.select("#docType option").get(place).attr("value")).isEqualTo(button.attr("title"));
        }
        assertThat(page.select("#entryModeList option[selected]").eachAttr("value")).containsExactly(mode);
    }

    @Test
    void shouldShowTheOpenDocument_withItsNameAsText() throws Exception {
        Document page = page("queueId", "1", "pdfDir", "File", "imageType", "Image");

        assertThat(page.select("#SelectPdfList option").eachAttr("value")).containsExactly("", NAME);
        assertThat(page.select("#SelectPageList option").eachText()).hasSize(3).endsWith("1", "2");
        assertThat(page.select("fieldset legend b").eachText()).contains(NAME);
        assertThat(page.select("legend b b")).isEmpty();
        assertThat(page.select("#queueList option").eachText()).containsExactly("default", "FAKE <i>North</i>");
        assertThat(page.select("#queueList option[selected]").eachAttr("value")).containsExactly("1");
        assertThat(page.select("#imageTypeList option[selected]").eachAttr("value")).containsExactly("Image");
        String revision = StoredDocumentRevision.sha256(directory.resolve("1/File").resolve(NAME));
        assertThat(page.select("input[name=sourceRevision]").eachAttr("value")).containsExactly(revision, revision);
        assertThat(page.select("[role=alert]").stream().filter(alert -> !alert.text().isBlank())).isEmpty();
    }

    /** A list that nobody has touched sends nothing, so that opening a document stores no preference. */
    @Test
    void shouldSendNoChoice_untilAListIsUsed() throws Exception {
        Document page = page("queueId", "1", "pdfDir", "File");

        assertThat(page.select("form[name=PdfInfoForm] [name^=default]")).hasSize(3)
                .allMatch(field -> field.hasAttr("disabled"));
        assertThat(page.select("form[name=PdfInfoForm]").attr("action"))
                .isEqualTo("/carlos/documentManager/ViewIncomingDocs");
        assertThat(page.select("#forms_").attr("action")).isEqualTo("ManageDocumentAddIncoming");
        assertThat(page.select("[name=method], [name=pdfAction]")).isEmpty();
    }

    @Test
    void shouldOfferThePatientsOfTheLastFilings_inTheFastMode() throws Exception {
        Document page = page("queueId", "1", "entryMode", "Fast", "lastdemographic_no", "11");

        var button = page.getElementById("demvalueid11");
        assertThat(button.attr("value")).isEqualTo("FAKE-O'Neil, \"Test\" (1980-01-02)");
        assertThat(button.attr("data-on-click")).isEqualTo("documentManager.incomingDocs.choosePatient");
        assertThat(button.attr("data-demographic-no")).isEqualTo("11");
        assertThat(button.attr("data-label")).isEqualTo("FAKE-O'Neil, \"Test\" (1980-01-02)");
        assertThat(button.attr("data-mrp-no")).isEqualTo("101");
    }

    private static CtlDocType type(String name, String status) {
        CtlDocType type = new CtlDocType();
        type.setDocType(name);
        type.setStatus(status);
        return type;
    }
}
