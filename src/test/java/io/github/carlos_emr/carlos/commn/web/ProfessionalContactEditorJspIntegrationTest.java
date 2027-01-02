/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.ContactSpecialty;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the professional contact editor with the request {@link ProfessionalContactController}
 * leaves when it opens a contact and when it refuses a stale or invalid specialist edit. The page
 * carries {@code specialistEditVersion} back to the server, shows the localized
 * {@code contact.specialist.editRefused} alert on a refusal, takes {@code contactType} from the
 * controller and not from the posted parameter, writes the address into a textarea so its line
 * breaks survive, and keeps a stored province the list does not know (or a compound one) as the
 * selected option instead of silently picking another (#6134, #6336).
 *
 * <p>{@code ProfessionalContactControllerUnitTest} pins the attributes and the 409 status; the
 * packaged consultation-correctness check saves through the page in Ontario but never reads the
 * alert.</p>
 */
@Tag("integration")
@Tag("demographic")
class ProfessionalContactEditorJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/demographic/addEditProfessionalContact.jsp";
    private static final String ADDRESS = "1 Fake St\nTestville ON";
    private static final String RENDERED_VERSION = "FAKE-rendered-version-0f3a";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr-CA"})
    void shouldShowTheRefusalAndKeepTheEntries_whenAStaleSpecialistEditIsRefused(String language)
            throws Exception {
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language));

        Document html = server.request(PAGE)
                .header("Accept-Language", language)
                // The type that the controller found out counts, not the posted one.
                .parameter("contactType", String.valueOf(DemographicContact.TYPE_CONTACT))
                .post()
                .render(ProfessionalContactEditorJspIntegrationTest::refuseStaleSpecialistEdit)
                .assertOk()
                .document();

        Elements alerts = html.select("form#addEditProfessionalForm div.alert-danger[role=alert]");
        assertThat(alerts).hasSize(1);
        assertThat(alerts.first().text()).isEqualTo(bundle.getString("contact.specialist.editRefused"));
        assertThat(field(html, "specialistEditVersion").val()).isEqualTo(RENDERED_VERSION);
        assertThat(html.getElementById("contactType").val())
                .isEqualTo(String.valueOf(DemographicContact.TYPE_PROFESSIONALSPECIALIST));
        assertThat(field(html, "workPhoneExtension").attr("data-carlos-phone-joined-base"))
                .isEqualTo("workPhone");
        assertThat(html.getElementById("carlosPhoneMessages").attr("data-extension-needs-number"))
                .isEqualTo(bundle.getString("phone.error.extensionNeedsNumber"));
        assertThat(field(html, "id").val()).isEqualTo("37");
        assertThat(field(html, "demographicContactId").val()).isEqualTo("71");
        assertThat(html.getElementById("firstName").val()).isEqualTo("FAKE-Edited");
        assertThat(html.getElementById("workPhone").val()).isEqualTo("555-0100");
        Element address = html.getElementById("address");
        assertThat(address.tagName()).isEqualTo("textarea");
        assertThat(address.wholeText()).isEqualTo(ADDRESS);
        assertThat(selectedProvinces(html)).containsExactly("ZZ");
    }

    @Test
    void shouldPostTheContactTypeAndShowNoAlert_whenOpeningANewContact() throws Exception {
        Document html = server.render(PAGE, request -> {
            request.setAttribute("contact", new ProfessionalContact());
            request.setAttribute("contactType", DemographicContact.TYPE_CONTACT);
            request.setAttribute("demographicContactId", 0);
            request.setAttribute("specialties", List.of());
            request.setAttribute("healthCareTeamEnabled", true);
        }).assertOk().document();

        assertThat(html.select("div.alert-danger")).isEmpty();
        assertThat(html.getElementById("contactType").val()).isEqualTo(String.valueOf(DemographicContact.TYPE_CONTACT));
        assertThat(field(html, "workPhoneExtension").attr("data-carlos-phone-joined-base")).isEmpty();
        // A new contact has no version yet, but the form always carries the field back.
        assertThat(html.select("form#addEditProfessionalForm input[name='specialistEditVersion']")).hasSize(1);
        assertThat(field(html, "specialistEditVersion").val()).isEmpty();
        assertThat(html.select("input[name='id']")).isEmpty();
        assertThat(html.getElementById("address").tagName()).isEqualTo("textarea");
    }

    static Stream<Arguments> storedProvinces() {
        return Stream.of(
                Arguments.of(37, "ZZ", "ZZ", true),
                Arguments.of(37, "ON|PE", "ON|PE", true),
                Arguments.of(37, "ON", "ON", false),
                // An existing contact without a province keeps none rather than taking the clinic's region.
                Arguments.of(37, "", "", true),
                Arguments.of(null, "BC", "BC", false));
    }

    @ParameterizedTest(name = "contact {0}, province \"{1}\"")
    @MethodSource("storedProvinces")
    void shouldSelectExactlyTheStoredProvince_whenTheFormOpens(Integer contactId, String province,
            String selected, boolean keptAsExtraOption) throws Exception {
        ProfessionalContact contact = new ProfessionalContact();
        contact.setId(contactId);
        contact.setLastName("FAKE-Specialist");
        contact.setProvince(province);

        Document html = server.render(PAGE, request -> {
            request.setAttribute("contact", contact);
            request.setAttribute("specialties", List.of());
            request.setAttribute("healthCareTeamEnabled", true);
        }).assertOk().document();

        assertThat(selectedProvinces(html)).containsExactly(selected);
        Element first = html.getElementById("province").child(0);
        if (keptAsExtraOption) {
            assertThat(first.attr("value")).isEqualTo(selected);
            assertThat(first.text()).isEqualTo(selected);
        } else {
            assertThat(first.attr("value")).isEqualTo("AB");
        }
    }

    static Stream<Arguments> storedRoles() {
        return Stream.of(
                // The four roles of the Contacts editor are not names of a specialty.
                Arguments.of("Family Doctor", "Family Doctor", "Family Doctor"),
                Arguments.of("Referring Doctor", "Referring Doctor", "Referring Doctor"),
                Arguments.of("FAKE \"role\" <b>", "FAKE \"role\" <b>", "FAKE \"role\" <b>"),
                // The id of a specialty that left the list.
                Arguments.of("999", "999", "999"),
                Arguments.of("64", "64", "FAKE Cardiology"));
    }

    @ParameterizedTest(name = "role \"{0}\"")
    @MethodSource("storedRoles")
    void shouldOpenTheWholeFormAndKeepTheRole_whenATeamMemberIsEdited(String role, String value, String label)
            throws Exception {
        ProfessionalContact contact = new ProfessionalContact();
        contact.setId(37);
        contact.setLastName("FAKE-Contact");
        contact.setFirstName("FAKE-External");

        // What the controller sets for a role that is not the name of a specialty.
        Document html = server.render(PAGE, request -> {
            request.setAttribute("contact", contact);
            request.setAttribute("specialties", List.of(specialty(12, "FAKE Dermatology"), specialty(64, "FAKE Cardiology")));
            request.setAttribute("contactRole", role);
            request.setAttribute("demographicContactId", 71);
            request.setAttribute("contactType", DemographicContact.TYPE_CONTACT);
            request.setAttribute("healthCareTeamEnabled", true);
        }).assertOk().document();

        Elements selected = html.getElementById("specialty").select("option[selected]");
        assertThat(selected).hasSize(1);
        assertThat(selected.first().attr("value")).isEqualTo(value);
        assertThat(selected.first().text()).isEqualTo(label);
        assertThat(html.select("input[name='submitbtn']")).hasSize(1);
    }

    @Test
    void shouldOfferOnlyTheSpecialties_whenTheContactHasNoRole() throws Exception {
        Document html = server.render(PAGE, request -> {
                request.setAttribute("specialties", List.of(specialty(12, "FAKE Dermatology"), specialty(64, "FAKE Cardiology")));
                request.setAttribute("healthCareTeamEnabled", true);
            }).assertOk().document();

        assertThat(html.getElementById("specialty").select("option").eachAttr("value")).containsExactly("12", "64");
        assertThat(html.getElementById("specialty").select("option[selected]")).isEmpty();
    }

    private static ContactSpecialty specialty(int id, String name) {
        ContactSpecialty specialty = new ContactSpecialty();
        specialty.setId(id);
        specialty.setSpecialty(name);
        return specialty;
    }

    /**
     * What the controller sets when it shows the form again because SpecialistContactEditPersister
     * refused the posted contact (stale version or bad address).
     */
    private static void refuseStaleSpecialistEdit(HttpServletRequest request) {
        ProfessionalContact posted = new ProfessionalContact();
        posted.setId(37);
        posted.setLastName("FAKE-Specialist");
        posted.setFirstName("FAKE-Edited");
        posted.setAddress(ADDRESS);
        posted.setProvince("ZZ");
        posted.setWorkPhone("555-0100");
        posted.setSpecialty("Cardiology");
        request.setAttribute("contact", posted);
        request.setAttribute("specialistEditVersion", RENDERED_VERSION);
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", request.getLocale());
        request.setAttribute("actionErrors", List.of(bundle.getString("contact.specialist.editRefused")));
        request.setAttribute("specialties", List.of());
        request.setAttribute("contactRole", posted.getSpecialty());
        request.setAttribute("demographicContactId", 71);
        request.setAttribute("contactType", DemographicContact.TYPE_PROFESSIONALSPECIALIST);
        request.setAttribute("healthCareTeamEnabled", true);
    }

    /** The values of the province options the page marks selected. */
    private static List<String> selectedProvinces(Document html) {
        return html.getElementById("province").select("option[selected]").stream()
                .map(option -> option.attr("value"))
                .toList();
    }

    private static Element field(Document html, String name) {
        return html.selectFirst("form#addEditProfessionalForm input[name='" + name + "']");
    }
}
