/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.service;

import java.sql.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.LabRequestReportLinkDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import io.github.carlos_emr.carlos.lab.LabRequestReportLink;
import io.github.carlos_emr.carlos.lab.service.RequisitionLinkService.Requisition;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The links are stored in H2. The requisitions come from mocks, because their queries have tests of their own. */
@Tag("integration")
@Tag("lab")
@Transactional
@DisplayName("The requisition of a laboratory report")
class RequisitionLinkServiceIntegrationTest extends CarlosTestBase {

    private static final String REPORTS = "hl7TextMessage";
    private static final int REPORT = 9841300;
    private static final int EFORM = 7;

    @Autowired
    private LabRequestReportLinkDao links;
    @Autowired
    private MeasurementsExtDao measurements;

    private final FormsDao forms = mock(FormsDao.class);
    private final EFormDataDao filled = mock(EFormDataDao.class);
    private final Map<String, Object> staticDaos = new HashMap<>();
    private final Map<String, Object> settings = new HashMap<>();
    private RequisitionLinkService requisitions;

    @BeforeEach
    void open() {
        // A unit test in the same JVM can have loaded the class with mocks.
        bind("dao", links);
        bind("measurementsExtDao", measurements);
        configure("billregion", "ON");
        configure("lab_req_eform_group", "FAKE requisitions");

        EFormGroup member = new EFormGroup();
        member.setFormId(EFORM);
        EFormGroupDao groups = mock(EFormGroupDao.class);
        when(groups.getByGroupName("FAKE requisitions")).thenReturn(List.of(member));
        EForm template = new EForm();
        template.setFormName("FAKE blood tests");
        EFormDao eforms = mock(EFormDao.class);
        when(eforms.find(EFORM)).thenReturn(template);
        Demographic patient = new Demographic();
        patient.setLastName("FAKE");
        patient.setFirstName("Patient");
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getDemographicById(4410)).thenReturn(patient);
        requisitions = new RequisitionLinkService(forms, groups, eforms, filled, demographics);

        EFormData eform = new EFormData();
        ReflectionTestUtils.setField(eform, "id", 99);
        eform.setDemographicId(4410);
        eform.setFormDate(Date.valueOf("2026-03-04"));
        when(filled.find((Object) 99)).thenReturn(eform);
        when(filled.findByDemographicIdAndFormId(4410, EFORM)).thenReturn(List.of(eform));
        when(filled.findByFormId(EFORM)).thenReturn(List.of(eform));
        when(forms.findFormCreatedFromFormLabReq10ById(13)).thenReturn(List.of(Date.valueOf("2026-01-02")));
    }

    @AfterEach
    void restore() {
        staticDaos.forEach((field, dao) -> ReflectionTestUtils.setField(LabRequestReportLink.class, field, dao));
        settings.forEach((name, value) -> {
            if (value == null) CarlosProperties.getInstance().remove(name);
            else CarlosProperties.getInstance().put(name, value);
        });
    }

    private void bind(String field, Object dao) {
        staticDaos.put(field, ReflectionTestUtils.getField(LabRequestReportLink.class, field));
        ReflectionTestUtils.setField(LabRequestReportLink.class, field, dao);
    }

    private void configure(String name, String value) {
        settings.put(name, CarlosProperties.getInstance().setProperty(name, value));
    }

    private void assertLinkedWith(String table, int requisition, String day) {
        assertThat(links.findByReportTableAndReportId(REPORTS, REPORT))
                .extracting(link -> link.getRequestTable(), link -> link.getRequestId(),
                        link -> new Date(link.getRequestDate().getTime()).toString())
                .containsExactly(tuple(table, requisition, day));
    }

    @Test
    void shouldOfferTheFormsAndTheEForms_ofThePatient() {
        when(forms.findIdFormCreatedAndPatientNameFromFormLabReq07("4410"))
                .thenReturn(List.<Object[]>of(new Object[]{12, Date.valueOf("2025-12-31"), "FAKE, Patient"}));
        when(forms.findIdFormCreatedAndPatientNameFromFormLabReq10("4410"))
                .thenReturn(List.<Object[]>of(new Object[]{13, null, "FAKE, Patient"}));

        assertThat(requisitions.findRequisitions("4410"))
                .extracting(Requisition::reference, Requisition::form, Requisition::created)
                .containsExactly(tuple("formLabReq07:12", "Lab Req 2007", "2025-12-31"),
                        tuple("formLabReq10:13", "Lab Req 2010", ""),
                        tuple("eform_data:99", "FAKE blood tests", "2026-03-04"));
    }

    @Test
    void shouldOfferThoseOfEverybody_onlyWhenThePageNamesNoPatient() {
        assertThat(requisitions.findRequisitions(null)).extracting(Requisition::reference)
                .containsExactly("eform_data:99");
        assertThat(requisitions.findRequisitions("")).isEmpty();
    }

    @Test
    void shouldNotAskForTheOntarioForms_elsewhere() {
        CarlosProperties.getInstance().setProperty("billregion", "BC");

        requisitions.findRequisitions("4410");
        assertThat(requisitions.link(REPORTS, REPORT, "formLabReq10:13")).isFalse();

        verifyNoInteractions(forms);
    }

    @Test
    void shouldReplaceTheLink_whenAnotherRequisitionIsChosen() {
        assertThat(requisitions.link(REPORTS, REPORT, "formLabReq10:13")).isTrue();
        assertLinkedWith("formLabReq10", 13, "2026-01-02");

        assertThat(requisitions.link(REPORTS, REPORT, "eform_data:99")).isTrue();
        assertLinkedWith("eform_data", 99, "2026-03-04");

        requisitions.unlink(REPORTS, REPORT);
        assertThat(links.findByReportTableAndReportId(REPORTS, REPORT)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"eform_data:98", "formLabReq07:13", "FAKE:13", "eform_data", "eform_data:x"})
    void shouldKeepTheLink_whenTheChosenRequisitionDoesNotExist(String reference) {
        requisitions.link(REPORTS, REPORT, "formLabReq10:13");

        assertThat(requisitions.link(REPORTS, REPORT, reference)).isFalse();

        assertLinkedWith("formLabReq10", 13, "2026-01-02");
    }
}
