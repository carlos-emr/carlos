/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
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
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the two document viewers in a session that has not opened the schedule, which is what fills
 * the session's {@code providerBean}. The list of linked providers must still show names.
 */
@Tag("integration")
@Tag("documentManager")
@DisplayName("Linked providers of a document in the document viewers")
class LinkedProviderNamesJspIntegrationTest {
    private static final String SHOW = "/WEB-INF/jsp/documentManager/showDocument.jsp";
    private static final String MULTI_PAGE = "/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp";
    private static final String USER = "999998";
    /** Has left the clinic. */
    private static final String GONE = "102";
    /** A number no provider record holds, as an import can leave behind. */
    private static final String UNKNOWN = "999";
    /** Stands for "nobody" in the routing table. */
    private static final String UNCLAIMED = "0";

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
        Provider user = provider(USER, "FAKE-User", "1");
        Provider gone = provider(GONE, "FAKE-Gone", "0");
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProvider(USER)).thenReturn(user);
        when(providers.getProvider(GONE)).thenReturn(gone);
        DocumentDao documents = mock(DocumentDao.class);
        when(documents.findCtlDocsAndDocsByDocNo(42)).thenReturn(List.<Object[]>of(storedDocument()));
        List<ProviderInboxItem> links = List.of(link(USER), link(GONE), link(UNKNOWN), link(UNCLAIMED));
        ProviderInboxRoutingDao routes = mock(ProviderInboxRoutingDao.class);
        when(routes.getProvidersWithRoutingForDocument("DOC", 42)).thenReturn(links);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        UserPropertyDAO userProperties = mock(UserPropertyDAO.class);
        OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
        QueueDao queues = mock(QueueDao.class);
        DemographicDao demographics = mock(DemographicDao.class);
        TicklerManager ticklers = mock(TicklerManager.class);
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
                .bean(CtlDocTypeDao.class, mock(CtlDocTypeDao.class))
                .bean(CtlDocumentDao.class, mock(CtlDocumentDao.class))
                .bean(DemographicDao.class, demographics)
                .bean(FaxConfigDao.class, mock(FaxConfigDao.class))
                .bean(OscarAppointmentDao.class, appointments)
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

    @ParameterizedTest
    @ValueSource(strings = {SHOW, MULTI_PAGE})
    void shouldNameTheLinkedProviders_whenTheScheduleWasNotOpened(String page) throws Exception {
        List<Element> linked = server.request(page).parameter("segmentID", "42").parameter("providerNo", USER)
                .parameter("searchProviderNo", USER).parameter("status", "N")
                .render(request -> {
                    signIn(request);
                    LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
                    if (SHOW.equals(page)) {
                        request.setAttribute("page", showAssembler.assemble(
                                login, java.util.Locale.ENGLISH, request.getContextPath(),
                                request.getRemoteAddr(), "42", null, false));
                    } else {
                        request.setAttribute("page", multiPageAssembler.assemble(
                                login, java.util.Locale.ENGLISH, request.getContextPath(),
                                "42", "", USER, USER, "N"));
                    }
                }).assertOk()
                .document().select("td:contains(Linked Providers) > ul > li");

        assertThat(linked).extracting(Element::ownText)
                .containsExactly("FAKE-User, Dana", "FAKE-Gone, Dana (Inactive)", UNKNOWN);
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", USER);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider(USER, "FAKE-User", "1"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }

    private static Provider provider(String number, String lastName, String status) {
        Provider provider = new Provider(number);
        provider.setLastName(lastName);
        provider.setFirstName("Dana");
        provider.setStatus(status);
        return provider;
    }

    private static ProviderInboxItem link(String provider) {
        ProviderInboxItem link = new ProviderInboxItem();
        link.setProviderNo(provider);
        link.setStatus("N");
        return link;
    }

    private static Object[] storedDocument() {
        Document document = new Document();
        document.setDocumentNo(42);
        document.setDocdesc("FAKE description");
        document.setDoctype("consult");
        document.setDocfilename("FAKE-document.pdf");
        document.setDoccreator(USER);
        document.setResponsible(USER);
        document.setStatus('A');
        document.setContenttype("application/pdf");
        document.setPublic1(0);
        document.setNumberofpages(1);
        document.setObservationdate(new Date(1767225600000L));
        document.setUpdatedatetime(new Date(1767225600000L));
        CtlDocument unfiled = new CtlDocument();
        unfiled.setId(new CtlDocumentPK("demographic", -1, 42));
        unfiled.setStatus("A");
        return new Object[] {document, unfiled};
    }
}
