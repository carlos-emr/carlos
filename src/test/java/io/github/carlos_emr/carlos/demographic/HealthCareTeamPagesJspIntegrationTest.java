/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.CtlRelationshipsDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.web.Contact2Action;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Renders the Health Care Team pages of the Master Record for a FAKE patient who has a family member
 * and an outside professional.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("demographic")
class HealthCareTeamPagesJspIntegrationTest {
    private static final String MANAGE = "/WEB-INF/jsp/demographic/manageHealthCareTeam.jsp";
    private static final String DISPLAY = "/WEB-INF/jsp/demographic/displayHealthCareTeam.jsp";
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

        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-Patient");
        patient.setFirstName("Pat");
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getClientByDemographicNo(anyInt())).thenReturn(patient);

        server = JspRenderServer.builder(directory)
                .isolateClass(Contact2Action.class)
                .jsp(MANAGE, DISPLAY)
                .grantRole("doctor", "x")
                .bean(ContactDao.class, contacts)
                .bean(ProfessionalContactDao.class, mock(ProfessionalContactDao.class))
                .bean(DemographicContactDao.class, links)
                .bean(DemographicDao.class, demographics)
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(ProfessionalSpecialistDao.class, mock(ProfessionalSpecialistDao.class))
                .bean(ContactSpecialtyDao.class, mock(ContactSpecialtyDao.class))
                .bean(CtlRelationshipsDao.class, mock(CtlRelationshipsDao.class))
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

    private static Document open(JspRenderServer.Request request) throws Exception {
        return request.render(call -> {
            call.getSession().setAttribute("user", "999998");
            call.getSession().setAttribute("userrole", "doctor");
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(call.getSession(), login);
        }).assertOk().document();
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
