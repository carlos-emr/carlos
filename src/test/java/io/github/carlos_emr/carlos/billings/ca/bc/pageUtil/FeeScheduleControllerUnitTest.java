/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeScheduleService;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/** The user has the rights that each test gives; at first those of a billing administrator. */
@DisplayName("FeeScheduleController")
@Tag("unit")
@Tag("billing")
class FeeScheduleControllerUnitTest {

    private static final String BC = "/billing/CA/BC/";
    private static final String SAVE = "billingEditCodeSave";

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    /** The rights of the user, each as object and level. */
    private final Set<String> held = new HashSet<>(Set.of("_billing:r", "_billing:w", "_admin.billing:r", "_admin.billing:w"));
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BcFeeScheduleService schedule = mock(BcFeeScheduleService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, FeeScheduleController.class,
            () -> new FeeScheduleController(schedule, rights));

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenAnswer(
                asked -> held.contains(asked.getArgument(1) + ":" + asked.getArgument(2)));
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

    private void assertPage(String page) {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");
    }

    private static BillingService fee(int id, String code) {
        BillingService fee = new BillingService();
        fee.setBillingserviceNo(id);
        fee.setServiceCode(code);
        return fee;
    }

    @ParameterizedTest
    @CsvSource({
            "ViewBillingCodeAdjust,         billingCodeAdjust,        w",
            "ViewBillingPrivateCodeAdjust,  billingPrivateCodeAdjust, r",
            "ViewBillingAddCode,            billingAddCode,           w",
            "ViewBillingAddPrivateCode,     billingAddPrivateCode,    w",
            "ViewBillingEditCode?codeId=12, billingEditCode,          w"})
    void shouldOpenThePage_onlyWithBothRights(String address, String page, String level) throws Exception {
        when(schedule.find(12)).thenReturn(Optional.of(fee(12, "00100")));
        for (String administration : List.of("_admin", "_admin.billing")) {
            held.clear();
            held.addAll(Set.of("_billing:r", administration + ":" + level));
            open(address);
            assertPage(page);
        }

        for (Set<String> tooLittle : List.of(Set.<String>of(), Set.of("_billing:r"), Set.of("_admin:" + level),
                level.equals("w") ? Set.of("_billing:r", "_admin.billing:r") : Set.of("_admin.billing:r"))) {
            held.clear();
            held.addAll(tooLittle);
            open(address);
            assertThat(response.getStatus()).as("with %s", tooLittle).isEqualTo(403);
        }
    }

    private void open(String address) throws Exception {
        String[] parts = address.split("[?=]");
        if (parts.length == 1) {
            send("GET", address);
        } else {
            send("GET", parts[0], parts[1], parts[2]);
        }
    }

    @Test
    void shouldListTheCodes_onlyAfterASearch() throws Exception {
        List<BillingService> found = List.of(fee(12, "00100"));
        when(schedule.codesBeginningWith("001", true)).thenReturn(found);

        send("GET", "ViewBillingCodeAdjust");
        assertThat(request.getAttribute("codes")).isNull();
        verifyNoInteractions(schedule);

        send("GET", "ViewBillingCodeAdjust", "bCode", "001", "sortOrder", "desc");
        assertThat(request.getAttribute("codes")).isEqualTo(found);
    }

    @Test
    void shouldListThePrivateCodes_whichBeginWithA() throws Exception {
        List<BillingService> found = List.of(fee(12, "AFAKE"));
        when(schedule.codesBeginningWith("A", false)).thenReturn(found);

        send("GET", "ViewBillingPrivateCodeAdjust");

        assertThat(request.getAttribute("codes")).isEqualTo(found);
    }

    @Test
    void shouldShowAllFeesOfTheCode_whenOneOfThemIsEdited() throws Exception {
        BillingService chosen = fee(12, "00100");
        List<BillingService> all = List.of(fee(11, "00100"), chosen);
        when(schedule.find(12)).thenReturn(Optional.of(chosen));
        when(schedule.feesOf("00100")).thenReturn(all);

        send("GET", "ViewBillingEditCode", "codeId", "12");

        assertThat(request.getAttribute("serviceCode")).isEqualTo(chosen);
        assertThat(request.getAttribute("fees")).isEqualTo(all);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none, 400", "'', 400", "12;x, 400", "13, 404"})
    void shouldRefuseTheEditPage_whenTheNumberNamesNoFee(String id, int status) throws Exception {
        when(schedule.find(anyInt())).thenReturn(Optional.empty());

        send("GET", "ViewBillingEditCode", id == null ? "other" : "codeId", String.valueOf(id));

        assertThat(response.getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingAddCode", "billingAddPrivateCode", SAVE, "DeletePrivateCode"})
    void shouldChangeNothing_withoutPostOrRight(String address) throws Exception {
        String[] all = {"code", "12", "desc", "FAKE service", "value", "1.00", "codeId", "12", "id", "1", "val", "1.00"};
        for (String method : List.of("GET", "HEAD")) {
            send(method, address, all);
            assertThat(response.getStatus()).as(method).isEqualTo(405);
        }
        held.removeIf(right -> right.endsWith(":w"));
        send("POST", address, all);
        assertThat(response.getStatus()).isEqualTo(403);

        verifyNoInteractions(schedule);
    }

    @ParameterizedTest
    @CsvSource({"12.34, 12.34", "' 40 ', 40", "0, 0", ".5, .5", "99999.99, 99999.99"})
    void shouldAddTheCode_withAnAmountAsItsPrice(String price, String stored) throws Exception {
        when(schedule.add(anyString(), anyString(), anyString())).thenReturn(true);
        List<BillingService> found = List.of(fee(12, "AFAKE1"));
        when(schedule.codesBeginningWith("A", false)).thenReturn(found);

        send("POST", "billingAddCode", "code", "00100", "desc", "FAKE service", "value", price);
        verify(schedule).add("00100", "FAKE service", stored);
        assertPage("billingCodeAdjust");
        assertThat(request.getAttribute("returnMessage")).isEqualTo("Code Added Successfully");

        send("POST", "billingAddPrivateCode", "code", "FAKE1", "desc", "FAKE service", "value", price);
        verify(schedule).add("AFAKE1", "FAKE service", stored);
        assertPage("billingPrivateCodeAdjust");
        assertThat(request.getAttribute("returnMessage")).isEqualTo("Code Added Successfully");
        assertThat(request.getAttribute("codes")).isEqualTo(found);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12,50", "12.5.0", "-1", "12.345", "1e3", "123456.78"})
    void shouldAddNothingAndSayWhy_whenThePriceIsNotAnAmount(String price) throws Exception {
        for (String address : List.of("billingAddCode", "billingAddPrivateCode")) {
            send("POST", address, "code", "FAKE1", "desc", "FAKE service", "value", price);

            assertPage(address);
            assertThat(request.getAttribute("returnMessage")).asString().startsWith("Price has to be a numeric value");
        }
        verifyNoInteractions(schedule);
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingAddCode", "billingAddPrivateCode"})
    void shouldAskForACode_whenNoneWasTyped(String address) throws Exception {
        send("POST", address, "code", " ", "desc", "FAKE service", "value", "1.00");

        assertPage(address);
        assertThat(request.getAttribute("returnMessage")).isEqualTo("Enter a service code.");
        verifyNoInteractions(schedule);
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingAddCode", "billingAddPrivateCode"})
    void shouldSayThatTheCodeIsInUse_whenItWasNotAdded(String address) throws Exception {
        send("POST", address, "code", "FAKE1", "desc", "FAKE service", "value", "1.00");

        assertPage(address);
        assertThat(request.getAttribute("returnMessage")).isEqualTo("Code Already in use");
    }

    /** A page that is still open from an earlier version adds no private code without its A. */
    @Test
    void shouldAddNothing_whenThePrivateCodeComesToTheOrdinaryAddress() throws Exception {
        send("POST", "billingAddCode", "whereTo", "private", "code", "FAKE1", "desc", "FAKE service", "value", "1.00");

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(schedule);
    }

    private JsonNode answer() throws Exception {
        assertThat(response.getContentType()).startsWith("application/json");
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    @Test
    void shouldAnswerWhatThePageReads_whenAFeeIsSaved() throws Exception {
        BillingService saved = fee(12, "00100");
        saved.setValue("99.99");
        saved.setBillingserviceDate(ConversionUtils.fromDateString("2026-01-01"));
        when(schedule.change(12, "99.99", ConversionUtils.fromDateString("2026-01-01"), null)).thenReturn(Optional.of(saved));

        send("POST", SAVE, "codeId", "12", "id", "1", "val", " 99.99 ", "billService", "2026-01-01", "termDate", "");

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode answer = answer();
        assertThat(answer.get("id").asText()).isEqualTo("1");
        assertThat(answer.get("value").asText()).isEqualTo("99.99");
        assertThat(answer.get("billingserviceDate").asLong())
                .isEqualTo(ConversionUtils.fromDateString("2026-01-01").getTime());
        assertThat(answer.get("terminationDate").isNull()).isTrue();
        assertThat(answer).hasSize(4);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "12,50", "12.5.0", "-1", "12.345", "1e3", "NaN", "123456.78"})
    void shouldSaveNothingAndSayWhy_whenThePriceIsNotAnAmount(String price) throws Exception {
        send("POST", SAVE, "codeId", "12", "id", "1", "val", price, "billService", "2026-01-01", "termDate", "");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(answer().get("error").asText()).startsWith("Price has to be a numeric value");
        verifyNoInteractions(schedule);
    }

    /** Such a day was stored as no day at all, or as another one that nobody had typed. */
    @ParameterizedTest
    @ValueSource(strings = {"01/02/2026", "2026-13-45", "2026-02-30", "2026", "tomorrow"})
    void shouldSaveNothing_whenADayCannotBeRead(String day) throws Exception {
        for (String field : List.of("billService", "termDate")) {
            send("POST", SAVE, "codeId", "12", "id", "1", "val", "1.00", field, day);
            assertThat(response.getStatus()).as(field).isEqualTo(400);
        }
        verifyNoInteractions(schedule);
    }

    @Test
    void shouldStoreTheDays_alsoWithoutTheirZeros() throws Exception {
        when(schedule.change(anyInt(), anyString(), any(), any())).thenReturn(Optional.of(fee(12, "00100")));

        send("POST", SAVE, "codeId", "12", "id", "1", "val", "1.00", "billService", "2026-1-5", "termDate", "2026-12-31");

        verify(schedule).change(12, "1.00", ConversionUtils.fromDateString("2026-01-05"),
                ConversionUtils.fromDateString("2026-12-31"));
    }

    @ParameterizedTest
    @CsvSource({"13, 404", "abc, 400", "'', 400"})
    void shouldSaveNothing_whenTheNumberNamesNoFee(String id, int status) throws Exception {
        when(schedule.change(anyInt(), anyString(), any(), any())).thenReturn(Optional.empty());

        send("POST", SAVE, "codeId", id, "id", "1", "val", "1.00", "billService", "2026-01-01", "termDate", "");

        assertThat(response.getStatus()).isEqualTo(status);
    }

    @Test
    void shouldLeadToThePrivateCodes_whenAFeeWasRemoved() throws Exception {
        send("POST", "DeletePrivateCode", "code", "12");

        verify(schedule).remove(12);
        assertThat(response.getRedirectedUrl()).endsWith(BC + "ViewBillingPrivateCodeAdjust");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "abc"})
    void shouldRemoveNothing_whenTheNumberCannotBeRead(String id) throws Exception {
        send("POST", "DeletePrivateCode", "code", id);

        assertThat(response.getStatus()).isEqualTo(400);
        verify(schedule, never()).remove(anyInt());
    }
}
