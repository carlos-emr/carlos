/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.gate.ViewLinkReq2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import org.apache.struts2.ActionContext;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The window that links a laboratory report to its requisition, through its action. Patients 42 and 43
 * each have one requisition of 2007, one of 2010 and one requisition eForm.
 *
 * @since 2026-12-31
 */
@Isolated("Sets the billing region and the requisition eForm group")
@Tag("integration")
@Tag("lab")
class LinkReqJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/lab/LinkReq.jsp";
    private static final String GROUP = "lab_req_eform_group";
    private static final String REGION = "billregion";
    private static final int EFORM = 5;
    private static final int REPORT = 7;

    private final LabRequestReportLinkDao links = mock(LabRequestReportLinkDao.class);
    private final PatientLabRoutingDao routings = mock(PatientLabRoutingDao.class);
    private final CarlosProperties properties = CarlosProperties.getInstance();
    private String region;
    private String group;
    private JspRenderServer server;

    @BeforeEach
    void startServer(@TempDir Path directory) throws Exception {
        region = properties.getProperty(REGION);
        group = properties.getProperty(GROUP);
        properties.setProperty(REGION, "ON");
        properties.setProperty(GROUP, "FAKE requisitions");

        FormsDao forms = mock(FormsDao.class);
        Object[] first07 = {11, new Date(), "FAKE-First"};
        Object[] second07 = {12, new Date(), "FAKE-Second"};
        Object[] first10 = {21, new Date(), "FAKE-First"};
        Object[] second10 = {22, new Date(), "FAKE-Second"};
        when(forms.findIdFormCreatedAndPatientNameFromFormLabReq07(null)).thenReturn(List.of(first07, second07));
        when(forms.findIdFormCreatedAndPatientNameFromFormLabReq10(null)).thenReturn(List.of(first10, second10));
        when(forms.findIdFormCreatedAndPatientNameFromFormLabReq07("42")).thenReturn(List.<Object[]>of(first07));
        when(forms.findIdFormCreatedAndPatientNameFromFormLabReq10("42")).thenReturn(List.<Object[]>of(first10));
        when(forms.findIdFormCreatedAndPatientNameFromFormLabReq07("43")).thenReturn(List.<Object[]>of(second07));
        when(forms.findIdFormCreatedAndPatientNameFromFormLabReq10("43")).thenReturn(List.<Object[]>of(second10));
        when(forms.findFormCreatedFromFormLabReq07ById(anyInt())).thenReturn(List.of(new Date()));
        when(forms.findFormCreatedFromFormLabReq10ById(anyInt())).thenReturn(List.of(new Date()));

        EFormGroup member = new EFormGroup();
        member.setFormId(EFORM);
        EFormGroupDao groups = mock(EFormGroupDao.class);
        when(groups.getByGroupName("FAKE requisitions")).thenReturn(List.of(member));
        EFormDataDao eforms = mock(EFormDataDao.class);
        for (EFormData requisition : List.of(eform(31, 42), eform(32, 43))) {
            when(eforms.find(requisition.getId().intValue())).thenReturn(requisition);
            when(eforms.find((Object) requisition.getId())).thenReturn(requisition);
            when(eforms.findByDemographicIdAndFormId(requisition.getDemographicId(), EFORM))
                    .thenReturn(List.of(requisition));
        }
        when(eforms.findAllFdidByFormId(EFORM)).thenReturn(List.of(31, 32));

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilege(any(), any(), any(), (String) any())).thenReturn(true);
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x", security)
                .isolateClass(LabRequestReportLink.class)
                .bean(FormsDao.class, forms).bean(LabRequestReportLinkDao.class, links)
                .bean(PatientLabRoutingDao.class, routings)
                .bean(MeasurementsExtDao.class, mock(MeasurementsExtDao.class))
                .bean(EFormGroupDao.class, groups).bean(EFormDataDao.class, eforms).bean(EFormDao.class, mock(EFormDao.class))
                .bean(DemographicDao.class, mock(DemographicDao.class)).start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (server != null) server.close();
        restore(REGION, region);
        restore(GROUP, group);
    }

    private void restore(String key, String value) {
        if (value == null) properties.remove(key);
        else properties.setProperty(key, value);
    }

    private static EFormData eform(int id, int patient) {
        EFormData data = new EFormData();
        ReflectionTestUtils.setField(data, "id", id);
        data.setFormId(EFORM);
        data.setDemographicId(patient);
        data.setFormDate(new Date());
        return data;
    }

    private void fileReport(String type, int patient) {
        var route = new PatientLabRouting();
        route.setLabNo(REPORT);
        route.setLabType(type);
        route.setDemographicNo(patient);
        when(routings.findByLabNoAndLabType(REPORT, type)).thenReturn(List.of(route));
    }

    /** Opens the window, or posts {@code choice}, as the browser does: the action first, then its page. */
    private Document window(String table, String namedPatient, String choice) throws Exception {
        return window(table, Integer.toString(REPORT), namedPatient, choice);
    }

    private Document window(String table, String report, String namedPatient, String choice) throws Exception {
        var request = server.request(PAGE).parameter("table", table).parameter("rptid", report);
        if (namedPatient != null) request.parameter("demographicNo", namedPatient);
        if (choice != null) request.post().parameter("linkReqId", choice);
        return request.render(page -> {
            page.getSession().setAttribute("userrole", "doctor");
            page.getSession().setAttribute("user", "999998");
            LoggedInInfo.setLoggedInInfoIntoSession(page.getSession(), new LoggedInInfo());
            ActionContext.of(new HashMap<>()).withServletRequest(page).bind();
            try {
                assertThat(new ViewLinkReq2Action().execute()).isEqualTo("success");
            } finally {
                ActionContext.clear();
            }
        }).assertOk().document();
    }

    private static List<String> choices(Document window) {
        return window.select("select[name=linkReqId] option").stream().map(Element::val)
                .filter(value -> !"-1".equals(value)).toList();
    }

    @ParameterizedTest
    @CsvSource({"hl7TextMessage,HL7,42", "hl7TextMessage,HL7,43", "hl7TextMessage,HL7,",
            "labPatientPhysicianInfo,CML,43"})
    void shouldOfferTheRequisitions_ofThePatientOfTheReport(String table, String type, String namedPatient)
            throws Exception {
        fileReport(type, 42);

        assertThat(choices(window(table, namedPatient, null)))
                .containsExactly("form:formLabReq07:11", "form:formLabReq10:21", "eform:5:31");
    }

    @ParameterizedTest
    @ValueSource(strings = {"form:formLabReq07:11", "form:formLabReq10:21", "eform:5:31"})
    void shouldLinkTheRequisition_ofThePatientOfTheReport(String choice) throws Exception {
        fileReport("HL7", 42);

        assertThat(window("hl7TextMessage", null, choice).select("[role=alert]")).isEmpty();

        verifyLinked(choice);
    }

    @ParameterizedTest
    @CsvSource({"hl7TextMessage,HL7,form:formLabReq07:12", "hl7TextMessage,HL7,form:formLabReq10:22",
            "hl7TextMessage,HL7,eform:5:32", "labPatientPhysicianInfo,CML,form:formLabReq07:12"})
    void shouldNotLinkTheRequisition_ofAnotherPatient(String table, String type, String choice) throws Exception {
        fileReport(type, 42);

        assertThat(window(table, null, choice).select("[role=alert]").text()).contains("No changes were saved");

        verify(links, never()).persist(any());
        verify(links, never()).merge(any());
    }

    /** Malformed, a form that is no requisition, an eForm that does not exist; in BC there are no Ontario requisitions. */
    @ParameterizedTest
    @CsvSource({"ON,form:11", "ON,form:formLabReq99:11", "ON,eform:5:99", "BC,form:formLabReq07:11"})
    void shouldNotLink_whenTheWindowDoesNotListTheChoice(String billingRegion, String choice) throws Exception {
        properties.setProperty(REGION, billingRegion);
        fileReport("HL7", 42);

        assertThat(window("hl7TextMessage", null, choice).select("[role=alert]").text()).contains("No changes were saved");

        verify(links, never()).persist(any());
        verify(links, never()).merge(any());
    }

    /** A number beyond the range of report numbers, a table in other letters, and no number at all. */
    @ParameterizedTest
    @CsvSource({"hl7TextMessage,4294967303,form:formLabReq07:12", "hl7TextMessage,4294967303,-1",
            "HL7TEXTMESSAGE,7,form:formLabReq07:12", "HL7TEXTMESSAGE,7,-1", "hl7TextMessage,0,eform:5:32"})
    void shouldSaveNothing_whenTheRequestNamesNoReport(String table, String report, String choice) throws Exception {
        fileReport("HL7", 42);
        var link = new io.github.carlos_emr.carlos.commn.model.LabRequestReportLink();
        link.setId(3);
        when(links.findByReportTableAndReportId(any(), anyInt())).thenReturn(List.of(link));

        assertThat(window(table, report, null, choice).select("[role=alert]").text()).contains("No changes were saved");

        verify(links, never()).persist(any());
        verify(links, never()).merge(any());
        verify(links, never()).remove(any(Integer.class));
    }

    /** A report that nobody has matched yet has no patient to compare with. */
    @ParameterizedTest
    @ValueSource(strings = {"form:formLabReq07:12", "eform:5:31"})
    void shouldOfferAndLinkEveryRequisition_forAReportWithoutAPatient(String choice) throws Exception {
        fileReport("HL7", 0);

        assertThat(choices(window("hl7TextMessage", null, null))).hasSize(6).contains(choice);
        assertThat(window("hl7TextMessage", null, choice).select("[role=alert]")).isEmpty();

        verifyLinked(choice);
    }

    @Test
    void shouldRemoveTheLink_whenNoRequisitionIsChosen() throws Exception {
        fileReport("HL7", 42);
        var link = new io.github.carlos_emr.carlos.commn.model.LabRequestReportLink();
        link.setId(3);
        when(links.findByReportTableAndReportId("hl7TextMessage", REPORT)).thenReturn(List.of(link));

        assertThat(window("hl7TextMessage", null, "-1").select("[role=alert]")).isEmpty();

        verify(links).remove(3);
    }

    private void verifyLinked(String choice) {
        verify(links).persist(argThat((io.github.carlos_emr.carlos.commn.model.LabRequestReportLink link) ->
                link.getReportId() == REPORT && choice.endsWith(":" + link.getRequestId())));
    }
}
