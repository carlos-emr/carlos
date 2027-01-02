/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingQueue.Entry;
import io.github.carlos_emr.carlos.billings.ca.bc.quickbilling.QuickBillingViewModel.Choice;
import io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The requests of the page on one session: bills are put on the list, taken off it and saved (#4772). */
@Tag("unit")
@Tag("billing")
@DisplayName("BC Quick Billing")
class QuickBillingUnitTest extends CarlosUnitTestBase {

    private static final String PHYSICIAN = "999998";
    private static final String VIEW = "/WEB-INF/jsp/billing/CA/BC/quickBillingBC.jsp";

    private final ClinicSettings settings = new ClinicSettings().set("visitlocation", "00|FAKE")
            .set("dataCenterId", "FAKE1").set("billregion", "BC");
    private final MockHttpSession session = new MockHttpSession();
    private final DemographicManager patients = mock(DemographicManager.class);
    private final ProviderDataDao providers = mock(ProviderDataDao.class);
    private final BillingBCDao locations = mock(BillingBCDao.class);
    private final QuickBillingBCInvoicePersister store = mock(QuickBillingBCInvoicePersister.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void openClinic() {
        BillingServiceDao feeSchedule = FeeRows.with(FeeRows.fee(1, "00100", "10.00", "2025-01-01"),
                FeeRows.fee(2, "00100", "12.00", "2026-06-01"), FeeRows.fee(3, "00100", "14.00", "2027-01-01"),
                FeeRows.fee(4, "FAKE1", "FAKE", "2025-01-01"));
        registerMock(BillingServiceDao.class, feeSchedule);
        GstSettingsService gstSettings = createAndRegisterMock(GstSettingsService.class);
        ProviderData physician = physician(PHYSICIAN, "99999");
        when(providers.findByProviderNo(PHYSICIAN)).thenReturn(physician);
        ProviderData withoutNumber = physician("999996", "");
        when(providers.findAll(false)).thenReturn(List.of(physician, withoutNumber));
        when(locations.findBillingVisits("BC")).thenReturn(List.<Object[]>of(new Object[] {"A", "FAKE Office"}));
        when(patients.getDemographic(any(), anyString())).thenAnswer(call -> patient(call.getArgument(1)));

        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, QuickBillingController.class, () -> new QuickBillingController(
                new QuickBillingService(providers, patients, new QuickBillComposer(gstSettings, feeSchedule), store),
                new QuickBillingViewModelAssembler(providers, locations)));
        PageServletFixture.signIn(session);
    }

    @AfterEach
    void closeClinic() {
        pages.close();
        settings.close();
    }

    private static ProviderData physician(String number, String practitioner) {
        ProviderData physician = new ProviderData();
        physician.set(number);
        physician.setLastName("FAKE-Doctor");
        physician.setFirstName("Quick");
        physician.setBillingNo("12345");
        physician.setOhipNo(practitioner);
        return physician;
    }

    private static Demographic patient(String number) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(Integer.valueOf(number));
        patient.setLastName("FAKE-Patient" + number);
        patient.setFirstName("Quick");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        patient.setSex("F");
        patient.setHin("9876543210");
        patient.setHcType("BC");
        return patient;
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> fields) throws Exception {
        MockHttpServletRequest sent = pages.request(method, address);
        sent.setSession(session);
        fields.forEach(sent::setParameter);
        request = sent;
        MockHttpServletResponse response = pages.send(sent);
        // A request that is sent while this one runs has its own.
        request = sent;
        return response;
    }

    private static Map<String, String> line(String patient) {
        return new TreeMap<>(Map.of("provider", PHYSICIAN, "visitLocation", "A", "visitDate", "16-10-2026", "ptName", "FAKE",
                "ptNumber", patient, "billingCode", "00100", "halfBilling", "1.0", "dxCode1", "780"));
    }

    private static Map<String, String> with(Map<String, String> line, String field, String value) {
        line.put(field, value);
        return line;
    }

    private MockHttpServletResponse add(Map<String, String> line) throws Exception {
        return send("POST", "/quickBillingBCAddBill", line);
    }

    private void add(String patient) throws Exception {
        assertThat(add(line(patient)).getRedirectedUrl()).isEqualTo("/carlos/quickBillingBC");
    }

    private String save() throws Exception {
        return send("POST", "/saveQuickBillingBC", Map.of()).getRedirectedUrl();
    }

    private QuickBillingQueue queue() {
        return QuickBillingQueue.of(session);
    }

    private List<String> waiting() {
        return queue().entries().stream().map(entry -> entry.bill().getPatientNo()).toList();
    }

    private QuickBillingViewModel page() {
        return (QuickBillingViewModel) request.getAttribute("page");
    }

    @SuppressWarnings("unchecked")
    private Billingmaster savedClaim() {
        ArgumentCaptor<List<Billingmaster>> claims = ArgumentCaptor.forClass(List.class);
        verify(store).saveInvoice(any(), claims.capture(), anyString(), anyString());
        assertThat(claims.getValue()).hasSize(1);
        return claims.getValue().getFirst();
    }

    @Test
    void shouldOfferPhysiciansAndLocations_whenThePageOpens() throws Exception {
        MockHttpServletResponse response = send("GET", "/quickBillingBC", Map.of());

        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat(page().providers()).containsExactly(new Choice(PHYSICIAN, "Quick FAKE-Doctor"));
        assertThat(page().locations()).containsExactly(new Choice("A", "A|FAKE Office"));
        assertThat(page().locked()).isFalse();
        assertThat(page().bills()).isEmpty();
    }

    @Test
    void shouldKeepHeaderAndBills_acrossAddRequests() throws Exception {
        add("1");
        add(with(with(with(line("2"), "provider", "other"), "visitLocation", "B"), "visitDate", "17-10-2026"));
        send("GET", "/quickBillingBC", Map.of());

        assertThat(page()).extracting("provider", "location", "date", "providerName", "locked")
                .containsExactly(PHYSICIAN, "A", "16-10-2026", "FAKE-Doctor, Quick", true);
        assertThat(waiting()).containsExactly("1", "2");
        assertThat(queue().entries()).extracting(entry -> entry.bill().getServiceDate()).containsOnly("16102026");
        assertThat(page().bills()).extracting("healthNumber", "patient", "total")
                .containsExactly(tuple("9876543210", "FAKE-Patient1, Quick", "12.00"),
                        tuple("9876543210", "FAKE-Patient2, Quick", "12.00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "424242"})
    void shouldAddNothingAndSayWhy_whenNoPatientHasTheNumber(String number) throws Exception {
        when(patients.getDemographic(any(), eq("424242"))).thenReturn(null);

        MockHttpServletResponse response = add(line(number));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat(page().problems()).containsExactly("No patient has that number. The bill was not added.");
        assertThat(page()).extracting("provider", "location", "date", "locked")
                .containsExactly(PHYSICIAN, "A", "16-10-2026", false);
        assertThat(page().typed().billingCode()).isEqualTo("00100");
        assertThat(waiting()).isEmpty();
        add("1");
        assertThat(waiting()).containsExactly("1");
    }

    @Test
    void shouldAddNothingAndNameTheCode_whenItsPriceIsNotAnAmount() throws Exception {
        add("1");

        assertThat(add(with(line("2"), "billingCode", "FAKE1")).getStatus()).isEqualTo(409);

        assertThat(page().problems()).singleElement().asString().startsWith("Service code FAKE1 has no valid price");
        assertThat(waiting()).containsExactly("1");
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(value = {"provider,''", "provider,unknown", "visitLocation,''", "visitDate,''", "visitDate,31-02-2026",
            "visitDate,2026-10-16"})
    void shouldAddNothing_whenTheFirstBillLacksItsHeader(String field, String value) throws Exception {
        assertThat(add(with(line("1"), field, value)).getStatus()).isEqualTo(409);

        assertThat(page().problems()).singleElement().asString().startsWith("Choose the physician");
        assertThat(waiting()).isEmpty();
        assertThat(queue().header()).isEmpty();
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource(value = {"billingCode,''", "dxCode1,' '", "halfBilling,0", "halfBilling,0.0", "halfBilling,.00", "halfBilling,3",
            "halfBilling,-1", "halfBilling,FAKE", "ptNumber,FAKE"})
    void shouldRefuseTheLine_whenAValueCannotBeBilled(String field, String value) throws Exception {
        assertThat(add(with(line("1"), field, value)).getStatus()).isEqualTo(400);
        assertThat(waiting()).isEmpty();
    }

    @ParameterizedTest(name = "{0} times: {2}")
    @CsvSource({"'',1.0,12.00", "1.0,1.0,12.00", "0.5,0.5,6.00", ".5,0.5,6.00", ".25,0.25,3.00", "2.9,2.9,34.80", "2,2.0,24.00"})
    void shouldStoreTheAmount_ofTheUnits(String typed, String units, String amount) throws Exception {
        add(with(line("1"), "halfBilling", typed));
        save();

        assertThat(savedClaim()).extracting(Billingmaster::getBillingUnit, Billingmaster::getBillAmount)
                .containsExactly(units, amount);
    }

    @ParameterizedTest(name = "a service of {0}: {2}")
    @CsvSource({"31-5-2026,20260531,10.00", "01-06-2026,20260601,12.00", "31122026,20261231,12.00", "01-01-2027,20270101,14.00"})
    void shouldStoreTheFee_ofTheDayOfTheService(String day, String stored, String amount) throws Exception {
        add(with(line("101"), "visitDate", day));
        save();

        ArgumentCaptor<Billing> invoice = ArgumentCaptor.forClass(Billing.class);
        verify(store).saveInvoice(invoice.capture(), any(), anyString(), anyString());
        assertThat(invoice.getValue().getTotal()).isEqualTo(amount);
        assertThat(new SimpleDateFormat("yyyyMMdd").format(invoice.getValue().getBillingDate())).isEqualTo(stored);
        assertThat(savedClaim()).extracting(Billingmaster::getServiceDate, Billingmaster::getBillAmount)
                .containsExactly(stored, amount);
    }

    @Test
    void shouldStoreTheWholeBill_asQuickBillingAlwaysDid() throws Exception {
        add("1");
        save();

        ArgumentCaptor<Billing> invoice = ArgumentCaptor.forClass(Billing.class);
        verify(store).saveInvoice(invoice.capture(), any(), eq(signedInUser()), eq("MSP Billing done by quick billing method."));
        assertThat(invoice.getValue()).extracting("demographicNo", "demographicName", "hin", "dob", "providerNo",
                "apptProviderNo", "providerOhipNo", "appointmentNo", "visitType", "total", "status", "creator", "billingtype")
                .containsExactly(1, "FAKE-Patient1, Quick", "9876543210", "19800102", PHYSICIAN, PHYSICIAN, "99999", 0, "A",
                        "12.00", "O", signedInUser(), "MSP");
        assertThat(invoice.getValue().getVisitDate()).isEqualTo(invoice.getValue().getBillingDate());
        assertThat(savedClaim()).extracting("billingstatus", "demographicNo", "appointmentNo", "claimcode", "datacenter",
                "payeeNo", "practitionerNo", "phn", "nameVerify", "dependentNum", "clarificationCode", "anatomicalArea",
                "afterHour", "newProgram", "billingUnit", "billingCode", "billAmount", "paymentMode", "paymentMethod",
                "serviceDate", "serviceLocation", "submissionCode", "extendedSubmissionCode", "dxCode1", "dxCode2", "dxCode3",
                "dxExpansion", "referralFlag1", "referralNo1", "referralFlag2", "referralNo2", "birthDate", "officeNumber",
                "correspondenceCode", "mvaClaimCode")
                .containsExactly("O", 1, 0, "C02", "FAKE1", "12345", "99999", "9876543210", "Q FA", "00", "00", "00", "0", "00",
                        "1.0", "00100", "12.00", "0", 6, "20261016", "A", "0", " ", "780", "", "", " ", "", "", "", "",
                        "19800102", "", "0", "N");
    }

    private String signedInUser() {
        return LoggedInInfo.getLoggedInInfoFromSession(session).getLoggedInProviderNo();
    }

    @Test
    void shouldRemoveOnlyTheChosenBill_whenTheButtonIsPressedTwice() throws Exception {
        add("1");
        add("2");
        add("3");
        String second = String.valueOf(queue().entries().get(1).number());

        assertThat(send("POST", "/quickBillingBCRemoveBill", Map.of("bill", second)).getRedirectedUrl())
                .isEqualTo("/carlos/quickBillingBC");
        send("POST", "/quickBillingBCRemoveBill", Map.of("bill", second));

        assertThat(waiting()).containsExactly("1", "3");
        assertThat(send("POST", "/quickBillingBCRemoveBill", Map.of("bill", "x")).getStatus()).isEqualTo(400);
        assertThat(waiting()).containsExactly("1", "3");
    }

    @Test
    void shouldSaveTheBills_andForgetTheHeader() throws Exception {
        add("1");

        assertThat(save()).isEqualTo("/carlos/quickBillingBC?saved=1");

        verify(store).saveInvoice(any(Billing.class), any(), eq(signedInUser()), eq(QuickBillComposer.INTERNAL_COMMENT));
        send("GET", "/quickBillingBC", Map.of("saved", "1"));
        assertThat(page().saved()).isEqualTo(1);
        assertThat(page().bills()).isEmpty();
        assertThat(page().locked()).isFalse();
    }

    @Test
    void shouldSaveNothing_whenThereAreNoBills() throws Exception {
        assertThat(save()).isEqualTo("/carlos/quickBillingBC?saved=0");
        verifyNoInteractions(store);
    }

    @Test
    void shouldSaveEachBillOnce_whenASecondSubmitArrivesMeanwhile() throws Exception {
        add("1");
        String[] second = new String[1];
        doAnswer(call -> {
            second[0] = save();
            return null;
        }).when(store).saveInvoice(any(), any(), anyString(), anyString());

        assertThat(save()).endsWith("saved=1");

        assertThat(second[0]).endsWith("saved=0");
        verify(store, times(1)).saveInvoice(any(), any(), anyString(), anyString());
        assertThat(waiting()).isEmpty();
    }

    @Test
    void shouldKeepTheBill_whenItIsRemovedWhileItIsSaved() throws Exception {
        add("1");
        add("2");
        doAnswer(call -> {
            send("POST", "/quickBillingBCRemoveBill", Map.of("bill", String.valueOf(queue().entries().getLast().number())));
            throw new IllegalStateException("FAKE");
        }).when(store).saveInvoice(any(), any(), anyString(), anyString());

        send("POST", "/saveQuickBillingBC", Map.of());

        assertThat(waiting()).containsExactly("1", "2");
    }

    @Test
    void shouldKeepNewBills_whenTheyAreAddedDuringTheSave() throws Exception {
        add("1");
        doAnswer(call -> {
            add("2");
            return null;
        }).when(store).saveInvoice(any(), any(), anyString(), anyString());

        assertThat(save()).endsWith("saved=1");

        assertThat(waiting()).containsExactly("2");
        assertThat(queue().header()).isPresent();
    }

    @Test
    void shouldSaveTheOthersAndNameTheFailedOne_whenOneBillFails() throws Exception {
        add("1");
        add("2");
        add("3");
        doAnswer(call -> {
            if (call.getArgument(0, Billing.class).getDemographicNo() == 2) {
                throw new IllegalStateException("Invoice rejected");
            }
            return null;
        }).when(store).saveInvoice(any(), any(), anyString(), anyString());

        MockHttpServletResponse response = send("POST", "/saveQuickBillingBC", Map.of());

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo(VIEW);
        assertThat(page().problems()).hasSize(2).last().isEqualTo("Not saved: FAKE-Patient2, Quick");
        assertThat(page().problems().getFirst()).startsWith("Some invoices could not be saved.");
        assertThat(waiting()).containsExactly("2");
        verify(store, times(3)).saveInvoice(any(), any(), anyString(), anyString());
    }

    @Test
    void shouldSaveOnlyWhatIsStillWaiting_whenTheSaveIsRepeated() throws Exception {
        add("1");
        add("2");
        doNothing().doThrow(new IllegalStateException("Invoice rejected")).doNothing()
                .when(store).saveInvoice(any(), any(), anyString(), anyString());

        send("POST", "/saveQuickBillingBC", Map.of());
        assertThat(waiting()).containsExactly("2");
        assertThat(queue().header().orElseThrow().day()).isEqualTo(LocalDate.of(2026, 10, 16));
        assertThat(save()).endsWith("saved=1");

        ArgumentCaptor<Billing> invoices = ArgumentCaptor.forClass(Billing.class);
        verify(store, times(3)).saveInvoice(invoices.capture(), any(), anyString(), anyString());
        assertThat(invoices.getAllValues()).extracting(Billing::getDemographicNo).containsExactly(1, 2, 2);
        assertThat(waiting()).isEmpty();
    }

    @Test
    void shouldStoreNothingAndKeepTheBill_whenItCannotBeRead() throws Exception {
        add("1");
        queue().entries().getFirst().bill().setServiceDate("invalid");

        assertThat(send("POST", "/saveQuickBillingBC", Map.of()).getStatus()).isEqualTo(409);

        assertThat(waiting()).containsExactly("1");
        verifyNoInteractions(store);
    }

    /** A patient without a card type, or with an empty one, is billed as a BC patient, like in an ordinary bill. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "BC"})
    void shouldKeepHealthNumber_whenCardTypeNamesNoOtherProvince(String cardType) throws Exception {
        Billingmaster claim = claimFor(cardType, null);

        assertThat(claim.getPhn()).isEqualTo("9876543210");
        assertThat(claim.getBirthDate()).isEqualTo("19800102");
        assertThat(claim.getOinInsurerCode()).isBlank();
        assertThat(claim.getOinRegistrationNo()).isBlank();
    }

    @Test
    void shouldNameOtherInsurer_whenCardTypeIsAnotherProvince() throws Exception {
        assertThat(claimFor("AB", null)).extracting("oinInsurerCode", "oinRegistrationNo", "oinBirthdate", "oinFirstName",
                "oinSecondName", "oinSurname", "oinSexCode", "phn", "nameVerify", "dependentNum", "birthDate")
                .containsExactly("AB", "9876543210", "19800102", "Quick", " ", "FAKE-Patient1", "F", "0000000000", "0000",
                        "00", "00000000");
    }

    @Test
    void shouldSaveMotherPhnAndWriteDependentSeparately_whenBillingNewborn() throws Exception {
        Billingmaster claim = claimFor("BC", "66");
        assertThat(claim.getPhn()).isEqualTo("9876543210");
        assertThat(claim.getDependentNum()).isEqualTo("66");
        claim.setBillingmasterNo(123);
        String record = new TeleplanFileWriter(
                mock(BillingmasterDAO.class),
                null,
                mock(io.github.carlos_emr.carlos.commn.dao.BillingDao.class),
                mock(io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao.class),
                mock(BillingServiceDao.class),
                mock(PropertyDao.class)).getClaimDetailRecord(claim, "42");
        assertThat(record.substring(25, 35)).isEqualTo("9876543210");
        assertThat(record.substring(39, 41)).isEqualTo("66");
    }

    @Test
    void shouldSaveTwelveCharacterRegistration_whenOtherInsurerHasVersion() throws Exception {
        Billingmaster claim = claimFor("ON", "AB");
        assertThat(claim.getPhn()).isEqualTo("0000000000");
        assertThat(claim.getOinRegistrationNo()).isEqualTo("9876543210AB");
    }

    private Billingmaster claimFor(String cardType, String version) throws Exception {
        Demographic patient = patient("1");
        patient.setVer(version);
        patient.setHcType(cardType);
        when(patients.getDemographic(any(), eq("1"))).thenReturn(patient);
        add("1");
        assertThat(save()).endsWith("saved=1");
        return savedClaim();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldChangeNothing_whenARequestOnlyReads(String method) throws Exception {
        add("1");
        String number = String.valueOf(queue().entries().getFirst().number());

        assertThat(send(method, "/quickBillingBCAddBill", line("2")).getStatus()).isEqualTo(405);
        assertThat(send(method, "/quickBillingBCRemoveBill", Map.of("bill", number)).getStatus()).isEqualTo(405);
        assertThat(send(method, "/saveQuickBillingBC", Map.of()).getStatus()).isEqualTo(405);
        assertThat(send(method, "/quickBillingBC", Map.of("remove", "0")).getStatus()).isEqualTo(400);
        assertThat(send(method, "/quickBillingBC", Map.of("data", "{}")).getStatus()).isEqualTo(400);

        assertThat(waiting()).containsExactly("1");
        verifyNoInteractions(store);
    }

    @Test
    void shouldKeepHeaderAndBills_whenTheSessionIsRestored() throws Exception {
        add("1");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(queue());
        }
        QuickBillingQueue restored;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (QuickBillingQueue) in.readObject();
        }

        assertThat(restored.header()).isEqualTo(queue().header());
        assertThat(restored.entries()).extracting(entry -> entry.bill().getPatientNo()).containsExactly("1");
        assertThat(restored.entries().getFirst().bill().getBillItem()).extracting("serviceCode").containsExactly("00100");
        // It has its own lock, and nobody is saving it.
        restored.remove(restored.entries().getFirst().number());
        assertThat(restored.entries()).isEmpty();
    }

    @Test
    void shouldKeepWhatThePageShows_whenTheListChangesMeanwhile() throws Exception {
        add("1");
        add("2");
        List<Entry> shown = queue().entries();

        add("3");
        queue().remove(shown.getFirst().number());

        assertThat(shown).extracting(entry -> entry.bill().getPatientNo()).containsExactly("1", "2");
        assertThat(waiting()).containsExactly("2", "3");
    }
}
