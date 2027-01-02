/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.administration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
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

/**
 * Renders the WorkSafeBC correction page, whose save stores every list box as the page shows it and
 * takes the worker's details from the chart. An answer the claim does not have must therefore show as
 * no answer, and a box the save does not read must not invite an edit.
 */
@Tag("integration")
@Tag("billing")
class TeleplanCorrectionWcbPageJspIntegrationTest {
    private static final String PAGES = "/WEB-INF/jsp/billing/CA/BC/";
    private static final String PAGE = PAGES + "billingTeleplanCorrectionWCB.jsp";
    private static final int CLAIM = 41;

    @TempDir
    static Path directory;
    private static final BillingmasterDAO CLAIMS = mock(BillingmasterDAO.class);
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Provider physician = new Provider("101", "FAKE-Alpha", "doctor", "F", "", "Ann");
        physician.setOhipNo("00101");
        ProviderDao physicians = mock(ProviderDao.class);
        when(physicians.getActiveProviders()).thenReturn(List.of(physician));
        BillingBCDao visits = mock(BillingBCDao.class);
        when(visits.findBillingVisits(anyString())).thenReturn(List.of(new Object[] {"A", "FAKE office"},
                new Object[] {"H", "FAKE hospital"}));
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "w")
                // The payment history has its own data and no part in the correction.
                .file(PAGES + "billTransactions.jsp", "")
                .bean(ProviderDao.class, physicians)
                .bean(BillingBCDao.class, visits)
                .bean(BillingStatusTypesDao.class, mock(BillingStatusTypesDao.class))
                .bean(BillingmasterDAO.class, CLAIMS)
                .bean(TeleplanC12Dao.class, mock(TeleplanC12Dao.class))
                .bean(BillingDetailDao.class, mock(BillingDetailDao.class))
                .bean(ClinicLocationDao.class, mock(ClinicLocationDao.class))
                .bean(DiagnosticCodeDao.class, mock(DiagnosticCodeDao.class))
                .start();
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
        return server.request(PAGE).parameter("billing_no", "41").header("Accept-Language", language).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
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

    @Test
    void shouldPostOneVersionOfBothRows_whenOpeningACorrection() throws Exception {
        Object[] claim = claimWithoutAnswers();
        String version = BillingmasterDAO.WcbCorrection.fromDisplay(claim).version();
        String selector = "form input[type=hidden][name=correctionVersion]";

        assertThat(version).matches("[0-9a-f]{64}");
        assertThat(page(claim).select(selector).eachAttr("value")).containsExactly(version);
        claim[38] = "FAKE diagnosis A";
        String revised = BillingmasterDAO.WcbCorrection.fromDisplay(claim).version();
        assertThat(revised).isNotEqualTo(version);
        assertThat(page(claim).select(selector).eachAttr("value")).containsExactly(revised);
        claim[15] = "2";
        String adjusted = BillingmasterDAO.WcbCorrection.fromDisplay(claim).version();
        assertThat(adjusted).isNotEqualTo(revised);
        assertThat(page(claim).select(selector).eachAttr("value")).containsExactly(adjusted);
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
        assertThat(link.attr("onclick")).contains("/carlos/billing/CA/BC/reprocessBill?billingmaster_no=41");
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
    void shouldNotOfferAFormNeededBox_becauseTheSaveDoesNotReadIt() throws Exception {
        Document page = page(claimWithoutAnswers());

        assertThat(page.select("input[name=formNeeded]")).isEmpty();
        assertThat(page.text()).doesNotContain("Form Needed");
    }
}
