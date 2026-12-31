/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Renders the Health Care Team pages of the Master Record for a FAKE patient who has a family member
 * and an outside professional, and the search popup its panel opens.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("demographic")
class HealthCareTeamPagesJspIntegrationTest {
    private static final String MANAGE = "/WEB-INF/jsp/demographic/manageHealthCareTeam.jsp";
    private static final String DISPLAY = "/WEB-INF/jsp/demographic/displayHealthCareTeam.jsp";
    private static final String SEARCH = "/WEB-INF/jsp/demographic/procontactSearch.jsp";
    private static final String PEOPLE = "/WEB-INF/jsp/demographic/contactSearch.jsp";
    private static final int PATIENT = 1001;

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        DemographicContact mother = link(71, 7001, DemographicContact.CATEGORY_PERSONAL, "Mother");
        DemographicContact surgeon = link(72, 7002, DemographicContact.CATEGORY_PROFESSIONAL, "FAKE Surgeon");
        DemographicContactDao links = mock(DemographicContactDao.class);
        when(links.findByDemographicNo(PATIENT)).thenReturn(List.of(mother, surgeon));
        when(links.findByDemographicNoAndCategory(PATIENT, DemographicContact.CATEGORY_PERSONAL)).thenReturn(List.of(mother));
        when(links.findByDemographicNoAndCategory(PATIENT, DemographicContact.CATEGORY_PROFESSIONAL)).thenReturn(List.of(surgeon));
        Contact family = new Contact();
        family.setId(7001);
        family.setLastName("FAKE-Family");
        family.setFirstName("Mother");
        ContactDao contacts = mock(ContactDao.class);
        when(contacts.find(7001)).thenReturn(family);
        ProfessionalContact professional = professional(7002, "FAKE-Professional");
        when(contacts.find(7002)).thenReturn(professional);
        when(contacts.search(any(), any(), anyString())).thenReturn(List.of(family));

        ProfessionalContactDao professionals = mock(ProfessionalContactDao.class);
        when(professionals.search(any(), any(), anyString())).thenReturn(List.of(professional));
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        ReflectionTestUtils.setField(specialist, "id", 7003);
        specialist.setLastName("FAKE-Specialist");
        specialist.setFirstName("Directory");
        ProfessionalSpecialistDao specialists = mock(ProfessionalSpecialistDao.class);
        when(specialists.search(anyString())).thenReturn(List.of(specialist));

        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-Patient");
        patient.setFirstName("Pat");
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getClientByDemographicNo(anyInt())).thenReturn(patient);

        server = JspRenderServer.builder(directory)
                .jsp(MANAGE, DISPLAY, SEARCH, PEOPLE)
                .grantRole("doctor", "x")
                .bean(ContactDirectoryService.class, new ContactDirectoryService(contacts, professionals, links, demographics,
                        mock(ProviderDao.class), specialists, mock(ContactSpecialtyDao.class)))
                .bean(DemographicDao.class, demographics)
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(ContactSpecialtyDao.class, mock(ContactSpecialtyDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {MANAGE, DISPLAY})
    void shouldListOnlyTheProfessionals_forAPatientWithAFamilyContact(String page) throws Exception {
        String team = open(server.request(page).parameter("demographicNo", String.valueOf(PATIENT))).body().text();

        assertThat(team).contains("FAKE-Professional").contains("FAKE Surgeon");
        // The family member is kept in Manage Contacts. Remove on this list would delete that entry.
        assertThat(team).doesNotContain("FAKE-Family").doesNotContain("Mother");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Search", "Next Page", "Page suivante", "Derni\u00e8re page"})
    void shouldSearchTheSpecialistDirectoryToo_whateverTheButtonIsCalled(String button) throws Exception {
        // The popup's own buttons send their label, which is translated.
        Document popup = open(server.request(SEARCH).parameter("list", "all").parameter("submit", button)
                .parameter("keyword", "FAKE").header("Accept-Language", "fr-CA"));

        assertThat(popup.body().text()).contains("FAKE-Professional", "FAKE-Specialist");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Search", "Next Page", "Rechercher", "Page suivante"})
    void shouldSearchThePersons_whateverTheButtonIsCalled(String button) throws Exception {
        Document popup = open(server.request(PEOPLE).parameter("submit", button).parameter("keyword", "FAKE")
                .header("Accept-Language", "fr-CA"));

        assertThat(popup.body().text()).contains("FAKE-Family");
    }

    @Test
    void shouldKeepSearchingTheDirectory_whenThePopupSearchesOrTurnsThePage() throws Exception {
        Document panel = open(server.request(SEARCH).parameter("list", "all").parameter("submit", "Search")
                .parameter("keyword", "FAKE"));
        assertThat(panel.select("form[name=titlesearch] input[name=list]").eachAttr("value")).containsExactly("all");
        assertThat(pageLinks(panel)).hasSize(2).allMatch(link -> link.contains("&list=all"));

        // The Contacts editor asks for external professional contacts only.
        Document editor = open(server.request(SEARCH).parameter("submit", "Search").parameter("keyword", "FAKE"));
        assertThat(editor.body().text()).contains("FAKE-Professional").doesNotContain("FAKE-Specialist");
        assertThat(editor.select("input[name=list]")).isEmpty();
        assertThat(pageLinks(editor)).hasSize(2).noneMatch(link -> link.contains("list="));
    }

    private static Document open(JspRenderServer.Request request) throws Exception {
        return request.render(call -> {
            call.getSession().setAttribute("user", "999998");
            call.getSession().setAttribute("userrole", "doctor");
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(call.getSession(), login);
        }).assertOk().document();
    }

    /** The addresses the previous and next page buttons post to. */
    private static List<String> pageLinks(Document popup) {
        return popup.select("script").stream().flatMap(script -> script.data().lines())
                .filter(line -> line.contains("document.nextform.action")).toList();
    }

    private static DemographicContact link(int id, int contactId, String category, String role) {
        DemographicContact link = new DemographicContact();
        ReflectionTestUtils.setField(link, "id", id);
        link.setDemographicNo(PATIENT);
        link.setContactId(String.valueOf(contactId));
        link.setType(DemographicContact.TYPE_CONTACT);
        link.setCategory(category);
        link.setRole(role);
        return link;
    }

    private static ProfessionalContact professional(int id, String lastName) {
        ProfessionalContact contact = new ProfessionalContact();
        contact.setId(id);
        contact.setLastName(lastName);
        contact.setFirstName("Outside");
        return contact;
    }
}
