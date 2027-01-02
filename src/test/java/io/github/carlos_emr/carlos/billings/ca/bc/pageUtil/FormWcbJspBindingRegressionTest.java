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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Month;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportController;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportForm;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportPageViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.wcb.WcbReportService;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Verifies {@code formwcb.jsp} EL field bindings, labels, unique IDs, read-only guard, pick-list encoding,
 * and {@link WcbReportPageViewModel} population after migration off JSP scriptlets (issue #4864).
 */
@Tag("unit")
@Tag("billing")
@DisplayName("formwcb.jsp field bindings")
class FormWcbJspBindingRegressionTest extends CarlosUnitTestBase {

    private static final Path FORM_WCB_JSP = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC/formwcb.jsp");
    private static final Path FORM_WCB_JS = Path.of("src/main/webapp/js/billing/CA/BC/formwcb.js");
    private static final String HOSTILE = "O'Brien \"></textarea><script>alert(1)</script><img src=x onerror=alert(2)>";

    private enum Kind { TEXT, TEXTAREA, RADIO, CHECKBOX, SELECT }

    private record Field(String name, Kind kind, List<String> values) {
        String property() {
            return Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }

        @Override
        public String toString() {
            return name;
        }
    }

    private static Field text(String name) {
        return new Field(name, Kind.TEXT, List.of());
    }

    private static Field textarea(String name) {
        return new Field(name, Kind.TEXTAREA, List.of());
    }

    private static Field radio(String name, String... values) {
        return new Field(name, Kind.RADIO, List.of(values));
    }

    private static final List<Field> FIELDS = List.of(
            text("w_servicelocation"),
            new Field("formNeeded", Kind.CHECKBOX, List.of("1")),
            radio("w_reporttype", "F", "C"),
            text("w_wcbno"), text("w_empname"), text("w_opaddress"), text("w_opcity"), text("w_emparea"),
            text("w_empphone"), text("w_lname"), text("w_fname"), text("w_mname"), text("w_dob"), text("w_gender"),
            text("w_phn"), text("w_area"), text("w_phone"), text("w_address"), text("w_city"), text("w_postal"),
            radio("w_rphysician", "Y", "N"),
            radio("w_duration", "1", "2", "9"),
            text("w_ftreatment"),
            textarea("w_problem"),
            text("w_servicedate"), text("w_doi"), text("w_diagnosis"), text("w_feeitem"), text("w_extrafeeitem"),
            text("w_icd9"), text("w_bp"),
            new Field("w_side", Kind.SELECT, List.of("L", "R", "B")),
            text("w_noi"),
            radio("w_work", "Y", "N"),
            text("w_workdate"),
            textarea("w_clinicinfo"),
            radio("w_capability", "Y", "N"),
            textarea("w_capreason"),
            radio("w_estimate", "0", "1", "2", "3", "9"),
            radio("w_rehab", "Y", "N"),
            radio("w_rehabtype", "C", "O"),
            radio("w_wcbadvisor", "Y", "N"),
            text("w_estimatedate"),
            radio("w_tofollow", "Y", "N"),
            text("w_payeeno"), text("w_pracno"));

    private static final Set<String> PAGE_PARAMETERS = Set.of("demographic_no", "providerNo", "wcbFormId",
            "carlosFormSubmission");
    private static final Set<String> DATE_FIELDS = Set.of("w_dob", "w_servicedate", "w_doi", "w_workdate",
            "w_estimatedate");

    private static final String FORM_ACTION = "action=\"${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/formwcb\"";
    private static final Pattern CONTROL = Pattern.compile("<(input|textarea|select)\\b[^>]*>");
    private static final Pattern NAME = Pattern.compile("\\bname=\"([^\"]*)\"");
    private static final Pattern VALUE = Pattern.compile("\\bvalue=\"([^\"]*)\"");
    private static final Pattern ID = Pattern.compile("\\bid=\"([^\"]*)\"");

    private static String jsp;
    private static String js;
    private static final Map<String, List<String>> CONTROLS = new LinkedHashMap<>();

    @BeforeAll
    static void readPage() throws IOException {
        jsp = Files.readString(FORM_WCB_JSP, StandardCharsets.UTF_8);
        js = Files.readString(FORM_WCB_JS, StandardCharsets.UTF_8);

        int action = jsp.indexOf(FORM_ACTION);
        assertThat(action).as("WCBForm form action").isPositive();
        String form = jsp.substring(jsp.lastIndexOf("<form ", action), jsp.indexOf("</form>", action));
        Matcher control = CONTROL.matcher(form);
        while (control.find()) {
            String tag = control.group(1);
            int end = tag.equals("input") ? control.end() : form.indexOf("</" + tag + ">", control.end()) + tag.length() + 3;
            Matcher name = NAME.matcher(control.group());
            if (name.find()) {
                CONTROLS.computeIfAbsent(name.group(1), _ -> new ArrayList<>()).add(form.substring(control.start(), end));
            }
        }
    }

    static Stream<Field> fields() {
        return FIELDS.stream();
    }

    @Test
    @DisplayName("should list every field of the WCBForm form in the binding table, with its radio values")
    void shouldListEveryFormField_inTheBindingTable() {
        Set<String> pageFields = new LinkedHashSet<>(CONTROLS.keySet());
        pageFields.removeAll(PAGE_PARAMETERS);

        assertThat(pageFields).containsExactlyElementsOf(FIELDS.stream().map(Field::name).toList());
        for (Field field : FIELDS) {
            if (field.kind() == Kind.RADIO) {
                assertThat(CONTROLS.get(field.name()).stream().map(FormWcbJspBindingRegressionTest::valueAttribute))
                        .as("the %s radio values", field.name())
                        .containsExactlyElementsOf(field.values());
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fields")
    @DisplayName("should label each of the field's controls")
    void shouldLabelEachControl_ofEachField(Field field) {
        for (String control : CONTROLS.get(field.name())) {
            if (control.contains("type=\"hidden\"")) {
                continue;
            }
            Matcher id = ID.matcher(control);
            assertThat(id.find()).as("a %s control has an id", field.name()).isTrue();
            assertThat(jsp).as("the label for %s", id.group(1)).contains("<label for=\"" + id.group(1) + "\"");
        }
    }

    @Test
    @DisplayName("should give each control of the form its own id")
    void shouldGiveEachControlItsOwnId_inTheForm() {
        List<String> ids = CONTROLS.values().stream().flatMap(List::stream).map(ID::matcher)
                .filter(Matcher::find).map(id -> id.group(1)).toList();
        assertThat(ids).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("should name the form WCBForm and wire lookup/clear actions through external JS")
    void shouldNameTheForm_forItsLookupsAndScripts() {
        assertThat(jsp).contains("<form name=\"WCBForm\"")
                .contains(FORM_ACTION)
                .contains("data-lookup=\"fee\" data-field=\"w_feeitem\"")
                .contains("data-on-click=\"billing.bc.wcb.clearField\" data-field-id=\"w_workdate\"");
        assertThat(js).contains("'/billing/CA/BC/support/BillingFeeItem'")
                .contains("'/billing/CA/BC/support/Icd9'")
                .contains("'/billing/CA/BC/support/BodyPart'")
                .contains("'/billing/CA/BC/support/NatureInjury'");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fields")
    @DisplayName("should bind each field to its encoded WcbReportPageViewModel entry")
    void shouldBindEachField_toEncodedViewModelEntry(Field field) {
        String joined = String.join("\n", CONTROLS.get(field.name()));
        switch (field.kind()) {
            case TEXT -> assertThat(joined).contains("carlos:forHtmlAttribute(wcbPage.fields()['" + field.name() + "'])");
            case TEXTAREA -> assertThat(joined)
                    .contains("<carlos:encode value=\"${wcbPage.fields()['" + field.name() + "']}\" context=\"html\"/>");
            case CHECKBOX -> assertThat(joined).contains("wcbPage.formNeededChecked()");
            case RADIO -> {
                for (String value : field.values()) {
                    assertThat(joined).contains("wcbPage.fields()['" + field.name() + "'] eq '" + value + "'");
                }
            }
            case SELECT -> assertThat(joined)
                    .contains("items=\"${wcbPage.injuryLocations()}\"")
                    .contains("carlos:forHtmlAttribute(injury.sideType())")
                    .contains("injury.picked()")
                    .contains("<carlos:encode value=\"${injury.sideDesc()}\" context=\"html\"/>");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fields")
    @DisplayName("should copy new and saved WCBForm values into WcbReportPageViewModel")
    void shouldCopyFormValues_intoViewModel(Field field) throws Exception {
        WcbDao wcbDao = mock(WcbDao.class);
        BillingBCDao billingBcDao = mock(BillingBCDao.class);
        when(billingBcDao.findInjuryLocations()).thenReturn(List.<Object[]>of(
                new Object[]{"L", "Left"}, new Object[]{"R", "Right"}, new Object[]{"B", "Both"}));
        WcbReportLoader loader = new WcbReportLoader(mock(DemographicManager.class), mock(ProviderDao.class),
                wcbDao, billingBcDao);

        Method formSetter = WCBForm.class.getMethod("set" + field.property(), String.class);
        WCBForm form = new WCBForm();
        String value = switch (field.kind()) {
            case CHECKBOX -> "true";
            case RADIO, SELECT -> field.values().getFirst();
            default -> "FAKE " + field.name() + " " + HOSTILE;
        };
        formSetter.invoke(form, value);
        WcbReportPageViewModel view = loader.page(form, false, false, null);

        switch (field.kind()) {
            case CHECKBOX -> assertThat(view.formNeededChecked()).isTrue();
            case SELECT -> assertThat(view.injuryLocations()).filteredOn(WcbReportPageViewModel.InjuryLocationOption::picked)
                    .extracting(WcbReportPageViewModel.InjuryLocationOption::sideType).containsExactly(value);
            default -> assertThat(view.fields().get(field.name())).isEqualTo(value);
        }

        if (DATE_FIELDS.contains(field.name())) {
            WCB saved = new WCB();
            setterOf(field.property()).invoke(saved, Date.from(LocalDate.of(2026, Month.MARCH, 14)
                    .atStartOfDay(ZoneId.systemDefault()).toInstant()));
            WCBForm savedForm = new WCBForm();
            savedForm.setWCBForms(saved);
            assertThat(loader.page(savedForm, true, false, null).fields().get(field.name())).isEqualTo("2026-03-14");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fields")
    @DisplayName("should save what each field posts to its column")
    void shouldSavePostedValue_forEachField(Field field) throws Exception {
        Method column = WCB.class.getMethod("get" + field.property());

        List<String> values = switch (field.kind()) {
            case RADIO, SELECT -> field.values();
            case CHECKBOX -> List.of("1");
            default -> List.of(DATE_FIELDS.contains(field.name()) ? "2026-03-14" : "FAKE " + field.name() + " " + HOSTILE);
        };
        for (String value : values) {
            Object saved = column.invoke(post(field.name(), value));

            Object expected = saved instanceof Date ? value : column.getReturnType() == int.class
                    ? (Object) Integer.parseInt(value) : value;
            Object actual = saved instanceof Date date
                    ? Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                    : saved;
            assertThat(actual).as("%s=%s saved", field.name(), value).isEqualTo(expected);
        }
        if (field.kind() == Kind.CHECKBOX) {
            assertThat(column.invoke(post("w_fname", "FAKE"))).as("formNeeded clear, saved").isEqualTo(0);
        }
    }

    @Test
    @DisplayName("should encode hidden bill identifiers and practitioner name")
    void shouldEncodeOtherWrittenValues_inTheForm() {
        assertThat(jsp)
                .contains("name=\"demographic_no\" value=\"${carlos:forHtmlAttribute(wcbPage.demographicNo())}\"")
                .contains("name=\"providerNo\" value=\"${carlos:forHtmlAttribute(wcbPage.providerNo())}\"")
                .contains("name=\"wcbFormId\" id=\"wcbFormId\" value=\"${carlos:forHtmlAttribute(wcbPage.wcbFormId())}\"")
                .contains("(<carlos:encode value=\"${wcbPage.pracName()}\" context=\"html\"/>)");
    }

    @Test
    void shouldOfferNoSave_onASavedForm() {
        int guard = jsp.indexOf("<c:if test=\"${not wcbPage.readonly()}\">");
        int end = jsp.indexOf("<input type=\"button\" value=\"Cancel\"", guard);

        assertThat(guard).isPositive();
        assertThat(jsp.substring(guard, end)).contains("id=\"save\"", "/billing/CA/BC/formwcbSaveAndClose",
                "/billing/CA/BC/formwcbSaveAndBill");
        assertThat(jsp.substring(0, guard) + jsp.substring(end)).doesNotContain("type=\"submit\"");
    }

    @Test
    @DisplayName("should filter blank claim numbers and encode pick-list data attributes")
    void shouldKeepPickListValuesInert_inDataAttributes() {
        WcbDao wcbDao = mock(WcbDao.class);
        Wcb blankClaim = new Wcb();
        blankClaim.setWcbNo("   ");
        blankClaim.setEmpName("FAKE-Emp " + HOSTILE);
        Wcb validClaim = new Wcb();
        validClaim.setWcbNo("12345");
        validClaim.setEmpName("FAKE-Emp2");
        validClaim.setIcd9("780");
        when(wcbDao.findByDemographic(42)).thenReturn(List.of(blankClaim, validClaim));
        WcbReportLoader loader = new WcbReportLoader(mock(DemographicManager.class), mock(ProviderDao.class),
                wcbDao, mock(BillingBCDao.class));
        WCBForm form = new WCBForm();
        form.setDemographic_no("42");

        WcbReportPageViewModel view = loader.page(form, false, false, null);

        assertThat(view.employers()).hasSize(2);
        assertThat(view.claims()).extracting(WcbReportPageViewModel.ClaimOption::claimNumber).containsExactly("12345");
        assertThat(jsp)
                .contains("data-on-click=\"billing.bc.wcb.setClaim\"")
                .contains("data-wcb-no=\"${carlos:forHtmlAttribute(claim.claimNumber())}\"")
                .contains("data-on-click=\"billing.bc.wcb.setEmployer\"")
                .contains("data-emp-name=\"${carlos:forHtmlAttribute(emp.empName())}\"");
        Document parsed = Jsoup.parse(jsp);
        Element claimLink = parsed.selectFirst("a[data-on-click=billing.bc.wcb.setClaim]");
        assertThat(claimLink).isNotNull();
        assertThat(claimLink.hasAttr("onclick")).isFalse();
    }

    private static WCB post(String field, String value) throws Exception {
        BillingmasterDAO reports = mock(BillingmasterDAO.class);
        SecurityInfoManager everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        try (ClinicSettings _ = new ClinicSettings().set("billregion", "BC");
             PageServletFixture pages = PageServletFixture.with(everyRight, WcbReportController.class, () ->
                     new WcbReportController(new WcbReportService(mock(OriginalFormTable.class), reports),
                             mock(WcbReportLoader.class)))) {
            MockHttpServletRequest request = pages.signedIn("POST", "/billing/CA/BC/formwcb");
            request.setParameter("demographic_no", "42");
            request.setParameter(field, value);
            assertThat(pages.send(request).getStatus()).isEqualTo(302);
        }
        ArgumentCaptor<WCB> stored = ArgumentCaptor.forClass(WCB.class);
        verify(reports).saveInTransaction(stored.capture());
        return stored.getValue();
    }

    private static String valueAttribute(String control) {
        Matcher value = VALUE.matcher(control);
        return value.find() ? value.group(1) : null;
    }

    private static Method setterOf(String property) {
        return Stream.of(WCB.class.getMethods()).filter(m -> m.getName().equals("set" + property)
                && m.getParameterCount() == 1).findFirst()
                .orElseThrow(() -> new AssertionError("WCB has no set" + property + "(…)"));
    }
}
