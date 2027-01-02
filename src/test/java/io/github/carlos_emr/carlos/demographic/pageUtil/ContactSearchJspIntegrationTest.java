/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.http.HttpServletRequest;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The windows in which a contact is searched, drawn with a directory of one entry of each kind. */
@Tag("integration")
@Tag("demographic")
class ContactSearchJspIntegrationTest {
    private static final String PERSONS = "/demographic/ViewContactSearch";
    private static final String PROFESSIONALS = "/demographic/ViewProContactSearch";
    private static final String SPECIALISTS = "/demographic/ViewProfessionalSpecialistSearch";
    private static final String CONTACTS_EDITOR = "/WEB-INF/jsp/demographic/ManageContacts.jsp";
    private static final String NOTHING_FOUND = "No results were found!";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Contact neighbour = named(new Contact(), "FAKE-Neighbour");
        ProfessionalContact surgeon = named(new ProfessionalContact(), "FAKE-Surgeon");
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(specialist, "id", 7003);
        specialist.setLastName("FAKE-Specialist");
        specialist.setFirstName("Pat");
        ContactDao contacts = mock(ContactDao.class);
        ProfessionalContactDao professionals = mock(ProfessionalContactDao.class);
        ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        for (String keyword : List.of("", "FAKE")) {
            when(contacts.search("search_name", "lastName,firstName", keyword)).thenReturn(List.of(neighbour));
            when(professionals.search("search_name", "lastName,firstName", keyword)).thenReturn(List.of(surgeon));
            when(specialists.search(keyword)).thenReturn(List.of(specialist));
        }
        ContactDirectoryService service = new ContactDirectoryService(contacts, professionals, mock(DemographicContactDao.class),
                mock(DemographicDao.class), mock(ProviderDao.class), specialists, mock(ContactSpecialtyDao.class));
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/demographic/contactSearch.jsp", "/WEB-INF/jsp/demographic/procontactSearch.jsp",
                        "/WEB-INF/jsp/demographic/professionalSpecialistSearch.jsp", CONTACTS_EDITOR)
                .controller(ContactSearchController.class, () -> new ContactSearchController(service))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {PERSONS, PROFESSIONALS, SPECIALISTS})
    void shouldOnlyOfferTheSearch_whenTheWindowOpens(String address) throws Exception {
        Document window = draw(server.open(address));

        assertThat(window.select("form[name=titlesearch] input[name=keyword]")).hasSize(1);
        assertThat(entries(window)).isEmpty();
        assertThat(window.body().text()).doesNotContain(NOTHING_FOUND);
    }

    /** The chart opens the list of specialists with an empty keyword. */
    @ParameterizedTest
    @CsvSource({PERSONS + ",FAKE-Neighbour", PROFESSIONALS + ",FAKE-Surgeon", SPECIALISTS + ",FAKE-Specialist"})
    void shouldListTheWholeDirectory_forAnEmptyKeyword(String address, String entry) throws Exception {
        assertThat(entries(draw(server.open(address).parameter("keyword", ""))).eachText()).singleElement().asString().contains(entry);
    }

    @ParameterizedTest
    @ValueSource(strings = {PERSONS, PROFESSIONALS, SPECIALISTS})
    void shouldSayThatNobodyIsFound_whenNoEntryHasTheName(String address) throws Exception {
        Document window = draw(server.open(address).post().parameter("keyword", "Nobody"));

        assertThat(entries(window)).isEmpty();
        assertThat(window.body().text()).contains(NOTHING_FOUND);
    }

    @Test
    void shouldListTheSpecialistsToo_forTheHealthCareTeam() throws Exception {
        Document window = draw(server.open(PROFESSIONALS).parameter("keyword", "FAKE").parameter("list", "all"));

        assertThat(entries(window).eachText()).hasSize(2).anyMatch(entry -> entry.contains("FAKE-Specialist"));
        assertThat(window.getElementById("procontactSearch_searchTools").hasAttr("hidden")).isTrue();
        assertThat(window.select("form[name=titlesearch] input[name=list]").eachAttr("value")).containsExactly("all");
    }

    @Test
    void shouldListNoSpecialists_forTheContactsEditor() throws Exception {
        Document window = draw(server.open(PROFESSIONALS).post().parameter("keyword", "FAKE"));

        assertThat(entries(window).eachText()).singleElement().asString().contains("FAKE-Surgeon");
        assertThat(window.getElementById("procontactSearch_searchTools").hasAttr("hidden")).isFalse();
        assertThat(window.select("input[name=list]")).isEmpty();
    }

    /** An external professional (2) for the row of the contacts editor that asks for one, otherwise a specialist (3). */
    @ParameterizedTest
    @CsvSource({",3", "2,2", "3,3", "0,3", "2x,3"})
    void shouldOfferToAddTheKindOfContact_thatTheOpenerChooses(String asked, String offered) throws Exception {
        JspRenderServer.Request request = server.open(PROFESSIONALS).parameter("keyword", "FAKE")
                .parameter("form", "contactForm").parameter("elementName", "contact_1.contactName").parameter("elementId", "contact_1.contactId");

        Document window = draw(asked == null ? request : request.parameter("contactType", asked));

        assertThat(window.select("form[name=titlesearch] input[name=contactType]").eachAttr("value")).containsExactly(offered);
        String link = window.select("a[href*=/demographic/ContactAddProfessional]").attr("href");
        assertThat(URI.create(link).getQuery().split("&")).contains("contactType=" + offered, "keyword=FAKE",
                "parentForm=contactForm", "parentElementName=contact_1.contactName", "parentElementId=contact_1.contactId");
    }

    @Test
    void shouldAskForExternalProfessionals_fromTheirRowOfTheContactsEditor() throws Exception {
        ManageContactsViewModelAssembler assembler = new ManageContactsViewModelAssembler(mock(DemographicDao.class));
        AtomicReference<String> contextPath = new AtomicReference<>("");
        Document editor = server.request(CONTACTS_EDITOR).render(prepared -> {
            signIn(prepared);
            String ctx = prepared.getContextPath() != null ? prepared.getContextPath() : "";
            contextPath.set(ctx);
            prepared.setAttribute("contacts", List.of());
            prepared.setAttribute("procontacts", List.of());
            prepared.setAttribute("page", assembler.assemble(ctx, 1001, List.of(), List.of(), prepared.getLocale()));
        }).assertOk().document();

        assertThat(editor.getElementById("scrollNumber1").attr("data-start"))
                .isEqualTo("demographic.manage-contacts");
        JsonNode settings = new ObjectMapper().readTree(
                editor.getElementById("scrollNumber1").attr("data-settings"));
        assertThat(settings.path("proContactSearchUrl").asText())
                .isEqualTo(contextPath.get() + PROFESSIONALS);
        assertThat(settings.path("contactType").asInt()).isEqualTo(2);
        assertThat(editor.select("script[src]").eachAttr("src"))
                .anySatisfy(src -> assertThat(src).matches(".*/js/demographic/manage-contacts\\.js(\\?v=.*)?$"));

        String script = Files.readString(Path.of("src/main/webapp/js/demographic/manage-contacts.js"));
        assertThat(script).contains(
                "function searchProContact(nameEl, valueEl) {",
                "form: 'contactForm'",
                "contactType: String(settings.contactType)",
                "openSearchPopup(settings.proContactSearchUrl + '?' + params.toString());",
                "else if (type === String(settings.contactType)) {",
                "searchProContact('procontact_' + id + '.contactName', 'procontact_' + id + '.contactId');");
        String rowScript = Files.readString(Path.of("src/main/webapp/js/demographic/procontact.js"));
        assertThat(rowScript).contains(
                "'procontact.search'",
                "window.doProfessionalSearch(control.dataset.rowId);");
        String rowJsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/demographic/procontact.jsp"));
        assertThat(rowJsp).contains("data-on-click=\"procontact.search\"");
    }

    private static Document draw(JspRenderServer.Request request) throws Exception {
        return request.render(ContactSearchJspIntegrationTest::signIn).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("user", "999998");
        request.getSession().setAttribute("userrole", "doctor");
    }

    /** The lines that can be picked. */
    private static Elements entries(Document window) {
        return window.select("tr[data-on-click=contact-search.select], tr[data-on-click=procontact-search.select], tr[data-on-click=specialist-search.select]");
    }

    private static <T extends Contact> T named(T contact, String lastName) {
        contact.setId(7001);
        contact.setLastName(lastName);
        contact.setFirstName("Pat");
        return contact;
    }
}
