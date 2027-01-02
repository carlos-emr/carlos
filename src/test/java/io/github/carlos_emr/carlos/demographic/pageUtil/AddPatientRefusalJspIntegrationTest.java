/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the whole Add Patient page as {@code demographic/DemographicAddRecord} answers a refused
 * registration: the reason above the form, and the form with everything the user entered. The form
 * is {@code autocomplete="off"}, so going back in the browser would bring it back empty.
 */
@Tag("integration")
@Tag("demographic")
@DisplayName("Add Patient page after a refused registration")
class AddPatientRefusalJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/demographic/phonePostback.jsp";
    private static final String TOKEN = "FAKE-first-rendering";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(PAGE, "/WEB-INF/jsp/demographic/add.jsp")
                .servlet("/demographic/ViewZdemographicFullTitleSearch", new HttpServlet() {
                    @Override
                    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
                        response.getWriter().write("<div id=\"stand-in-patient-search\"></div>");
                    }
                })
                .bean(SecurityInfoManager.class, holdingBothRoles(mock(SecurityInfoManager.class)))
                .bean(SecObjPrivilegeDao.class, rights())
                .bean(WaitingListNameDao.class, mock(WaitingListNameDao.class))
                .bean(LookupListManager.class, mock(LookupListManager.class))
                .bean(PartialDateDao.class, mock(PartialDateDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @Test
    void shouldNameThePatientAndKeepTheEntries_whenTheHealthNumberIsAlreadyUsed() throws Exception {
        Document page = refused(request -> {
            Demographic other = new Demographic(77);
            other.setLastName("FAKE-<b>Other");
            other.setFirstName("Pat");
            request.setAttribute("hinDuplicateDemo", other);
        });

        Element alert = refusal(page);
        assertThat(alert.text()).contains("Unable to create demographic", "HIN is already in use", "FAKE-<b>Other, Pat");
        assertThat(alert.select("b")).isEmpty();
        Element link = alert.selectFirst("a");
        assertThat(link.attr("href")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/demographic/DemographicEdit?demographic_no=77");
        // A link in this window would leave the entries behind.
        assertThat(link.attr("target")).isEqualTo("_blank");
        assertKeepsTheEntries(page);
    }

    @Test
    void shouldListEachFieldAndKeepTheEntries_whenAFieldIsTooLong() throws Exception {
        Document page = refused(request -> request.setAttribute("fieldLengthValidationErrors",
                List.of("FAKE first <i>field", "FAKE second field")));

        Element alert = refusal(page);
        assertThat(alert.select("li").eachText()).containsExactly("FAKE first <i>field", "FAKE second field");
        assertThat(alert.select("i")).isEmpty();
        assertKeepsTheEntries(page);
    }

    @Test
    void shouldShowTheRequiredFieldsAndKeepTheEntries_whenRegistrationIsIncomplete() throws Exception {
        Document page = refused(request -> {
            request.setAttribute("missingRegistrationName", Boolean.TRUE);
            request.setAttribute("missingRegistrationSex", Boolean.TRUE);
        });

        assertThat(refusal(page).text()).contains("Last Name, First Name", "You must select a Sex.");
        assertKeepsTheEntries(page);
    }

    @Test
    void shouldAskForAConsentChoiceAndKeepTheEntries_whenTheConsentIsInvalid() throws Exception {
        Document page = refused(request -> request.setAttribute("invalidConsent", Boolean.TRUE));

        assertThat(refusal(page).text()).contains("Select a valid consent option");
        assertKeepsTheEntries(page);
    }

    @Test
    void shouldShowNoRefusal_whenAPhoneNumberIsRefused() throws Exception {
        assertThat(refused(request -> { }).select("#registrationRefusal")).isEmpty();
    }

    @Test
    void shouldSendNoProgramAdmission_forANewPatient() throws Exception {
        // Program admissions are retired: nothing on the server would read them.
        assertThat(refused(request -> { }).select("[name=rps], [name=sp]")).isEmpty();
    }

    @Test
    void shouldHandTheLaboratorysProvinceToTheScript_whenTheListIsFilledByIt() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        String before = properties.getProperty("iso3166.2.enabled");
        properties.setProperty("iso3166.2.enabled", "true");
        try {
            Document page = server.request(PAGE).post().parameter("prefill_province", "QC\"><b>")
                    .render(attributes -> {
                        prepare(attributes);
                        attributes.setAttribute("phoneMessagesByInput", Map.of());
                        attachAddPage(attributes);
                    }).assertOk().document();

            Element list = page.getElementById("province");
            assertThat(list.select("option")).isEmpty();
            assertThat(list.attr("data-lab-province")).isEqualTo("QC\"><b>");
            assertThat(FieldNames.of(page, "select[name=province]")).containsExactly("Province :");
            assertThat(page.getElementById("residentialProvince").hasAttr("data-lab-province")).isFalse();
        } finally {
            if (before == null) properties.remove("iso3166.2.enabled");
            else properties.setProperty("iso3166.2.enabled", before);
        }
    }

    @Test
    void shouldNameTheProvinceList_forAScreenReader() throws Exception {
        assertThat(FieldNames.of(refused(request -> { }), "select[name=province]")).containsExactly("Province :");
    }

    @Test
    void shouldLeaveOutThePatientSearch_whenTheUserMayNotSearch() throws Exception {
        assertThat(refused(request -> { }).select("#stand-in-patient-search")).hasSize(1);

        // The search refuses a user without the right with an error page, which would show inside this one.
        Document page = refused(request -> request.getSession().setAttribute("userrole", "receptionist"));
        assertThat(page.select("#stand-in-patient-search")).isEmpty();
        assertKeepsTheEntries(page);
    }

    /** Both roles hold every right, except that a receptionist may not search patients, as the seed has it. */
    private static SecObjPrivilegeDao rights() {
        SecObjPrivilegeDao doctor = JspRenderServer.privilegeDaoGranting("doctor", "x");
        SecObjPrivilegeDao receptionist = JspRenderServer.privilegeDaoGranting("receptionist", "x");
        SecObjPrivilegeDao rights = mock(SecObjPrivilegeDao.class);
        when(rights.findByObjectNames(any())).thenAnswer(call -> {
            Collection<String> names = call.getArgument(0);
            List<SecObjPrivilege> rows = new ArrayList<>(doctor.findByObjectNames(names));
            if (!names.contains("_search")) rows.addAll(receptionist.findByObjectNames(names));
            return rows;
        });
        return rights;
    }

    private static SecurityInfoManager holdingBothRoles(SecurityInfoManager access) {
        List<Secuserrole> held = Stream.of("doctor", "receptionist").map(role -> {
            Secuserrole assignment = new Secuserrole();
            assignment.setRoleName(role);
            return assignment;
        }).toList();
        when(access.getRoles(any())).thenReturn(held);
        return access;
    }

    private static Element refusal(Document page) {
        Element alert = page.getElementById("registrationRefusal");
        assertThat(alert).as("the reason for the refusal").isNotNull();
        assertThat(alert.attr("role")).isEqualTo("alert");
        assertThat(alert.closest("form")).isNull();
        return alert;
    }

    private static void assertKeepsTheEntries(Document page) {
        FormElement form = (FormElement) page.getElementById("adddemographic");
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/demographic/DemographicAddRecord");
        for (Map.Entry<String, String> entry : entries().entrySet()) {
            assertThat(form.formData().stream().filter(field -> field.key().equals(entry.getKey()))
                    .map(org.jsoup.Connection.KeyVal::value)).as(entry.getKey()).containsExactly(entry.getValue());
        }
        // The refused claim was released: the same rendering goes on, so a retry cannot add two patients.
        assertThat(form.select("input[name=" + FormSubmissionGuard.PARAMETER + "]").val()).isEqualTo(TOKEN);
        assertThat(form.select("input[name=homePhoneBinding]").val()).isEqualTo("clinic:905-");
    }

    private static Map<String, String> entries() {
        return Map.ofEntries(Map.entry("last_name", "FAKE-TYPED"), Map.entry("first_name", "Sam \"S\""),
                Map.entry("hin", "9876543225"), Map.entry("address", "1 FAKE Street"), Map.entry("sex", "F"),
                Map.entry("phone", "604-555-0123"), Map.entry("year_of_birth", "1990"), Map.entry("month_of_birth", "01"),
                Map.entry("date_of_birth", "15"), Map.entry("content", "FAKE note\nsecond line"),
                // A status the user added with the Add New button beside the list.
                Map.entry("patient_status", "FAKE-NEW"));
    }

    /** The page of a registration the save refused for the reason {@code reason} records. */
    private static Document refused(Consumer<HttpServletRequest> reason) throws Exception {
        var request = server.request(PAGE).post().parameter(FormSubmissionGuard.PARAMETER, TOKEN)
                .parameter("homePhoneBinding", "clinic:905-");
        for (Map.Entry<String, String> entry : entries().entrySet()) {
            request.parameter(entry.getKey(), entry.getValue());
        }
        return request.render(attributes -> {
            prepare(attributes);
            attributes.setAttribute("phoneMessagesByInput", Map.of());
            reason.accept(attributes);
            attachAddPage(attributes);
        }).assertOk().document();
    }

    private static void attachAddPage(HttpServletRequest request) {
        SecurityInfoManager searchSecurity = mock(SecurityInfoManager.class);
        when(searchSecurity.hasPrivilege(any(), org.mockito.ArgumentMatchers.eq("_search"),
                org.mockito.ArgumentMatchers.eq("r"), org.mockito.ArgumentMatchers.isNull()))
                .thenAnswer(call -> "doctor".equals(request.getSession().getAttribute("userrole")));
        DemographicDao demographics = (DemographicDao) request.getAttribute("demographicDao");
        DemographicAddViewModelAssembler assembler = new DemographicAddViewModelAssembler(
                searchSecurity,
                demographics,
                (WaitingListNameDao) request.getAttribute("waitingListNameDao"),
                (EFormDao) request.getAttribute("eformDao"),
                (ProgramManager2) request.getAttribute("programManager2"),
                (ProfessionalSpecialistDao) request.getAttribute("professionalSpecialistDao"),
                mock(LookupListManager.class));
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        CarlosProperties properties = (CarlosProperties) request.getAttribute("oscarProps");
        request.setAttribute("addPage", assembler.assemble(
                request,
                login,
                properties,
                "ON",
                "",
                "ON",
                "ON",
                "",
                "905-",
                "2026-12-24",
                List.of(),
                List.of(),
                List.of()));
    }

    /** The session a doctor's login leaves, and what DemographicAddController sets for the page. */
    private static void prepare(HttpServletRequest request) {
        var session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", "999998");
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("FAKE");
        session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        Provider provider = new Provider("999998");
        provider.setLastName("FAKE-Doctor");
        provider.setFirstName("Dana");
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);

        CarlosProperties properties = CarlosProperties.getInstance();
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getRosterStatuses()).thenReturn(List.of());
        when(demographics.search_ptstatus()).thenReturn(List.of());
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProvidersByRole(any())).thenReturn(List.of());
        request.setAttribute("curUser_no", "999998");
        request.setAttribute("oscarProps", properties);
        request.setAttribute("recordScripts", MasterRecordScriptOptions.from(properties, false));
        request.setAttribute("prov", "ON");
        request.setAttribute("curYear", "2026");
        request.setAttribute("curMonth", "12");
        request.setAttribute("curDay", "24");
        request.setAttribute("billingCentre", "");
        request.setAttribute("defaultCity", "");
        request.setAttribute("countryList", List.of());
        request.setAttribute("userPropertyDAO", mock(UserPropertyDAO.class));
        request.setAttribute("HCType", "ON");
        request.setAttribute("defaultProvince", "ON");
        request.setAttribute("defaultSex", "");
        request.setAttribute("pNames", ProvinceNames.getInstance());
        request.setAttribute("privateConsentEnabled", Boolean.FALSE);
        request.setAttribute("consentTypes", List.of());
        request.setAttribute("today", "2026-12-24");
        request.setAttribute("doctors", List.of());
        request.setAttribute("nurses", List.of());
        request.setAttribute("midwifes", List.of());
        request.setAttribute("providerDao", providers);
        request.setAttribute("demographicDao", demographics);
        request.setAttribute("waitingListNameDao", mock(WaitingListNameDao.class));
        request.setAttribute("eformDao", mock(EFormDao.class));
        request.setAttribute("programDao", mock(ProgramDao.class));
        request.setAttribute("programManager", mock(ProgramManager.class));
        request.setAttribute("programManager2", mock(ProgramManager2.class));
        request.setAttribute("professionalSpecialistDao", mock(ProfessionalSpecialistDao.class));
    }
}
