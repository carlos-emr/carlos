/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocTypeDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocType;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Renders the document viewers and reads the patient and the document type they show for a stored document. */
@Tag("integration")
@Tag("documentManager")
@DisplayName("Stored patient and type of a document in the document viewers")
class DocumentViewerStoredValuesJspIntegrationTest {
    private static final String SHOW = "/WEB-INF/jsp/documentManager/showDocument.jsp";
    private static final String MULTI_PAGE = "/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp";
    private static final String USER = "999998";
    private static final int PATIENT = 7;
    private static final String FILED = "41";
    private static final String NOT_FILED = "42";
    private static final String BLANK_TYPE = "43";
    private static final String WITHOUT_TYPE = "44";

    @TempDir
    static Path directory;
    private static String formerDocumentDirectory;
    private static JspRenderServer server;
    private static ShowDocumentViewModelAssembler showAssembler;
    private static MultiPageDocDisplayViewModelAssembler multiPageAssembler;

    @BeforeAll
    static void startServer() throws Exception {
        formerDocumentDirectory = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", directory.toString());
        Provider user = user();
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProvider(USER)).thenReturn(user);
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-Patient");
        patient.setFirstName("Pat");
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getDemographic(String.valueOf(PATIENT))).thenReturn(patient);
        DocumentDao documents = mock(DocumentDao.class);
        when(documents.findCtlDocsAndDocsByDocNo(41)).thenReturn(List.<Object[]>of(stored(41, PATIENT, "consult")));
        when(documents.findCtlDocsAndDocsByDocNo(42)).thenReturn(List.<Object[]>of(stored(42, -1, "Received Fax")));
        when(documents.findCtlDocsAndDocsByDocNo(43)).thenReturn(List.<Object[]>of(stored(43, -1, "")));
        when(documents.findCtlDocsAndDocsByDocNo(44)).thenReturn(List.<Object[]>of(stored(44, -1, null)));
        List<CtlDocType> offered = Stream.of("consult", "lab").map(name -> {
            CtlDocType type = new CtlDocType();
            type.setDocType(name);
            return type;
        }).toList();
        CtlDocTypeDao types = mock(CtlDocTypeDao.class);
        when(types.findByStatusAndModule(eq(new String[] {"A"}), eq("demographic"))).thenReturn(offered);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        ProviderInboxRoutingDao routes = mock(ProviderInboxRoutingDao.class);
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        QueueDao queues = mock(QueueDao.class);
        TicklerManager ticklers = mock(TicklerManager.class);
        UserPropertyDAO userProperties = mock(UserPropertyDAO.class);
        io.github.carlos_emr.carlos.managers.AppointmentManager appointmentManager =
                mock(io.github.carlos_emr.carlos.managers.AppointmentManager.class);
        showAssembler = new ShowDocumentViewModelAssembler(routes, userProperties, appointments, providers,
                queues, demographics, security, ticklers, appointmentManager);
        multiPageAssembler = new MultiPageDocDisplayViewModelAssembler(routes, providers, demographics,
                security, appointmentManager);

        server = JspRenderServer.builder(directory)
                .jsp(SHOW, MULTI_PAGE)
                .grantRole("doctor", "x", security)
                .bean(ProviderDao.class, providers)
                .bean(DocumentDao.class, documents)
                .bean(ProviderInboxRoutingDao.class, routes)
                .bean(CtlDocTypeDao.class, types)
                .bean(CtlDocumentDao.class, mock(CtlDocumentDao.class))
                .bean(DemographicDao.class, demographics)
                .bean(FaxConfigDao.class, mock(FaxConfigDao.class))
                .bean(OscarAppointmentDao.class, appointments)
                .bean(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class))
                .bean(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class))
                .bean(QueueDao.class, queues)
                .bean(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class))
                .bean(TicklerManager.class, ticklers)
                .bean(UserPropertyDAO.class, userProperties)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
        if (formerDocumentDirectory == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", formerDocumentDirectory);
    }

    @Test
    void shouldNameNobodyAsThePatient_whenTheDocumentHasNoPatient() throws Exception {
        org.jsoup.nodes.Document page = view(SHOW, NOT_FILED);

        assertThat(page.getElementById("assignedPId_42").text()).isEqualTo("Not assigned");
        assertThat(page.getElementById("demofindName42").val()).isEmpty();
        Element split = page.selectFirst("input[data-on-click=documentManager.showDocument.split]");
        assertThat(split).isNotNull();
        assertThat(split.attr("data-doc-id")).isEqualTo("42");
        assertThat(split.attr("data-demo-name")).isEmpty();
    }

    @Test
    void shouldNameThePatient_whenTheDocumentIsFiled() throws Exception {
        org.jsoup.nodes.Document page = view(SHOW, FILED);

        assertThat(page.getElementById("assignedPId_41").text()).isEqualTo("FAKE-Patient,Pat");
        assertThat(page.getElementById("demofindName41").val()).isEqualTo("FAKE-Patient,Pat");
    }

    @ParameterizedTest
    @ValueSource(strings = {SHOW, MULTI_PAGE})
    void shouldSelectTheStoredType_whenItIsNoLongerOffered(String jsp) throws Exception {
        List<Element> options = view(jsp, NOT_FILED).select("select[name=docType] option");

        assertThat(options).extracting(Element::val).containsExactly("", "consult", "lab", "Received Fax");
        assertThat(options).filteredOn(option -> option.hasAttr("selected")).extracting(Element::val)
                .containsExactly("Received Fax");
    }

    @ParameterizedTest
    @CsvSource({SHOW + "," + FILED, SHOW + "," + BLANK_TYPE, SHOW + "," + WITHOUT_TYPE,
            MULTI_PAGE + "," + FILED, MULTI_PAGE + "," + BLANK_TYPE, MULTI_PAGE + "," + WITHOUT_TYPE})
    void shouldOfferOnlyTheActiveTypes_whenTheStoredTypeNeedsNoEntry(String jsp, String documentNo) throws Exception {
        assertThat(view(jsp, documentNo).select("select[name=docType] option")).extracting(Element::val)
                .containsExactly("", "consult", "lab");
    }

    private static org.jsoup.nodes.Document view(String jsp, String documentNo) throws Exception {
        // The inbox adds a name to the address of some documents.
        return server.request(jsp).parameter("segmentID", documentNo).parameter("providerNo", USER)
                .parameter("searchProviderNo", USER).parameter("status", "N").parameter("demoName", "Not, Assigned")
                .render(request -> {
                    signIn(request);
                    LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
                    if (SHOW.equals(jsp)) {
                        request.setAttribute("page", showAssembler.assemble(
                                login, java.util.Locale.ENGLISH, request.getContextPath(),
                                request.getRemoteAddr(), documentNo, null, false));
                    } else {
                        request.setAttribute("page", multiPageAssembler.assemble(
                                login, java.util.Locale.ENGLISH, request.getContextPath(),
                                documentNo, "", USER, USER, "N"));
                    }
                }).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", USER);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(user());
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }

    private static Provider user() {
        Provider provider = new Provider(USER);
        provider.setLastName("FAKE-User");
        provider.setFirstName("Dana");
        provider.setStatus("1");
        return provider;
    }

    private static Object[] stored(int number, int patient, String type) {
        Document document = new Document();
        document.setDocumentNo(number);
        document.setDocdesc("FAKE description");
        document.setDoctype(type);
        document.setDocfilename("FAKE-document.pdf");
        document.setDoccreator(USER);
        document.setResponsible(USER);
        document.setStatus('A');
        document.setContenttype("application/pdf");
        document.setPublic1(0);
        document.setNumberofpages(2);
        document.setObservationdate(new Date(1767225600000L));
        document.setUpdatedatetime(new Date(1767225600000L));
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", patient, number));
        link.setStatus("A");
        return new Object[] {document, link};
    }
}
