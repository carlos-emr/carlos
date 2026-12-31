/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ReferralDoctorService;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

/** The clinic has the referral doctor 7, who bills under 90009. */
@DisplayName("ReferralDoctorController")
@Tag("unit")
@Tag("billing")
class ReferralDoctorControllerUnitTest {

    private static final String BC = "/billing/CA/BC/";
    private static final String[] TYPED = {"referral_no", "90001", "last_name", "FAKE-Last", "first_name", "FAKE-First",
        "specialty", "FAKE-Specialty", "address1", "1 FAKE Street", "address2", "Unit FAKE", "city", "Faketown",
        "province", "BC", "postal", "V0V0V0", "phone", "604-555-0100", "fax", "604-555-0101"};

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    /** The rights of the user, each as object and level. */
    private final Set<String> held = new HashSet<>(Set.of("_billing:r", "_billing:w", "_admin.billing:w"));
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReferralDoctorService doctors = mock(ReferralDoctorService.class);
    private final Billingreferral stored = new Billingreferral();
    private final PageServletFixture pages = PageServletFixture.with(rights, ReferralDoctorController.class,
            () -> new ReferralDoctorController(doctors, rights));

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenAnswer(
                asked -> held.contains(asked.getArgument(1) + ":" + asked.getArgument(2)));
        stored.setBillingreferralNo(7);
        stored.setReferralNo("90009");
        stored.setLastName("FAKE-Stored");
        when(doctors.find(7)).thenReturn(Optional.of(stored));
        when(doctors.named(anyString())).thenReturn(List.of(stored));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        settings.close();
    }

    private void send(String method, String address, String... parameters) throws Exception {
        request = pages.signedIn(method, BC + address);
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        response = pages.send(request);
    }

    private void save(String... id) throws Exception {
        String[] parameters = new String[TYPED.length + id.length];
        System.arraycopy(TYPED, 0, parameters, 0, TYPED.length);
        System.arraycopy(id, 0, parameters, TYPED.length, id.length);
        send("POST", "AddReferralDoc", parameters);
    }

    private static ReferralDoctorForm typed(Integer id) {
        return new ReferralDoctorForm(id, "90001", "FAKE-Last", "FAKE-First", "FAKE-Specialty", "1 FAKE Street", "Unit FAKE",
                "Faketown", "BC", "V0V0V0", "604-555-0100", "604-555-0101");
    }

    private void assertPage(String page) {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");
    }

    private static void assertTakesWhatWasTyped(Consumer<Billingreferral> details) {
        Billingreferral doctor = new Billingreferral();
        details.accept(doctor);
        assertThat(List.of(doctor.getLastName(), doctor.getFirstName(), doctor.getSpecialty(), doctor.getAddress1(),
                doctor.getAddress2(), doctor.getCity(), doctor.getProvince(), doctor.getPostal()))
                .containsExactly("FAKE-Last", "FAKE-First", "FAKE-Specialty", "1 FAKE Street", "Unit FAKE", "Faketown",
                        "BC", "V0V0V0");
        assertThat(doctor.getReferralNo()).as("left to the service").isNull();
        assertThat(doctor.getPhone()).as("left to the service").isNull();
    }

    @ParameterizedTest
    @CsvSource({"GET, ViewBillingManageReferralDoc, _billing:r", "GET, ViewBillingAddReferralDoc, _billing:r",
            "POST, AddReferralDoc, _billing:w", "GET, ViewBillingManageReferralDoc, _admin.billing:w",
            "GET, ViewBillingAddReferralDoc, _admin.billing:w"})
    void shouldRefuse_withoutOneOfTheRights(String method, String address, String missing) throws Exception {
        held.remove(missing);
        held.add("_admin.billing:r");

        send(method, address, "id", "7", "referral_no", "90001");

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(doctors);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ViewBillingManageReferralDoc", "ViewBillingAddReferralDoc"})
    void shouldOpenThePages_forAGeneralAdministrator(String address) throws Exception {
        held.remove("_admin.billing:w");
        held.add("_admin:w");

        send("GET", address);

        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldSaveNothing_withoutPost() throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            send(method, "AddReferralDoc", TYPED);
            assertThat(response.getStatus()).as(method).isEqualTo(405);
        }
        verifyNoInteractions(doctors);
    }

    @Test
    void shouldListTheDoctors_whoseNameWasSearched() throws Exception {
        send("GET", "ViewBillingManageReferralDoc", "lastname", "FAKE-St", "limit", "50");

        assertPage("billingManageReferralDoc");
        verify(doctors).named("FAKE-St");
        assertThat(request.getAttribute("doctors")).isEqualTo(List.of(stored));
    }

    @Test
    void shouldListAllDoctors_withoutASearch() throws Exception {
        send("GET", "ViewBillingManageReferralDoc");

        verify(doctors).named("%");
    }

    @Test
    void shouldOpenAnEmptyForm_forANewDoctor() throws Exception {
        send("GET", "ViewBillingAddReferralDoc");

        assertPage("billingAddReferralDoc");
        assertThat(request.getAttribute("doctor")).isNull();
    }

    @Test
    void shouldOpenTheForm_withTheNamedDoctor() throws Exception {
        send("GET", "ViewBillingAddReferralDoc", "id", "7");

        assertPage("billingAddReferralDoc");
        assertThat(request.getAttribute("doctor")).isEqualTo(new ReferralDoctorForm(7, "90009", "FAKE-Stored", null, null,
                null, null, null, null, null, null, null));
    }

    @ParameterizedTest
    @CsvSource({"12;x, 400", "987654321, 404"})
    void shouldOpenNoForm_forADoctorWhoIsNotThere(String id, int status) throws Exception {
        send("GET", "ViewBillingAddReferralDoc", "id", id);
        assertThat(response.getStatus()).isEqualTo(status);

        save("id", id);
        assertThat(response.getStatus()).as("save").isEqualTo(status);
        verify(doctors, never()).add(any(), any(), any());
        verify(doctors, never()).change(anyInt(), any(), any(), any());
    }

    @Test
    void shouldAddTheDoctor_fromTheTypedFields() throws Exception {
        when(doctors.add(anyString(), any(), any())).thenReturn(true);

        save();

        ArgumentCaptor<Consumer<Billingreferral>> details = ArgumentCaptor.captor();
        verify(doctors).add(eq("90001"), details.capture(), any());
        assertTakesWhatWasTyped(details.getValue());
        verify(doctors, never()).change(anyInt(), any(), any(), any());
        assertPage("billingManageReferralDoc");
        verify(doctors).named("%");
    }

    @Test
    void shouldChangeTheDoctor_whoWasOpened() throws Exception {
        when(doctors.change(eq(7), anyString(), any(), any())).thenReturn(true);

        save("id", "7");

        ArgumentCaptor<Consumer<Billingreferral>> details = ArgumentCaptor.captor();
        verify(doctors).change(eq(7), eq("90001"), details.capture(), any());
        assertTakesWhatWasTyped(details.getValue());
        verify(doctors, never()).add(any(), any(), any());
        assertPage("billingManageReferralDoc");
    }

    @Test
    void shouldKeepWhatWasTyped_whenAnotherDoctorHasTheBillingNumber() throws Exception {
        save();
        assertPage("billingAddReferralDoc");
        assertThat(request.getAttribute("Error")).isEqualTo("Billing # already in use");
        assertThat(request.getAttribute("doctor")).isEqualTo(typed(null));

        save("id", "7");
        assertPage("billingAddReferralDoc");
        assertThat(request.getAttribute("Error")).isEqualTo("Billing # already in use");
        assertThat(request.getAttribute("doctor")).isEqualTo(typed(7));
        verify(doctors, never()).named(any());
    }
}
