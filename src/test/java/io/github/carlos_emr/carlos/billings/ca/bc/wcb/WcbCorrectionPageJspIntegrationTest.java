/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanC12;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billings.ca.bc.administration.TeleplanCorrectionFormWCB;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.bind.annotation.BindParam;

/**
 * Renders the WorkSafeBC correction page, whose save stores every list box as the page shows it and
 * takes the worker's details from the chart. An answer the claim does not have must therefore show as
 * no answer, and a box the save does not read must not invite an edit.
 */
@Tag("integration")
@Tag("billing")
class WcbCorrectionPageJspIntegrationTest {
    private static final String PAGES = "/WEB-INF/jsp/billing/CA/BC/";
    private static final String PAGE = PAGES + "billingTeleplanCorrectionWCB.jsp";
    private static final int CLAIM = 41;

    @TempDir
    static Path directory;
    private static final BillingmasterDAO CLAIMS = mock(BillingmasterDAO.class);
    private static final TeleplanC12Dao REFUSALS = mock(TeleplanC12Dao.class);
    private static JspRenderServer server;
    private static WcbCorrectionLoader pages;

    @BeforeAll
    static void startServer() throws Exception {
        Provider physician = new Provider("101", "FAKE-Alpha", "doctor", "F", "", "Ann");
        physician.setOhipNo("00101");
        ProviderDao physicians = mock(ProviderDao.class);
        when(physicians.getActiveProviders()).thenReturn(List.of(physician));
        BillingBCDao visits = mock(BillingBCDao.class);
        when(visits.findBillingVisits(anyString())).thenReturn(List.of(new Object[] {"A", "FAKE office"},
                new Object[] {"H", "FAKE hospital"}));
        BillingStatusTypesDao statuses = mock(BillingStatusTypesDao.class);
        BillTransactionsViewModelAssembler transactions = mock(BillTransactionsViewModelAssembler.class);
        server = JspRenderServer.builder(directory).jsp(PAGE)
                // The payment history has its own data and no part in the correction.
                .file(PAGES + "billTransactions.jsp", "")
                // The list of statuses fetches these.
                .bean(ProviderDao.class, physicians)
                .bean(BillingBCDao.class, visits)
                .bean(BillingStatusTypesDao.class, statuses)
                .bean(BillingDetailDao.class, mock(BillingDetailDao.class))
                .bean(ClinicLocationDao.class, mock(ClinicLocationDao.class))
                .bean(DiagnosticCodeDao.class, mock(DiagnosticCodeDao.class))
                .start();
        pages = new WcbCorrectionLoader(CLAIMS, physicians, visits, REFUSALS, statuses, transactions);
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** One claim as select_user_bill_report_wcb returns it, with no answer in any list box. */
    private static Object[] claimWithoutAnswers() {
        Object[] row = new Object[62];
        row[0] = 7;
        row[1] = CLAIM;
        row[2] = "FAKE-Bob";
        row[3] = "FAKE-Beta";
        row[4] = "1 FAKE Street";
        row[6] = "BC";
        row[9] = "01";
        row[10] = "02";
        row[11] = "1980";
        row[14] = "40.00";
        row[15] = "1";
        row[17] = 40;
        row[21] = "F";
        row[56] = "O";
        row[57] = 1;
        row[58] = "101";
        row[61] = 43;
        return row;
    }

    private static Document page(Object[] claim, String language) throws Exception {
        when(CLAIMS.select_user_bill_report_wcb(CLAIM)).thenReturn(List.<Object[]>of(claim));
        return server.request(PAGE).header("Accept-Language", language)
                .render(request -> request.setAttribute("correction", pages.find(CLAIM).orElseThrow())).assertOk().document();
    }

    private static Document page(Object[] claim) throws Exception {
        return page(claim, "en");
    }

    /** What the browser posts for a list box: the last selected choice, else the first one. */
    private static String posted(Document page, String name) {
        Element list = page.selectFirst("select[name=" + name + "]");
        Element selected = list.select("option[selected]").last();
        return (selected != null ? selected : list.selectFirst("option")).attr("value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"w_capability", "w_rehab", "w_rehabtype", "w_tofollow", "w_wcbadvisor", "w_rphysician",
            "w_duration", "w_side", "w_work", "w_estimate", "serviceLocation"})
    void shouldPostNoAnswer_whenTheClaimHasNone(String name) throws Exception {
        assertThat(posted(page(claimWithoutAnswers()), name)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"46,w_capability,N", "49,w_rehab,N", "50,w_rehabtype,O", "52,w_tofollow,N", "53,w_wcbadvisor,N",
            "33,w_rphysician,N", "34,w_duration,9", "41,w_side,R", "43,w_work,N", "48,w_estimate,9",
            "19,serviceLocation,H", "58,providerNo,101"})
    void shouldPostTheRecordedAnswer_whenTheClaimHasOne(int column, String name, String answer) throws Exception {
        Object[] claim = claimWithoutAnswers();
        claim[column] = answer;

        assertThat(posted(page(claim), name)).isEqualTo(answer);
    }

    @Test
    void shouldKeepTheRecordedPhysicianAndPlace_whenTheListsNoLongerOfferThem() throws Exception {
        Object[] claim = claimWithoutAnswers();
        claim[58] = "102";
        claim[19] = "Z";

        Document page = page(claim);

        // The save reads a blank physician as "keep the recorded one".
        assertThat(posted(page, "providerNo")).isEmpty();
        assertThat(page.select("select[name=providerNo] option[selected]").text()).isEqualTo("102");
        assertThat(posted(page, "serviceLocation")).isEqualTo("Z");
    }

    @Test
    void shouldLetAClaimBeSettledWithoutTheAnswers_whenTheReportIsNotSentAgain() throws Exception {
        Document page = page(claimWithoutAnswers());

        assertThat(page.select("input[type=submit][formnovalidate]").eachAttr("value")).containsExactly("Settle Bill");
    }

    @ParameterizedTest
    @ValueSource(strings = {"firstName", "lastName", "yearOfBirth", "monthOfBirth", "dayOfBirth", "hin", "w_gender",
            "w_area", "w_phone", "address", "city", "province", "postal", "billingAmount"})
    void shouldNotInviteAnEdit_whenTheSaveDoesNotReadTheBox(String name) throws Exception {
        assertThat(page(claimWithoutAnswers()).selectFirst("input[name=" + name + "]").hasAttr("readonly")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"w_mname", "billingUnit", "w_empname", "w_emparea", "w_wcbno", "w_ftreatment"})
    void shouldAcceptAnEdit_whenTheSaveStoresTheBox(String name) throws Exception {
        assertThat(page(claimWithoutAnswers()).selectFirst("input[name=" + name + "]").hasAttr("readonly")).isFalse();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "en | Details that cannot be edited here come from the patient chart. Use the link above to change them there."
                    + " | Change the amount on the bill",
            "fr | Les renseignements non modifiables ici proviennent du dossier du patient. Utilisez le lien ci-dessus"
                    + " pour les y modifier. | Modifier le montant sur la facture"})
    void shouldSayWhereTheDetailsAreEdited_besideTheReadOnlyBoxes(String language, String chart, String bill)
            throws Exception {
        Document page = page(claimWithoutAnswers(), language);

        assertThat(page.getElementById("chartDetailsNote").text()).isEqualTo(chart);
        Element link = page.getElementById("editBillAmount");
        assertThat(link.text()).isEqualTo(bill);
        assertThat(link.attr("href")).contains("/carlos/billing/CA/BC/reprocessBill?billingmaster_no=41");
        assertThat(link.attr("data-on-click")).isEqualTo("open-window");
    }

    @ParameterizedTest
    @CsvSource({"firstName,First Name:", "w_mname,Middle Initial:", "lastName,Last Name:", "yearOfBirth,Date Of Birth:",
            "monthOfBirth,Month Of Birth", "dayOfBirth,Day Of Birth", "hin,HIN (PHN):", "w_gender,Gender:",
            "w_area,Area code:", "w_phone,Phone:", "address,Address:", "city,City:", "province,Province:",
            "postal,Postal:", "billingAmount,Bill Amount:"})
    void shouldNameTheBox_forAScreenReader(String box, String name) throws Exception {
        assertThat(FieldNames.of(page(claimWithoutAnswers()), "input[name=" + box + "]")).containsExactly(name);
    }

    /** These two names have no text on the page, so only the person who hears them would notice a wrong one. */
    @ParameterizedTest
    @CsvSource({"en,Month Of Birth,Day Of Birth", "es,Mes nacimiento,Día de nacimiento",
            "fr,Mois de naissance,Jour de naissance", "pl,miesiąc urodzenia,dzień urodzenia",
            "pt-BR,Mês do nascimento,Dia de nascimento"})
    void shouldNameMonthAndDayOfBirth_inEveryLanguage(String language, String month, String day) throws Exception {
        assertThat(FieldNames.of(page(claimWithoutAnswers(), language), "input[name=monthOfBirth], input[name=dayOfBirth]"))
                .containsExactly(month, day);
    }

    @Test
    void shouldSendBothSavesToTheirOwnAddress_withOneNumberOfTheClaim() throws Exception {
        Object[] rawClaim = claimWithoutAnswers();
        Document correction = page(rawClaim);
        assertThat(correction.select("base").eachAttr("href")).containsExactly("/carlos/");
        Element form = correction.selectFirst("form[name=TeleplanCorrectionFormWCB]");

        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.attr("action")).isEqualTo("/carlos/billing/CA/BC/billingTeleplanCorrectionWCBSave");
        assertThat(form.selectFirst("#settleBill").attr("formaction"))
                .isEqualTo("/carlos/billing/CA/BC/billingTeleplanCorrectionWCBSettle");
        // A repeated field is joined, so a second number made every save fail.
        assertThat(form.select("[name=id]").eachAttr("value")).containsExactly("41");
        assertThat(form.select("[name=billingNo]").eachAttr("value")).containsExactly("40");
        assertThat(form.select("[name=correctionFormId]").eachAttr("value")).containsExactly("43");
        assertThat(form.select("[name=correctionVersion]").eachAttr("value"))
                .containsExactly(LegacyBillingCorrectionVersion.bcWcbCorrection(
                        new TeleplanCorrectionFormWCB(List.<Object[]>of(rawClaim)), 43));
    }

    @Test
    void shouldOfferNoSave_forASettledClaim() throws Exception {
        Object[] claim = claimWithoutAnswers();
        claim[56] = "S";

        assertThat(page(claim).select("input[type=submit]")).isEmpty();
    }

    /** A save stores every box that can be edited, so the form has to know each of them. */
    @ParameterizedTest
    @CsvSource({"19950,w_feeitem", "19951,w_extrafeeitem"})
    void shouldReadEveryBox_thatCanBeEdited(String billed, String feeField) throws Exception {
        Object[] claim = claimWithoutAnswers();
        claim[13] = billed;
        claim[54] = "19950";
        claim[55] = "19951";
        Set<String> read = Arrays.stream(WcbCorrectionForm.class.getDeclaredFields())
                .map(field -> field.isAnnotationPresent(BindParam.class) ? field.getAnnotation(BindParam.class).value() : field.getName())
                .collect(Collectors.toSet());
        Element form = page(claim).selectFirst("form[name=TeleplanCorrectionFormWCB]");
        List<String> editable = form.select("input[type=text]:not([readonly]), select, textarea").eachAttr("name");

        assertThat(editable).hasSizeGreaterThan(30).contains(feeField).allMatch(read::contains);
    }

    @ParameterizedTest
    @CsvSource({"w_mname,1", "w_reporttype,1", "w_empname,25", "w_emparea,3", "w_empphone,7", "w_wcbno,25", "w_opaddress,25",
            "w_opcity,25", "w_bp,5", "w_noi,5", "w_icd9,5", "w_ftreatment,25", "w_problem,160", "w_diagnosis,120",
            "w_capreason,240", "billingUnit,3"})
    void shouldLetNobodyTypeMore_thanTheColumnHolds(String name, String width) throws Exception {
        assertThat(page(claimWithoutAnswers()).selectFirst("[name=" + name + "]").attr("maxlength")).isEqualTo(width);
    }

    @Test
    void shouldSayWhyTheClaimWasRefused_forEveryCodeThatHasAText() throws Exception {
        TeleplanC12 refusal = new TeleplanC12();
        refusal.setDataSeq("0000009");
        refusal.setExp1("AA");
        refusal.setExp7("?!");
        when(REFUSALS.select_c12_record("O", "41")).thenReturn(List.of(refusal));
        try {
            assertThat(page(claimWithoutAnswers()).select("ul > li").eachText()).singleElement().asString()
                    .startsWith("0000009 AA - ");
        } finally {
            reset(REFUSALS);
        }
    }

    @Test
    void shouldNotOfferAFormNeededBox_becauseTheSaveDoesNotReadIt() throws Exception {
        Document page = page(claimWithoutAnswers());

        assertThat(page.select("input[name=formNeeded]")).isEmpty();
        assertThat(page.text()).doesNotContain("Form Needed");
    }
}
