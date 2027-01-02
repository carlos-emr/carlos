/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

@DisplayName("BillFormWindowController and BillingReportController")
@Tag("unit")
@Tag("billing")
class BillFormWindowControllerUnitTest {

    private static final String BC = "/billing/CA/BC/";

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    /** The rights of the user, each as object and level. */
    private final Set<String> held = new HashSet<>(Set.of("_billing:r", "_report:r"));
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingmasterDAO claims = mock(BillingmasterDAO.class);
    private final DxReferenceViewModelAssembler dxReferences = mock(DxReferenceViewModelAssembler.class);
    private final WcbFormsViewModelAssembler wcbFormsAssembler = mock(WcbFormsViewModelAssembler.class);
    private final SupportPickerViewModelAssembler supportPickers = mock(SupportPickerViewModelAssembler.class);
    private final BcBillingReportViewModelAssembler reports = mock(BcBillingReportViewModelAssembler.class);
    private final BillingAccountReportsViewModelAssembler accountReports = mock(BillingAccountReportsViewModelAssembler.class);
    private final ApplicationContext rightsRoot = PageServletFixture.root(rights);
    private final GenericApplicationContext beansRoot = createBeansRoot();
    private final PageServletFixture pages = new PageServletFixture(
            beansRoot, BillFormWindowController.class, BillingReportController.class);

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    private GenericApplicationContext createBeansRoot() {
        GenericApplicationContext context = new GenericApplicationContext(rightsRoot);
        context.registerBean("billingmasterDAO", BillingmasterDAO.class, () -> claims);
        context.registerBean(DxReferenceViewModelAssembler.class, () -> dxReferences);
        context.registerBean(WcbFormsViewModelAssembler.class, () -> wcbFormsAssembler);
        context.registerBean(SupportPickerViewModelAssembler.class, () -> supportPickers);
        context.registerBean(BcBillingReportViewModelAssembler.class, () -> reports);
        context.registerBean(BillingAccountReportsViewModelAssembler.class, () -> accountReports);
        context.refresh();
        return context;
    }

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), isNull())).thenAnswer(
                asked -> held.contains(asked.getArgument(1) + ":" + asked.getArgument(2)));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        beansRoot.close();
        if (rightsRoot instanceof ConfigurableApplicationContext configurable) {
            configurable.close();
        }
        settings.close();
    }

    /** @param address may have a query, as the pages write it */
    private void send(String method, String address) throws Exception {
        String[] parts = address.split("\\?", 2);
        request = pages.signedIn(method, BC + parts[0]);
        if (parts.length > 1) {
            for (String parameter : parts[1].split("&")) {
                String[] pair = parameter.split("=", 2);
                request.addParameter(pair[0], pair[1]);
            }
        }
        response = pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({
        "_billing, ViewBillingCalendarPopup?year=2026&month=12&type=service, billingCalendarPopup",
        "_billing, ViewDxReference?demographicNo=9, DxReference",
        "_billing, ViewWcbForms?demographicNo=9&wcbid=7, wcbForms",
        "_billing, support/BillingCodes?form=bcCodeAssociationForm&field=xml_other1, support/billingcodes",
        "_billing, support/BillingFeeItem?form=0&field=2, support/billingfeeitem",
        "_billing, support/BodyPart?form=0&field=2, support/bodypart",
        "_billing, support/Icd9?form=0&field=2, support/icd9",
        "_billing, support/NatureInjury?form=0&field=2, support/natureinjury",
        "_report, ViewBillingReportCenter?displaymode=billreport, billingReportCenter",
        "_report, ViewBillingReportControl?reportAction=billed, billingReportControl",
        "_report, ViewBillingAccountReports, billingAccountReports"})
    void shouldOpenTheWindow_withItsRightInBritishColumbiaOnly(String right, String address, String page) throws Exception {
        send("GET", address);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualToIgnoringCase("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");

        settings.set("billregion", "ON");
        send("GET", address);
        assertThat(response.getStatus()).isEqualTo(404);

        settings.set("billregion", "BC");
        held.remove(right + ":r");
        send("GET", address);
        assertThat(response.getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({"ViewBillingCalendarPopup, 0 0 0", "ViewBillingCalendarPopup?year=2026&month=12&delta=-1, 2026 12 -1"})
    void shouldHandTheMonthToTheCalendar_orNothing(String address, String month) throws Exception {
        send("GET", address);

        assertThat(request.getAttribute("year") + " " + request.getAttribute("month") + " " + request.getAttribute("delta"))
                .isEqualTo(month);
    }

    @Test
    void shouldHandTheReportsOfThePatient_toTheListForWorkSafeBc() throws Exception {
        List<WCB> reports = List.of(new WCB());
        when(claims.getWCBForms(9)).thenReturn(reports);

        send("GET", "ViewWcbForms?demographicNo=9");

        assertThat(request.getAttribute("wcbForms")).isSameAs(reports);
    }

    @Test
    void shouldHandTheDiagnosisModel_toTheDxReferencePicker() throws Exception {
        DxReferenceViewModel model = new DxReferenceViewModel(List.of(
                new DxReferenceViewModel.DxEntry("780", "General symptoms", 3)));
        when(dxReferences.assemble("9")).thenReturn(model);

        send("GET", "ViewDxReference?demographicNo=9");

        assertThat(request.getAttribute("page")).isSameAs(model);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ViewWcbForms", "ViewWcbForms?demographicNo=", "ViewWcbForms?demographicNo=FAKE",
        "ViewBillingCalendarPopup?year=FAKE&month=12", "support/BillingCodes?form=&field=xml_other1",
        "support/BillingCodes?form=form.name&field=xml_other1", "support/BillingCodes?form=x'];alert(1);//&field=xml_other1",
        "support/BillingCodes?form=bcCodeAssociationForm&field=a b", "support/BillingCodes?form=bcCodeAssociationForm"})
    void shouldRefuse_whatCannotBeRead(String address) throws Exception {
        send("GET", address);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(claims);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ViewWcbForms", "support/Icd9", "ViewBillingReportControl"})
    void shouldAnswerNoPost_becauseTheWindowsOnlyShow(String address) throws Exception {
        send("POST", address);

        assertThat(response.getStatus()).isEqualTo(405);
    }
}
