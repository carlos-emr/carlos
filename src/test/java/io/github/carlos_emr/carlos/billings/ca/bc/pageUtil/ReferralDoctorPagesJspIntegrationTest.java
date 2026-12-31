/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/** Manage Referral Doctors of British Columbia, as a browser gets it. */
@DisplayName("The pages of the referral doctors")
@Tag("integration")
@Tag("billing")
class ReferralDoctorPagesJspIntegrationTest {

    private static final String LIST = "/WEB-INF/jsp/billing/CA/BC/billingManageReferralDoc.jsp";
    private static final String FORM = "/WEB-INF/jsp/billing/CA/BC/billingAddReferralDoc.jsp";
    private static final ReferralDoctorForm TYPED = new ReferralDoctorForm(7, "90001", "FAKE \"Last\" <b>", "FAKE-First",
            "FAKE-Specialty", "1 FAKE Street", "Unit FAKE", "Faketown", "BC", "V0V0V0", "604-555-0100", "604-555-0101");

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(LIST, FORM).grantRole("doctor", "w").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document render(String page, String lastName, Map<String, Object> model) throws Exception {
        return server.request(page).parameter("lastname", lastName).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            model.forEach(request::setAttribute);
        }).assertOk().document();
    }

    /** What the form would send. */
    private static Map<String, String> fields(Document page) {
        return page.select("#addReferralDocform input[name]").stream()
                .collect(Collectors.toMap(field -> field.attr("name"), field -> field.val()));
    }

    @Test
    void shouldShowTheDoctor_withALabelForEachField() throws Exception {
        Document page = render(FORM, "", Map.of("doctor", TYPED));

        assertThat(page.select("legend").text()).isEqualTo("Update Referral Doctor");
        assertThat(fields(page)).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(Map.entry("id", "7"),
                Map.entry("referral_no", "90001"), Map.entry("last_name", "FAKE \"Last\" <b>"),
                Map.entry("first_name", "FAKE-First"), Map.entry("specialty", "FAKE-Specialty"),
                Map.entry("address1", "1 FAKE Street"), Map.entry("address2", "Unit FAKE"), Map.entry("city", "Faketown"),
                Map.entry("province", "BC"), Map.entry("postal", "V0V0V0"), Map.entry("phone", "604-555-0100"),
                Map.entry("fax", "604-555-0101")));
        assertThat(page.select("#addReferralDocform input[type=text]")).allSatisfy(
                field -> assertThat(page.select("label[for=" + field.id() + "]")).as(field.id()).hasSize(1));
    }

    /** Without a number the form adds a doctor. */
    @Test
    void shouldAskForANewDoctor_whenNoneIsNamed() throws Exception {
        Document page = render(FORM, "", Map.of());

        assertThat(page.select("legend").text()).isEqualTo("Add Referral Doctor");
        assertThat(fields(page)).hasSize(11).doesNotContainKey("id").allSatisfy((_, value) -> assertThat(value).isEmpty());
    }

    /** A refused new doctor is still a new one. */
    @Test
    void shouldKeepWhatWasTyped_whenANewDoctorWasRefused() throws Exception {
        ReferralDoctorForm unsaved = new ReferralDoctorForm(null, "90001", "FAKE-Last", null, null, null, null, null, null,
                null, null, null);

        Document page = render(FORM, "", Map.of("doctor", unsaved, "Error", "Billing # already in use"));

        assertThat(page.select(".alert-danger").text()).contains("Billing # already in use");
        assertThat(page.select("legend").text()).isEqualTo("Add Referral Doctor");
        assertThat(fields(page)).doesNotContainKey("id").containsEntry("referral_no", "90001").containsEntry("last_name", "FAKE-Last")
                .containsEntry("fax", "");
    }

    @Test
    void shouldLinkEachDoctor_toTheForm() throws Exception {
        Billingreferral doctor = new Billingreferral();
        doctor.setBillingreferralNo(7);
        doctor.setReferralNo("90001");
        doctor.setLastName("FAKE <b>");

        Document page = render(LIST, "FAKE \"x\"", Map.of("doctors", List.of(doctor)));

        assertThat(page.select("tbody tr")).singleElement().satisfies(row -> {
            assertThat(row.select("a").text()).isEqualTo("90001");
            assertThat(row.select("a").attr("href")).endsWith("/billing/CA/BC/ViewBillingAddReferralDoc?id=7");
            assertThat(row.child(1).text()).isEqualTo("FAKE <b>");
        });
        assertThat(page.select("input[name=lastname]").val()).isEqualTo("FAKE \"x\"");
        assertThat(render(LIST, "nobody", Map.of("doctors", List.of())).select("tbody tr")).isEmpty();
    }
}
