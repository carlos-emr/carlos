/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.commn.dao.ContactDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.CountryCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.commn.model.ConsentType;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.commn.service.ContactDirectoryService;
import io.github.carlos_emr.carlos.demographic.cdsexport.assembler.CdsExportViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.demographic.data.ProvinceNames;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.demographic.pageUtil.MasterRecordViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.CareTeamProviderOptions;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicEditHelper;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicEditPageViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.DemographicEditVersion;
import io.github.carlos_emr.carlos.demographic.pageUtil.MasterRecordCountries;
import io.github.carlos_emr.carlos.demographic.pageUtil.MasterRecordReadViewModelAssembler;
import io.github.carlos_emr.carlos.demographic.pageUtil.Util;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DayWorkSchedule;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.BuildInfo;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

/**
 * Renders the whole Master Record page ({@code edit.jsp}, the {@code success} result of
 * {@code demographic/DemographicEdit}, with its real fragments {@code edit-view.jsp},
 * {@code edit-form-personal.jsp} and {@code edit-form-clinical.jsp}) for a FAKE patient whose
 * stored values each hold a double quote, markup and a literal {@code &amp;}, and pins what three
 * Master Record changes print, for which #6336 found only source-text tests:
 *
 * <ul>
 *   <li>8872cdd32c67 (#6271): {@code edit.jsp} loads {@code js/demographic/custom-selects.js},
 *       deferred, for the Update Record form; {@code edit-form-clinical.jsp} reopens a configured
 *       custom select on the saved option through {@code DemographicCustomFieldSelect.markSaved},
 *       inside the {@code data-custom-select-name} cell the script reads, and encodes the
 *       provider, roster and patient status, referral doctor, chart number, paper chart and custom
 *       field values;</li>
 *   <li>e604dcd6578a (#6272): {@code edit-form-personal.jsp} prints the postal codes, phones,
 *       extensions, health card number and version, SIN and cytology number, and their hidden
 *       {@code Orig} copies, HTML-attribute encoded, so an unchanged Update Record posts them
 *       back whole;</li>
 *   <li>ab151f26822a (#6237): {@code edit-view.jsp} shows the phone lines, postal codes, health
 *       card, chart number, statuses, alert, contacts, custom values and notes as text, and a
 *       roster status code the bundle does not know as the stored code.</li>
 * </ul>
 *
 * <p>The request holds what {@code DemographicEditController} sets (its lines 351-426), with its DAOs
 * and managers as mocks. The configuration is the bundled {@code carlos.properties}, with the keys
 * these assertions depend on pinned on the shared {@code CarlosProperties} for this class and their
 * raw values put back afterwards, as other tests of that singleton do: the three custom fields
 * {@code demographicExt}/{@code demographicExtForm} configure (neither has a bundled value), and
 * the bundled values of the sections read here. Only three includes are stand-ins: the patient
 * search route {@code ViewZdemographicFullTitleSearch} (a page controller) and the two
 * health-care-team fragments, which load their own data.</p>
 *
 * <p>The webapp loader gives {@code demographic.pageUtil.Util} fixture-local copies of its static
 * DAOs. {@code OtherIdManager} is called only for
 * {@code meditech_id}, which is pinned off so these pages never initialise it.</p>
 */
@Tag("integration")
@Tag("demographic")
class MasterRecordEditPageJspIntegrationTest {
    private static MasterRecordViewModelAssembler pages;
    private static MasterRecordReadViewModelAssembler readViewAssembler;
    private static ScheduleTemplateCodeDao templateCodes;
    private static final String PAGE = "/WEB-INF/jsp/demographic/edit.jsp";
    private static final String PHONE_POSTBACK = "/WEB-INF/jsp/demographic/phonePostback.jsp";
    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";
    private static final String NURSE = "999997";
    private static final String MIDWIFE = "999996";
    private static final int CONTACT_ID = 7001;
    /** A title no list offers, with the markup that must stay text. The column holds ten characters. */
    private static final String UNLISTED_TITLE = "<i>\"Dr&";
    private static final List<MasterRecordCountries.Option> COUNTRIES = List.of(
            new MasterRecordCountries.Option("CA", "FAKE Canada"), new MasterRecordCountries.Option("US", "FAKE States"));

    private static final String POSTAL = hostile("postal");
    private static final String RESIDENTIAL_POSTAL = hostile("residential-postal");
    private static final String PHONE = hostile("phone");
    private static final String PHONE2 = hostile("phone2");
    private static final String HOME_EXT = hostile("home-ext");
    private static final String WORK_EXT = hostile("work-ext");
    private static final String CELL = hostile("cell");
    private static final String HIN = hostile("hin");
    private static final String VER = hostile("ver");
    private static final String SIN = hostile("sin");
    private static final String CYTOLOGY = hostile("cytology");
    private static final String CHART_NO = hostile("chart");
    private static final String ROSTER_STATUS = hostile("roster-status");
    private static final String PATIENT_STATUS = hostile("patient-status");
    private static final String REFERRAL_NAME = hostile("referral-doctor");
    private static final String REFERRAL_NO = hostile("referral-no");
    private static final String ALERT = hostile("alert");
    private static final String NOTES = hostile("notes");
    private static final String ARCHIVED_DATE = hostile("archived-date");
    private static final String ARCHIVED_PROGRAM = hostile("archived-program");
    private static final String LANGUAGE_NOTE = hostile("language-note");
    private static final String CONTACT_ROLE = hostile("contact-role");
    private static final String CONTACT_LAST = hostile("contact");
    private static final String MRP_LAST = hostile("mrp");
    private static final String NURSE_LAST = hostile("nurse");
    private static final String MIDWIFE_LAST = hostile("midwife");
    /** How the read view names the MRP, who has left the clinic: as the edit form's list does. */
    private static final String MRP_DISPLAY = MRP_LAST + ", FAKE (Inactive)";

    /**
     * Configuration this class pins: three custom fields (a select whose template default comes
     * after the option this patient saved, a multiple select this patient cleared, and a text box),
     * the bundled values of the sections these assertions read, and {@code meditech_id} off.
     */
    private static final Map<String, String> PINNED_PROPERTIES = pinnedProperties();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    /** The raw values the pinned keys held before this class, null for an absent key. */
    private static final Map<String, Object> propertiesBefore = new HashMap<>();

    @BeforeAll
    static void startServer() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        PINNED_PROPERTIES.forEach((key, value) -> {
            propertiesBefore.put(key, properties.get(key));
            properties.setProperty(key, value);
        });

        ContactDao contacts = mock(ContactDao.class);
        Contact external = new Contact();
        external.setId(CONTACT_ID);
        external.setLastName(CONTACT_LAST);
        external.setFirstName("Sam");
        when(contacts.find(CONTACT_ID)).thenReturn(external);
        DemographicContactDao demographicContacts = mock(DemographicContactDao.class);
        when(demographicContacts.findByDemographicNo(Integer.parseInt(PATIENT))).thenReturn(List.of(contact()));
        DemographicMergedDao merged = mock(DemographicMergedDao.class);
        when(merged.findCurrentByDemographicNo(anyInt())).thenReturn(List.of());
        when(merged.findCurrentByMergedTo(anyInt())).thenReturn(List.of());
        var readable = new DemographicMerged();
        readable.setDemographicNo(1002);
        var nested = new DemographicMerged();
        nested.setDemographicNo(1003);
        var restricted = new DemographicMerged();
        restricted.setDemographicNo(1004);
        when(merged.findCurrentByMergedTo(1001)).thenReturn(List.of(readable, restricted));
        when(merged.findCurrentByMergedTo(1002)).thenReturn(List.of(nested));
        var access = mock(SecurityInfoManager.class);
        when(access.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull(String.class))).thenReturn(true);
        when(access.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), any(String.class)))
                .thenAnswer(call -> !"1004".equals(call.getArgument(3)));
        when(access.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        AppointmentManager appointments = mock(AppointmentManager.class);
        when(appointments.getNextAppointmentDate(any(Integer.class))).thenReturn("2026-12-01");
        pages = new MasterRecordViewModelAssembler(new DemographicMergeResolver(merged), access, appointments,
                mock(ProgramManager2.class), mock(UserPropertyDAO.class), mock(CdsExportViewModelAssembler.class));
        ScheduleManager schedules = mock(ScheduleManager.class);
        when(schedules.getDayWorkSchedule(eq(PROVIDER), any(Calendar.class))).thenAnswer(call -> {
            Calendar start = (Calendar) call.getArgument(1, Calendar.class).clone();
            start.set(Calendar.HOUR_OF_DAY, 9);
            var work = new DayWorkSchedule();
            work.setTimeSlotDurationMin(15);
            work.getTimeSlots().put(start, 'A');
            return work;
        });
        when(schedules.getOccupiedMinutes(eq(PROVIDER), any(java.util.Date.class))).thenReturn(new BitSet());

        ScheduleTemplateCodeDao scheduleTemplateCodes = mock(ScheduleTemplateCodeDao.class);
        var code = new ScheduleTemplateCode();
        code.setCode('A');
        code.setDuration("15");
        when(scheduleTemplateCodes.findTemplateCodes()).thenReturn(List.of(code));
        templateCodes = scheduleTemplateCodes;
        ProviderDao recordedProviders = recordedProviders();
        ContactDirectoryService contactDirectoryService = new ContactDirectoryService(contacts,
                mock(ProfessionalContactDao.class), demographicContacts, mock(DemographicDao.class),
                mock(ProviderDao.class), mock(ProfessionalSpecialistDao.class), mock(ContactSpecialtyDao.class));
        readViewAssembler = new MasterRecordReadViewModelAssembler(mock(DemographicExtDao.class), recordedProviders,
                scheduleTemplateCodes, schedules, mock(DemographicManager.class), demographicContacts,
                contactDirectoryService, access, mock(ProgramReferralManager.class));

        server = JspRenderServer.builder(directory)
                .isolateClass(Util.class)
                .jsp(PAGE, PHONE_POSTBACK)
                .file("/WEB-INF/jsp/demographic/displayHealthCareTeam.jsp", "<div id=\"stand-in-health-care-team\"></div>\n")
                .file("/WEB-INF/jsp/demographic/manageHealthCareTeam.jsp", "<div id=\"stand-in-manage-health-care-team\"></div>\n")
                .servlet("/demographic/ViewZdemographicFullTitleSearch", new HttpServlet() {
                    @Override
                    protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
                        response.getWriter().write("<div id=\"stand-in-patient-search\"></div>");
                    }
                })
                .bean(SecurityInfoManager.class, holdingBothRoles(access))
                .bean(SecObjPrivilegeDao.class, rights())
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                .bean(AppointmentManager.class, appointments)
                .bean(DemographicMergedDao.class, merged)
                .bean(RecycleBinDao.class, mock(RecycleBinDao.class))
                .bean(ScheduleManager.class, schedules)
                .bean(PartialDateDao.class, mock(PartialDateDao.class))
                .bean(ProgramManager.class, servicePrograms())
                .bean(ContactDirectoryService.class, contactDirectoryService)
                .bean(ContactDao.class, contacts)
                .bean(DemographicContactDao.class, demographicContacts)
                .bean(DemographicDao.class, mock(DemographicDao.class))
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(ProviderDao.class, recordedProviders)
                .bean(ProfessionalSpecialistDao.class, mock(ProfessionalSpecialistDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        try {
            if (server != null) {
                server.close();
            }
        } finally {
            CarlosProperties properties = CarlosProperties.getInstance();
            propertiesBefore.forEach((key, value) -> {
                if (value == null) {
                    properties.remove(key);
                } else {
                    properties.put(key, value);
                }
            });
            propertiesBefore.clear();
        }
    }

    @Test
    void shouldOfferNoExport_whenTheOperatorCanReadChartsButCannotExport() throws Exception {
        Document html = openMasterRecord();
        assertThat(html.select("[data-url*=/form/cdsExport], [data-url*=/demographic/DemographicExport]")).isEmpty();
    }

    private enum ExportAvailability { ENABLED, REFUSED, DISABLED, UNAVAILABLE }

    @ParameterizedTest
    @CsvSource({"false,ENABLED", "false,REFUSED", "false,DISABLED", "false,UNAVAILABLE",
            "true,ENABLED", "true,REFUSED", "true,DISABLED", "true,UNAVAILABLE"})
    void shouldUseOneExportDecisionForBothButtons_onTheRecordAndPhonePostback(
            boolean phonePostback, ExportAvailability availability) throws Exception {
        var access = mock(SecurityInfoManager.class);
        when(access.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull(String.class))).thenReturn(true);
        when(access.hasPrivilege(any(LoggedInInfo.class), eq("_cds_export"), eq("w"), isNull(String.class)))
                .thenReturn(availability != ExportAvailability.REFUSED);
        var exports = mock(CdsExportViewModelAssembler.class);
        if (availability == ExportAvailability.UNAVAILABLE) {
            when(exports.submissionEnabled()).thenThrow(new IllegalStateException("FAKE unavailable"));
        } else {
            when(exports.submissionEnabled()).thenReturn(availability == ExportAvailability.ENABLED);
        }
        var assembler = new MasterRecordViewModelAssembler(new DemographicMergeResolver(mock(DemographicMergedDao.class)),
                access, mock(AppointmentManager.class), mock(ProgramManager2.class), mock(UserPropertyDAO.class), exports);
        var page = server.request(phonePostback ? PHONE_POSTBACK : PAGE).parameter("demographic_no", PATIENT);
        if (phonePostback) {
            page.post().parameter("phone", "FAKE-invalid");
        }
        Document html = page.render(request -> {
            prepareMasterRecord(request, assembler);
            if (phonePostback) {
                request.setAttribute("patientPhoneEdit", true);
                request.setAttribute("phoneMessagesByInput", Map.of("phone", "FAKE invalid phone"));
            }
        }).assertOk().document();

        assertThat(html.getElementById("updatedelete")).isNotNull();
        if (phonePostback) {
            assertThat(html.expectFirst("#updatedelete input[name=phone]").val()).isEqualTo("FAKE-invalid");
        }
        assertThat(html.select("[data-url*=/demographic/DemographicExport], [data-url*=/demographic/eRourkeExport]")).isEmpty();
        var buttons = html.select("[data-url*=/form/cdsExport]");
        if (availability == ExportAvailability.ENABLED) {
            String link = JspRenderServer.CONTEXT_PATH + "/form/cdsExport#patient=" + PATIENT;
            assertThat(buttons.eachAttr("data-url")).containsExactly(link, link);
            assertThat(buttons).allMatch(button -> button.is("input[type=button][data-record-click=open]"));
            assertThat(buttons.first().closest(".record-actions")).isNotNull();
            assertThat(buttons.last().hasClass("btn-toolbar-secondary")).isTrue();
        } else {
            assertThat(buttons).isEmpty();
        }
        if (availability == ExportAvailability.REFUSED) {
            verifyNoInteractions(exports);
        } else {
            verify(exports).submissionEnabled();
        }
    }

    @Test
    void showsEachAuthorizedSourceChartAndOmitsTheRestrictedIdentifier() throws Exception {
        var links = openMasterRecord().selectFirst(".demo-toolbar-id");
        assertThat(links).isNotNull();
        assertThat(links.select("a").eachText()).containsExactly("#1001", "#1002", "#1003");
        assertThat(links.text()).doesNotContain("1004").contains("linked source charts");
    }

    @Test
    void shouldLoadTheCustomSelectsScriptDeferred_forTheUpdateRecordForm() throws Exception {
        Document html = openMasterRecord();

        Elements scripts = html.select("script[src$=/js/demographic/custom-selects.js]");
        assertThat(scripts).hasSize(1);
        Element script = scripts.first();
        assertThat(script.attr("src")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/js/demographic/custom-selects.js");
        assertThat(script.hasAttr("defer")).isTrue();
        assertThat(script.closest("head")).isNotNull();
        assertThat(Files.isRegularFile(Path.of("src/main/webapp/js/demographic/custom-selects.js"))).isTrue();
        // What the script binds to: form#updatedelete, and each enabled multiple select whose
        // data-custom-select-name cell names it.
        Element form = html.getElementById("updatedelete");
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/demographic/DemographicUpdate");
        Element sites = form.selectFirst("select[name=FAKE_Research_Sites]");
        assertThat(sites.hasAttr("multiple")).isTrue();
        assertThat(sites.hasAttr("disabled")).isFalse();
        assertThat(customSelectCellName(sites)).isEqualTo("FAKE_Research_Sites");
    }

    @Test
    void shouldKeepEveryStoredPersonalValueWhole_inThePersonalEditForm() throws Exception {
        Element form = openMasterRecord().getElementById("updatedelete");

        assertInputValue(form, "postal", POSTAL);
        assertInputValue(form, "residentialPostal", RESIDENTIAL_POSTAL);
        assertInputValue(form, "phone", PHONE);
        assertInputValue(form, "phone2", PHONE2);
        assertInputValue(form, "hin", HIN);
        assertInputValue(form, "ver", VER);
        assertInputValue(form, "sin", SIN);
        for (Map.Entry<String, String> extension : Map.of("hPhoneExt", HOME_EXT, "wPhoneExt", WORK_EXT,
                "demo_cell", CELL, "cytolNum", CYTOLOGY).entrySet()) {
            assertInputValue(form, extension.getKey(), extension.getValue());
            assertInputValue(form, extension.getKey() + "Orig", extension.getValue());
        }
        assertThat(form.select("label[for=patientNameUsed], label[for=patientPronouns]").eachAttr("for"))
                .containsExactly("patientNameUsed", "patientPronouns");
    }

    @Test
    void shouldSubmitTheSavedPhonePreference_andSupportExplicitClearing() throws Exception {
        FormElement form = (FormElement) openMasterRecord().getElementById("updatedelete");
        assertThat(form.select("input[type=checkbox][name$=Preferred]").eachAttr("name"))
                .containsExactly("homePreferred", "workPreferred", "cellPreferred");
        assertThat(form.formData()).filteredOn(field -> field.key().endsWith("Preferred"))
                .extracting(org.jsoup.Connection.KeyVal::key).containsExactly("workPreferred");
        form.selectFirst("input[name=workPreferred]").removeAttr("checked");
        assertThat(form.formData()).noneMatch(field -> field.key().endsWith("Preferred"));
        assertThat(form.formData()).anyMatch(field -> field.key().equals("phonePreferenceControls")
                && field.value().equals("true"));
    }

    @Test
    void shouldKeepStoredClinicalValuesWhole_inTheClinicalEditForm() throws Exception {
        Element form = openMasterRecord().getElementById("updatedelete");

        assertInputValue(form, "chart_no", CHART_NO);
        assertInputValue(form, "r_doctor", REFERRAL_NAME);
        assertInputValue(form, "r_doctor_ohip", REFERRAL_NO);
        assertInputValue(form, "paper_chart_archived_date", ARCHIVED_DATE);
        assertInputValue(form, "paper_chart_archived_program", ARCHIVED_PROGRAM);
        assertInputValue(form, "initial_rosterstatus", ROSTER_STATUS);
        assertInputValue(form, "initial_patientstatus", PATIENT_STATUS);
        assertSelected(form, "roster_status", ROSTER_STATUS, ROSTER_STATUS);
        assertSelected(form, "patient_status", PATIENT_STATUS, PATIENT_STATUS);
        String mrp = MRP_LAST + ",FAKE";
        assertSelected(form, "provider_no", PROVIDER, mrp);
        assertSelected(form, "resident", PROVIDER, mrp);
        assertSelected(form, "nurse", NURSE, NURSE_LAST + ",FAKE");
        assertSelected(form, "midwife", MIDWIFE, MIDWIFE_LAST + ",FAKE");
        assertThat(form.selectFirst("textarea[name=alert]").val()).isEqualTo(ALERT);
        assertThat(form.selectFirst("textarea[name=notes]").val()).isEqualTo(NOTES);
        assertInputValue(form, "FAKE_Language_Note", LANGUAGE_NOTE);
        assertInputValue(form, "FAKE_Language_NoteOrig", LANGUAGE_NOTE);
    }

    /**
     * An import or an older list leaves values the page's lists do not offer. A browser posts the first
     * option of a list in which none is selected, so each such value needs an option of its own.
     */
    @Test
    void shouldPostEveryStoredValueBack_whenTheListsDoNotOfferIt() throws Exception {
        FormElement form = editForm(patient -> {
            patient.setTitle(UNLISTED_TITLE);
            patient.setOfficialLanguage("Inuktitut");
            patient.setHcType("ZZ");
            patient.setCountryOfOrigin("YU");
            patient.setNewsletter("Zed");
            patient.setRosterTerminationReason("99");
        });

        assertThat(posted(form, "title")).containsExactly(UNLISTED_TITLE);
        assertThat(posted(form, "official_lang")).containsExactly("Inuktitut");
        assertThat(posted(form, "hc_type")).containsExactly("ZZ");
        assertThat(posted(form, "countryOfOrigin")).containsExactly("YU");
        assertThat(posted(form, "newsletter")).containsExactly("Zed");
        assertThat(posted(form, "roster_termination_reason")).containsExactly("99");
        assertSelected(form, "title", UNLISTED_TITLE, UNLISTED_TITLE);
        assertSelected(form, "hc_type", "ZZ", "ZZ");
    }

    @Test
    void shouldOfferAStoredValueOnce_whenTheListsHaveIt() throws Exception {
        FormElement form = editForm(patient -> {
            patient.setTitle("Mr");
            patient.setOfficialLanguage("French");
            patient.setHcType("US-AK");
            patient.setCountryOfOrigin("CA");
            patient.setNewsletter("Paper");
            patient.setRosterTerminationReason("44");
        });

        assertSelected(form, "title", "MR", "Mr");
        assertSelected(form, "official_lang", "French", "French");
        assertSelected(form, "hc_type", "US-AK", "US-AK-Alaska");
        assertSelected(form, "countryOfOrigin", "CA", "FAKE Canada");
        assertSelected(form, "newsletter", "Paper", "Paper");
        assertSelected(form, "roster_termination_reason", "44", "Physician ended patient enrolment");
        for (String list : List.of("title", "official_lang", "hc_type", "countryOfOrigin", "newsletter",
                "roster_termination_reason")) {
            assertThat(form.select("select[name=" + list + "] option").eachAttr("value")).as(list).doesNotHaveDuplicates();
        }
    }

    /** The save keeps the stored value of exactly these controls when they are missing; a new one belongs on its list. */
    @Test
    void shouldLeaveOutOnlyControlsTheSaveCanMiss_whenTheClinicTurnsTheirSectionsOff() throws Exception {
        List<String> controls = editForm(patient -> { }).select("[name]").eachAttr("name");
        CarlosProperties properties = CarlosProperties.getInstance();
        List<String> sections = List.of("DEMOGRAPHIC_PATIENT_CLINIC_STATUS", "DEMOGRAPHIC_PATIENT_ROSTERING");
        try {
            sections.forEach(section -> properties.setProperty(section, "false"));
            controls.removeAll(editForm(patient -> { }).select("[name]").eachAttr("name"));
        } finally {
            sections.forEach(section -> properties.setProperty(section, PINNED_PROPERTIES.get(section)));
        }

        assertThat(controls).containsExactlyInAnyOrder("provider_no", "nurse", "midwife", "resident", "r_doctor",
                "r_doctor_ohip", "initial_rosterstatus", "roster_status", "roster_enrolled_to",
                "roster_date_year", "roster_date_month", "roster_date_day", "roster_termination_date_year",
                "roster_termination_date_month", "roster_termination_date_day", "roster_termination_reason");
    }

    /** An empty control in the list's place would post a blank, which clears the stored unit. */
    @Test
    void shouldPostNoPublicHealthUnit_whenTheClinicHidesIt() throws Exception {
        assertThat(healthUnitForm("true", "2226", healthUnits(true)).select("[name=PHU]")).isEmpty();
        assertThat(healthUnitForm("false", "2226", healthUnits(true)).select("select[name=PHU]")).hasSize(1);
    }

    /** The list offers active units only. One the clinic switched off, or an import brought, needs an option of its own. */
    @Test
    void shouldPostTheStoredHealthUnitBack_whetherTheListOffersItOrNot() throws Exception {
        String imported = hostile("health-unit");

        FormElement active = healthUnitForm("false", "2226", healthUnits(true));
        FormElement switchedOff = healthUnitForm("false", "2226", healthUnits(false));
        FormElement unknown = healthUnitForm("false", imported, healthUnits(true));
        FormElement withoutList = healthUnitForm("false", "2226", null);

        for (FormElement form : List.of(active, switchedOff, withoutList)) {
            assertThat(posted(form, "PHU")).containsExactly("2226");
            assertThat(form.select("select[name=PHU] option[value=2226]")).hasSize(1);
        }
        assertSelected(active, "PHU", "2226", "FAKE Unit 2226");
        assertSelected(switchedOff, "PHU", "2226", "FAKE Unit 2226 (Inactive)");
        assertThat(switchedOff.select("select[name=PHU] option[data-retired=true]").eachAttr("value")).containsExactly("2226");
        assertThat(posted(unknown, "PHU")).containsExactly(imported);
        assertSelected(unknown, "PHU", imported, imported);
        assertThat(unknown.select("select[name=PHU] .fake-injected")).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldOfferOnlyTheActiveHealthUnits_whenNoneIsStored(String stored) throws Exception {
        FormElement form = healthUnitForm("false", stored, healthUnits(false));

        assertThat(posted(form, "PHU")).containsExactly("");
        assertThat(form.select("select[name=PHU] option").eachAttr("value")).containsExactly("", "2236");
    }

    /** The two lists the page writes out are repeated in DemographicEditHelper; an option missing there shows twice. */
    @Test
    void shouldKnowEveryOption_ofTheTitleAndHealthCardTypeLists() throws Exception {
        FormElement form = editForm(patient -> { });

        assertThat(form.select("select[name=title] option").eachAttr("value")).hasSizeGreaterThan(20)
                .allSatisfy(title -> assertThat(DemographicEditHelper.unlistedTitle(title)).isNull());
        assertThat(form.select("select[name=hc_type] option").eachAttr("value")).filteredOn(type -> !type.isEmpty())
                .containsExactlyInAnyOrderElementsOf(DemographicEditHelper.healthCardTypes(ProvinceNames.getInstance()));
    }

    /** Ontario billing reads an empty type as an Ontario card and "Other" as another province. */
    @ParameterizedTest
    @NullAndEmptySource
    void shouldPostNoHealthCardType_whenNoneIsStored(String stored) throws Exception {
        FormElement form = editForm(patient -> patient.setHcType(stored));

        assertThat(posted(form, "hc_type")).containsExactly("");
        assertSelected(form, "hc_type", "", "-Not Set-");
        assertSelected(editForm(patient -> patient.setHcType("OT")), "hc_type", "OT", "Other");
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldPostNoOfficialLanguage_whenNoneIsStored(String stored) throws Exception {
        FormElement form = editForm(patient -> patient.setOfficialLanguage(stored));

        assertThat(posted(form, "official_lang")).containsExactly("");
        assertSelected(form, "official_lang", "", "-Not Set-");
    }

    /** The last one was stored while the list itself was read in the wrong character set. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"French (Canada) | French (Canada)", "french | french", "Cree | Cree",
            "Bokm\u00e5l, Norwegian | Bokm\u00e5l, Norwegian", "Bokm\u00c3\u00a5l, Norwegian | Bokm\u00e5l, Norwegian"})
    void shouldPostTheSpokenLanguageBack_whetherTheListOffersItOrNot(String stored, String expected) throws Exception {
        FormElement form = editForm(patient -> patient.setSpokenLanguage(stored));

        assertThat(posted(form, "spoken_lang")).containsExactly(expected);
        assertSelected(form, "spoken_lang", expected, expected);
        assertThat(form.select("select[name=spoken_lang] option").eachAttr("value"))
                .contains("").doesNotContain("Bokm\u00c3\u00a5l, Norwegian").doesNotHaveDuplicates();
    }

    @Test
    void shouldReopenAConfiguredCustomSelect_onTheSavedOption() throws Exception {
        Element form = openMasterRecord().getElementById("updatedelete");

        // The saved "Mail & Email" is selected, and the template's own default after it ("Text") is not.
        Element preference = form.selectFirst("select[name=FAKE_Contact_Preference]");
        assertThat(preference.select("option[selected]").eachAttr("value")).containsExactly("Mail & Email");
        assertThat(customSelectCellName(preference)).isEqualTo("FAKE_Contact_Preference");
        assertInputValue(form, "FAKE_Contact_PreferenceOrig", "Mail & Email");
        // A multiple select this patient cleared reopens with nothing selected, not its template default.
        Element sites = form.selectFirst("select[name=FAKE_Research_Sites]");
        assertThat(sites.select("option")).hasSize(2);
        assertThat(sites.select("option[selected]")).isEmpty();
        assertInputValue(form, "FAKE_Research_SitesOrig", "");
    }

    @Test
    void shouldOmitTheBannerAndKeepTheEditor_whenTheSavedAlertIsBlank() throws Exception {
        Document html = server.request(PAGE).parameter("demographic_no", PATIENT)
                .render(request -> {
                    prepareMasterRecord(request);
                    request.setAttribute("alert", "  \n  ");
                }).assertOk().document();

        assertThat(html.select("#alert, .record-alert-row, [data-sections=alert]")).isEmpty();
        assertThat(html.select("textarea[name=alert]")).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            en    | Consented: 2026-12-01                    | Opted Out: 2026-12-02
            fr    | Consentement donn\u00e9 : 2026-12-01      | Consentement refus\u00e9 : 2026-12-02
            pl    | Zgoda udzielona: 2026-12-01              | Odmowa zgody: 2026-12-02
            pt-BR | Consentimento concedido: 2026-12-01      | Consentimento recusado: 2026-12-02
            """)
    void shouldShowTheConsentStatusInTheUsersLanguage_inTheReadViewAndTheEditForm(
            String language, String consented, String optedOut) throws Exception {
        Document html = server.request(PAGE).parameter("demographic_no", PATIENT)
                .header("Accept-Language", language).render(request -> {
                    prepareMasterRecord(request);
                    List<Consent> consents = List.of(consent(1, false), consent(2, true));
                    request.setAttribute("patientConsents", consents);
                    request.setAttribute("consentTypes", consents.stream().map(Consent::getConsentType).toList());
                }).assertOk().document();

        // The space before a French colon does not break; jsoup's text() gives it as a plain space.
        assertThat(html.getElementById("viewDemographics2").select("span.info[style]").eachText())
                .containsExactly(consented, optedOut);
        assertThat(html.select("#consentDate_fake_type_1, #consentDate_fake_type_2").eachText())
                .containsExactly(consented, optedOut);
    }

    /** Nothing saves an admission from this page, so it offers no program to choose. */
    @Test
    void shouldOfferNoProgramAdmission_whenTheClinicTurnsTheSectionOn() throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        try {
            properties.setProperty("DEMOGRAPHIC_PROGRAM_ADMISSIONS", "true");
            Document html = openMasterRecord();

            assertThat(html.getElementById("updatedelete").select("[name=sp], [name=rps]")).isEmpty();
            // The admissions of the past stay readable.
            assertThat(html.getElementById("programs")).isNotNull();
        } finally {
            properties.remove("DEMOGRAPHIC_PROGRAM_ADMISSIONS");
        }
    }

    @Test
    void shouldShowStoredValuesAsLiteralText_inTheReadView() throws Exception {
        Document html = openMasterRecord();
        Element view = html.getElementById("viewDemographics2");

        assertThat(infoTexts(view.getElementById("contactInformation")))
                .contains(PHONE + " " + HOME_EXT, PHONE2 + " " + WORK_EXT + " Preferred", CELL, POSTAL, RESIDENTIAL_POSTAL);
        assertThat(view.getElementById("healthInsurance").text()).contains(HIN, VER);
        // A roster code the bundle does not know shows as the stored code.
        assertThat(infoTexts(view.getElementById("clinicStatus")))
                .contains(ROSTER_STATUS, PATIENT_STATUS, CHART_NO, CYTOLOGY);
        assertThat(html.select(".MainTableTopRow + .record-alert-row > td[colspan=2] > #alert")).hasSize(1);
        Element alert = html.getElementById("alert");
        assertThat(alert.attr("aria-labelledby")).isEqualTo(alert.selectFirst("h2").id());
        assertThat(alert.selectFirst("p").text()).isEqualTo(ALERT);
        assertThat(alert.select("p *")).isEmpty();
        assertThat(html.select("#alert")).hasSize(1);
        assertThat(view.getElementById("notes").text()).contains(NOTES);
        assertThat(view.text()).contains(MRP_DISPLAY);
        Element contact = view.getElementById("otherContacts2").selectFirst("li");
        assertThat(contact.selectFirst("span.label").text()).isEqualTo(CONTACT_ROLE + ":");
        assertThat(contact.selectFirst("span.info").text()).startsWith(CONTACT_LAST + ",Sam");
        assertThat(view.getElementById("special").select("li strong").stream().map(Element::text).toList())
                .containsExactly("Mail & Email", "", LANGUAGE_NOTE);
        assertThat(view.select(".fake-injected")).isEmpty();
        assertThat(view.text()).doesNotContainPattern("\\bnull\\b");
        assertThat(view.text()).doesNotContain("???");
    }

    /** A FAKE value with a double quote, markup that would become an element, and a literal entity. */
    private static String hostile(String field) {
        return "FAKE-" + field + " \"q\" <i class=fake-injected>&amp;</i>";
    }

    private static Map<String, String> pinnedProperties() {
        Map<String, String> pinned = new LinkedHashMap<>();
        pinned.put("demographicExt", "FAKE Contact Preference|FAKE Research Sites|FAKE Language Note");
        pinned.put("demographicExtForm", "<select name=\"FAKE_Contact_Preference\"><option value=\"Phone\">Phone</option>"
                + "<option value=\"Mail &amp; Email\">Mail &amp; Email</option>"
                + "<option value=\"Text\" selected>Text</option></select>"
                + "|<select multiple name=\"FAKE_Research_Sites\"><option value=\"A\">Site A</option>"
                + "<option value=\"B\" selected>Site B</option></select>"
                + "|<input type=\"text\" name=\"FAKE_Language_Note\" value=\"\"/>");
        pinned.put("NEW_CONTACTS_UI", "true");
        pinned.put("DEMOGRAPHIC_PATIENT_CLINIC_STATUS", "true");
        pinned.put("DEMOGRAPHIC_PATIENT_ROSTERING", "true");
        pinned.put("workflow_enhance", "true");
        pinned.put("privateConsentEnabled", "true");
        pinned.put("isMRefDocSelectList", "false");
        pinned.put("meditech_id", "false");
        return pinned;
    }

    @Test
    void shouldCarryVisitToChart_whenMasterRecordOpenedFromSchedule() throws Exception {
        var html = server.request(PAGE).parameter("demographic_no", PATIENT)
                .render(request -> {
                    prepareMasterRecord(request);
                    request.setAttribute("appointment", "501");
                    assembleViewModels(request);
                }).assertOk().document();

        assertThat(html.expectFirst("a[data-popup=chart]").attr("href"))
                .contains("/encounter/IncomingEncounter", "&appointmentNo=501&", "&demographicNo=" + PATIENT + "&");
    }

    @Test
    void shouldRenderEncodedPatientContextAndToolbar_whenOpeningTheMasterRecord() throws Exception {
        var html = openMasterRecord();
        var banner = html.selectFirst(".TopStatusBar");
        assertThat(banner).isNotNull();
        assertThat(banner.text()).contains(HIN, VER, "1980-02-03", "2026-12-01").doesNotContain("???");
        assertThat(banner.select(".fake-injected")).isEmpty();
        assertThat(html.select("script[defer][src$=/js/demographic/master-record.js]")).hasSize(1);
        assertThat(html.select("link[href=\"" + JspRenderServer.CONTEXT_PATH
                + "/demographic/demographiceditdemographic.css?v=" + BuildInfo.assetVersion() + "\"]")).hasSize(1);
        assertThat(html.select("#swipeButton, #swipeButtonBottom, #updateButton input[type=submit]")).hasSize(3);
        assertThat(html.select(".demo-toolbar button[type=button]"))
                .extracting(Element::id).containsExactly("masterRecordSearch", "toggleEmptyFields", "editBtn", "closeBtn");
    }

    @Test
    void shouldOfferOnlyReadActionsOnAMergedSource_evenWithWritePrivilegeAndSwipeEnabled() throws Exception {
        var source = new DemographicMerged();
        source.setDemographicNo(Integer.valueOf(PATIENT));
        source.setMergedTo(1000);
        var merged = mock(DemographicMergedDao.class);
        when(merged.findCurrentByDemographicNo(1001)).thenReturn(List.of(source));
        when(merged.findCurrentByMergedTo(1000)).thenReturn(List.of(source));
        var access = mock(SecurityInfoManager.class);
        when(access.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("1000"))).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(any(), eq(1000))).thenReturn(true);
        var sourcePages = new MasterRecordViewModelAssembler(new DemographicMergeResolver(merged), access,
                mock(AppointmentManager.class), mock(ProgramManager2.class), mock(UserPropertyDAO.class),
                mock(CdsExportViewModelAssembler.class));
        Document html = server.request(PAGE)
                .parameter("demographic_no", PATIENT)
                .render(request -> prepareMasterRecord(request, sourcePages))
                .assertOk()
                .document();

        assertThat(html.select(".demo-toolbar-id a").eachText()).containsExactly("#1000");
        assertThat(html.select(".demo-toolbar-id").text()).contains("#1001");
        assertThat(html.select("#editBtn, #closeBtn, #swipeButton, #swipeButtonBottom, #updateButton input")).isEmpty();
        assertThat(html.select("#masterRecordSearch, #toggleEmptyFields")).hasSize(2);
    }

    @Test
    void shouldNameThePatientsProviders_whenTheyAreNotInTheSessionList() throws Exception {
        Document html = openMasterRecord();
        String nurse = NURSE_LAST + ", FAKE";
        String midwife = MIDWIFE_LAST + ", FAKE (Inactive)";

        assertThat(infoTexts(html.getElementById("patientClinicStatus")))
                .startsWith(MRP_DISPLAY, nurse, midwife, MRP_DISPLAY);
        // The workflow section names them again: the doctor, then resident, midwife and nurse.
        assertThat(html.select("#viewDemographics2 li:contains(Alt. Provider) > b").eachText())
                .containsExactly(MRP_DISPLAY, midwife, nurse);
        assertThat(html.select(".fake-injected")).isEmpty();
    }

    @Test
    void shouldUseTheSameProgramConsentDecision_inTheSummaryAndEditor() throws Exception {
        Document excluded = openMasterRecord();
        assertThat(excluded.select("#privacyConsent, #informedConsent, [name=usSignedOrig]")).isEmpty();
        var programs = mock(ProgramManager2.class);
        var current = new ProgramProvider();
        current.setProgramId(42L);
        when(programs.getCurrentProgramInDomain(any(), eq(PROVIDER))).thenReturn(current);
        var eligible = new MasterRecordViewModelAssembler(new DemographicMergeResolver(mock(DemographicMergedDao.class)),
                mock(SecurityInfoManager.class), mock(AppointmentManager.class), programs, mock(UserPropertyDAO.class),
                mock(CdsExportViewModelAssembler.class));
        Document included = server.request(PAGE).parameter("demographic_no", PATIENT)
                .render(request -> prepareMasterRecord(request, eligible)).assertOk().document();
        assertThat(included.select("#consent li")).hasSize(excluded.select("#consent li").size() + 3);
        assertThat(included.select("#privacyConsent, #informedConsent, [name=usSignedOrig]")).hasSize(3);
        assertThat(included.select("label[for=usSignedYes], label[for=usSignedNo]")).hasSize(2);
    }

    @Test
    void shouldCarryTheOfferedVisitIntoTheAppointmentForm_whenTheProviderHasOpenSlots() throws Exception {
        var links = openMasterRecord().select("dialog[id^=menu_doctor_] a[data-popup-url]");
        assertThat(links).hasSize(5);
        for (Element link : links) {
            assertThat(link.text()).isEqualTo("09:00");
            assertThat(link.attr("data-popup-url"))
                    .startsWith(JspRenderServer.CONTEXT_PATH + "/appointment/addappointment?demographic_no=" + PATIENT + "&")
                    .contains("&provider_no=" + PROVIDER + "&", "&start_time=09:00&end_time=09:14&duration=15&search=true");
        }
    }

    @Test
    void shouldLeaveOutThePatientSearchAndItsButton_whenTheUserMayNotSearch() throws Exception {
        assertThat(openMasterRecord().select("#stand-in-patient-search, #masterRecordSearch")).hasSize(2);

        // The search refuses a user without the right with an error page, which would show inside this one.
        Document page = server.request(PAGE).parameter("demographic_no", PATIENT)
                .render(request -> {
                    prepareMasterRecord(request);
                    request.getSession().setAttribute("userrole", "receptionist");
                    assembleViewModels(request);
                }).assertOk().document();
        assertThat(page.select("#stand-in-patient-search, #searchTable, #masterRecordSearch")).isEmpty();
        assertThat(page.select("#updatedelete, #editBtn, #toggleEmptyFields")).hasSize(3);
    }

    /** Both roles hold every right, except that a receptionist may not search patients, as the seed has it. */
    private static SecObjPrivilegeDao rights() {
        SecObjPrivilegeDao doctor = JspRenderServer.privilegeDaoGranting("doctor", "x");
        SecObjPrivilegeDao receptionist = JspRenderServer.privilegeDaoGranting("receptionist", "x");
        SecObjPrivilegeDao rights = mock(SecObjPrivilegeDao.class);
        when(rights.findByObjectNames(any())).thenAnswer(call -> {
            Collection<String> names = call.getArgument(0);
            List<SecObjPrivilege> rows = new ArrayList<>(doctor.findByObjectNames(names));
            if (!names.contains("_search")) rows.addAll(receptionist.findByObjectNames(names));
            return rows;
        });
        return rights;
    }

    private static SecurityInfoManager holdingBothRoles(SecurityInfoManager access) {
        List<Secuserrole> held = Stream.of("doctor", "receptionist").map(role -> {
            Secuserrole assignment = new Secuserrole();
            assignment.setRoleName(role);
            return assignment;
        }).toList();
        when(access.getRoles(any())).thenReturn(held);
        return access;
    }

    /** The Update Record form for the FAKE patient after {@code change} was made to the stored row. */
    private static FormElement editForm(Consumer<Demographic> change) throws Exception {
        Document html = server.request(PAGE).parameter("demographic_no", PATIENT).render(request -> {
            prepareMasterRecord(request);
            Demographic patient = (Demographic) request.getAttribute("demographic");
            change.accept(patient);
            // As DemographicEditController resolves the country on offer.
            request.setAttribute("selectedCountry", COUNTRIES.stream()
                    .filter(country -> country.countryId().equals(patient.getCountryOfOrigin())).findFirst().orElse(null));
            assembleViewModels(request);
        }).assertOk().document();
        return (FormElement) html.getElementById("updatedelete");
    }

    /** The Update Record form with phu.hide set to {@code hide}, for a patient with this stored health unit. */
    private static FormElement healthUnitForm(String hide, String stored, LookupList units) throws Exception {
        CarlosProperties properties = CarlosProperties.getInstance();
        Object before = properties.get("phu.hide");
        try {
            properties.setProperty("phu.hide", hide);
            Document html = server.request(PAGE).parameter("demographic_no", PATIENT).render(request -> {
                prepareMasterRecord(request);
                Map<String, String> values = extensions();
                values.put("PHU", stored);
                request.setAttribute("demoExt", values);
                request.setAttribute("phuLookupList", units);
                assembleViewModels(request);
            }).assertOk().document();
            return (FormElement) html.getElementById("updatedelete");
        } finally {
            if (before == null) {
                properties.remove("phu.hide");
            } else {
                properties.put("phu.hide", before);
            }
        }
    }

    /** A list of two units; the first, 2226, may be switched off. */
    private static LookupList healthUnits(boolean firstIsActive) {
        LookupList list = new LookupList();
        list.setItems(List.of(healthUnit("2226", firstIsActive), healthUnit("2236", true)));
        return list;
    }

    private static LookupListItem healthUnit(String value, boolean active) {
        LookupListItem item = new LookupListItem();
        item.setValue(value);
        item.setLabel("FAKE Unit " + value);
        item.setActive(active);
        return item;
    }

    /** What a browser posts for a control when the form is sent as it was opened. */
    private static List<String> posted(FormElement form, String name) {
        return form.formData().stream().filter(field -> field.key().equals(name))
                .map(org.jsoup.Connection.KeyVal::value).toList();
    }

    private static Document openMasterRecord() throws Exception {
        return server.request(PAGE)
                .parameter("demographic_no", PATIENT)
                .render(MasterRecordEditPageJspIntegrationTest::prepareMasterRecord)
                .assertOk()
                .document();
    }

    /** The session a doctor's login leaves, and the request DemographicEditController builds for this patient. */
    private static void prepareMasterRecord(HttpServletRequest request) {
        prepareMasterRecord(request, pages);
    }

    private static void prepareMasterRecord(HttpServletRequest request, MasterRecordViewModelAssembler assembler) {
        HttpSession session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", PROVIDER);
        session.setAttribute("userfirstname", "FAKE");
        session.setAttribute("userlastname", "Doctor");
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider(PROVIDER, MRP_LAST));
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        // The schedule fills this once, with the providers active at login. It holds nobody named here:
        // the MRP and the midwife have left, and the nurse joined later.
        Properties providerNames = new Properties();
        providerNames.setProperty("999001", "FAKE-Somebody, Else");
        session.setAttribute("providerBean", providerNames);

        Demographic patient = patient();
        Map<String, String> extensions = extensions();
        DemographicCust cust = new DemographicCust();
        cust.setId(Integer.valueOf(PATIENT));
        cust.setAlert(ALERT);
        cust.setNotes("<unotes>" + NOTES + "</unotes>");
        cust.setNurse(NURSE);
        cust.setMidwife(MIDWIFE);
        cust.setResident(PROVIDER);

        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getRosterStatuses()).thenReturn(List.of(ROSTER_STATUS));
        when(demographics.search_ptstatus()).thenReturn(List.of(PATIENT_STATUS));
        WaitingListDao waitingLists = mock(WaitingListDao.class);
        when(waitingLists.search_wlstatus(any(Integer.class))).thenReturn(List.of());

        request.setAttribute("demographic_no", PATIENT);
        request.setAttribute("demographic", patient);
        request.setAttribute("masterRecord", assembler.assemble(login, patient, request.getLocale(),
                String.join("-", patient.getYearOfBirth(), patient.getMonthOfBirth(), patient.getDateOfBirth()), true, "42"));
        request.setAttribute("demoExt", extensions);
        request.setAttribute("demographicCust", cust);
        request.setAttribute("demographicCustDao", mock(DemographicCustDao.class));
        request.setAttribute("demographicEditVersion", DemographicEditVersion.of(patient, extensions, cust));
        request.setAttribute("archives", List.of());
        request.setAttribute("extArchives", List.of());
        request.setAttribute("serviceAdmissions", List.of());
        request.setAttribute("providers", List.of(provider(PROVIDER, MRP_LAST)));
        List<Provider> doctors = List.of(provider(PROVIDER, MRP_LAST));
        List<Provider> nurses = List.of(provider(NURSE, NURSE_LAST));
        List<Provider> midwifes = List.of(provider(MIDWIFE, MIDWIFE_LAST));
        request.setAttribute("doctors", doctors);
        request.setAttribute("nurses", nurses);
        request.setAttribute("midwifes", midwifes);
        // The five care-team lists, built as DemographicEditController builds them (#7003). Every
        // provider assigned here is in its list, so the record lookup is never consulted.
        request.setAttribute("mrpOptions", CareTeamProviderOptions.of(doctors, patient.getProviderNo(), no -> null));
        request.setAttribute("nurseOptions", CareTeamProviderOptions.of(nurses, cust.getNurse(), no -> null));
        request.setAttribute("midwifeOptions", CareTeamProviderOptions.of(midwifes, cust.getMidwife(), no -> null));
        request.setAttribute("residentOptions", CareTeamProviderOptions.of(doctors, cust.getResident(), no -> null));
        request.setAttribute("enrolledToOptions",
                CareTeamProviderOptions.of(doctors, patient.getRosterEnrolledTo(), no -> null));
        request.setAttribute("countryList", COUNTRIES);
        request.setAttribute("hasImportExtra", Boolean.FALSE);
        request.setAttribute("usSigned", "");
        request.setAttribute("privacyConsent", "");
        request.setAttribute("informedConsent", "");
        request.setAttribute("privateConsentEnabled", Boolean.TRUE);
        request.setAttribute("pNames", ProvinceNames.getInstance());
        request.setAttribute("dateString", "2026-11-26");
        request.setAttribute("noteReason", "FAKE note reason");
        request.setAttribute("currentProgram", "");
        request.setAttribute("isMobileOptimized", Boolean.FALSE);
        request.setAttribute("prov", "ON");
        request.setAttribute("curProvider_no", PROVIDER);
        request.setAttribute("userfirstname", "FAKE");
        request.setAttribute("userlastname", "Doctor");
        request.setAttribute("oscarProps", CarlosProperties.getInstance());
        request.setAttribute("lookupListManager", mock(LookupListManager.class));
        request.setAttribute("consentTypes", List.of());
        request.setAttribute("patientConsents", List.of());
        // DemographicEditController derives the referral doctor from family_doctor and the rest from demographiccust.
        request.setAttribute("rd", REFERRAL_NAME);
        request.setAttribute("rdohip", REFERRAL_NO);
        request.setAttribute("family_doc", "");
        request.setAttribute("resident", cust.getResident());
        request.setAttribute("nurse", cust.getNurse());
        request.setAttribute("alert", cust.getAlert());
        request.setAttribute("notes", DemographicCust.patientNotesText(cust.getNotes()));
        request.setAttribute("midwife", cust.getMidwife());
        request.setAttribute("birthYear", patient.getYearOfBirth());
        request.setAttribute("birthMonth", patient.getMonthOfBirth());
        request.setAttribute("birthDate", patient.getDateOfBirth());
        request.setAttribute("scheduleTemplateCodeDao", templateCodes);
        request.setAttribute("waitingListDao", waitingLists);
        request.setAttribute("waitingListNameDao", mock(WaitingListNameDao.class));
        request.setAttribute("waitingListLinkVisible", Boolean.FALSE);
        request.setAttribute("selectableWaitingLists", List.of());
        request.setAttribute("userPropertyDAO", mock(UserPropertyDAO.class));
        request.setAttribute("demographicDao", demographics);
        request.setAttribute("demographicExtDao", mock(DemographicExtDao.class));
        request.setAttribute("demographicArchiveDao", mock(DemographicArchiveDao.class));
        request.setAttribute("demographicExtArchiveDao", mock(DemographicExtArchiveDao.class));
        request.setAttribute("demographicManager", mock(DemographicManager.class));
        request.setAttribute("programManager", mock(ProgramManager.class));
        request.setAttribute("programDao", mock(ProgramDao.class));
        request.setAttribute("admissionManager", mock(AdmissionManager.class));
        request.setAttribute("ccDAO", mock(CountryCodeDao.class));
        request.setAttribute("providerDao", mock(ProviderDao.class));
        assembleViewModels(request);
    }

    @SuppressWarnings("unchecked")
    private static void assembleViewModels(HttpServletRequest request) {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request.getSession());
        Demographic patient = (Demographic) request.getAttribute("demographic");
        Map<String, String> extensions = (Map<String, String>) request.getAttribute("demoExt");
        List<Admission> serviceAdmissions = (List<Admission>) request.getAttribute("serviceAdmissions");
        MasterRecordCountries.Option selectedCountry =
                request.getAttribute("selectedCountry") instanceof MasterRecordCountries.Option opt ? opt : null;
        String number = (String) request.getAttribute("demographic_no");
        String birthYear = (String) request.getAttribute("birthYear");
        String birthMonth = (String) request.getAttribute("birthMonth");
        String birthDate = (String) request.getAttribute("birthDate");
        String dateString = (String) request.getAttribute("dateString");
        String userFirstName = StringUtils.defaultString((String) request.getAttribute("userfirstname"));
        String userLastName = StringUtils.defaultString((String) request.getAttribute("userlastname"));
        String rd = (String) request.getAttribute("rd");
        String rdohip = (String) request.getAttribute("rdohip");
        String resident = (String) request.getAttribute("resident");
        String nurse = (String) request.getAttribute("nurse");
        String midwife = (String) request.getAttribute("midwife");
        String alert = (String) request.getAttribute("alert");
        String notes = (String) request.getAttribute("notes");
        String privacyConsent = (String) request.getAttribute("privacyConsent");
        String informedConsent = (String) request.getAttribute("informedConsent");
        String usSigned = (String) request.getAttribute("usSigned");
        boolean privateConsentEnabled = Boolean.TRUE.equals(request.getAttribute("privateConsentEnabled"));
        String phuName = (String) request.getAttribute("phuName");
        String fnCommunity = (String) request.getAttribute("fncommunity");
        DemographicDao demographics = (DemographicDao) request.getAttribute("demographicDao");
        WaitingListDao waitingLists = (WaitingListDao) request.getAttribute("waitingListDao");
        LookupList phuLookupList = (LookupList) request.getAttribute("phuLookupList");
        List<WaitingListName> selectableWaitingLists =
                (List<WaitingListName>) request.getAttribute("selectableWaitingLists");

        request.setAttribute("readView", readViewAssembler.assemble(new MasterRecordReadViewModelAssembler.Context(
                login,
                request.getLocale(),
                request.getContextPath(),
                number,
                patient,
                extensions,
                serviceAdmissions,
                selectedCountry == null ? "" : selectedCountry.countryName(),
                birthYear,
                birthMonth,
                birthDate,
                dateString,
                userFirstName,
                userLastName,
                rd,
                rdohip,
                resident,
                nurse,
                midwife,
                notes,
                privacyConsent,
                informedConsent,
                usSigned,
                privateConsentEnabled,
                phuName,
                fnCommunity)));

        SecObjPrivilegeDao roleRights = rights();
        String role = String.valueOf(request.getSession().getAttribute("userrole"));
        SecurityInfoManager editAccess = mock(SecurityInfoManager.class);
        when(editAccess.hasPrivilege(any(), any(), any(), isNull())).thenAnswer(call -> {
            String objectName = call.getArgument(1);
            return roleRights.findByObjectNames(List.of(objectName)).stream()
                    .anyMatch(grant -> role.equals(grant.getId().getRoleUserGroup()));
        });
        DemographicEditPageViewModelAssembler editPageAssembler = new DemographicEditPageViewModelAssembler(
                editAccess, demographics, mock(ProfessionalSpecialistDao.class), waitingLists);
        request.setAttribute("editPage", editPageAssembler.assemble(
                request.getContextPath(),
                request.getLocale(),
                login,
                CarlosProperties.getInstance(),
                patient,
                extensions,
                birthYear,
                birthMonth,
                birthDate,
                rd,
                rdohip,
                alert,
                notes,
                usSigned,
                privacyConsent,
                informedConsent,
                phuLookupList,
                selectableWaitingLists,
                (String) request.getAttribute("prov"),
                (String) request.getAttribute("curProvider_no"),
                request.getAttribute("userfirstname"),
                request.getAttribute("userlastname"),
                (String) request.getAttribute("apptProvider"),
                (String) request.getAttribute("appointment"),
                dateString,
                (String) request.getAttribute("noteReason"),
                Boolean.TRUE.equals(request.getAttribute("isMobileOptimized"))));
    }

    /** An answer to a FAKE consent type: agreed on 1 December, or refused on 2 December. */
    private static Consent consent(int type, boolean optedOut) {
        ConsentType consentType = new ConsentType();
        consentType.setId(type);
        consentType.setType("fake_type_" + type);
        consentType.setName("FAKE consent " + type);
        consentType.setDescription("FAKE description");
        consentType.setActive(true);
        Consent consent = new Consent();
        consent.setConsentType(consentType);
        consent.setOptout(optedOut);
        consent.setConsentDate(java.sql.Date.valueOf("2026-12-01"));
        consent.setOptoutDate(java.sql.Date.valueOf("2026-12-02"));
        return consent;
    }

    /** The provider records: a nurse who works here, and an MRP and a midwife who have left. */
    private static ProviderDao recordedProviders() {
        Provider mrp = provider(PROVIDER, MRP_LAST);
        mrp.setStatus("0");
        Provider nurse = provider(NURSE, NURSE_LAST);
        nurse.setStatus("1");
        Provider midwife = provider(MIDWIFE, MIDWIFE_LAST);
        midwife.setStatus("0");
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProvider(PROVIDER)).thenReturn(mrp);
        when(providers.getProvider(NURSE)).thenReturn(nurse);
        when(providers.getProvider(MIDWIFE)).thenReturn(midwife);
        return providers;
    }

    /** A clinic with one service program, which PROVIDER may use. */
    private static ProgramManager servicePrograms() {
        Program program = new Program();
        program.setId(5);
        program.setName("FAKE Program");
        program.setProgramStatus("active");
        ProgramManager programs = mock(ProgramManager.class);
        when(programs.getServicePrograms()).thenReturn(List.of(program));
        when(programs.getProgramDomain(PROVIDER)).thenReturn(List.of(program));
        return programs;
    }

    private static Demographic patient() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(Integer.valueOf(PATIENT));
        patient.setLastName("FAKE-MasterRecord");
        patient.setFirstName("Pat");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("03");
        patient.setProvince("ON");
        patient.setHcType("ON");
        patient.setProviderNo(PROVIDER);
        patient.setPostal(POSTAL);
        patient.setResidentialPostal(RESIDENTIAL_POSTAL);
        patient.setPhone(PHONE);
        patient.setPhone2(PHONE2);
        patient.setHin(HIN);
        patient.setVer(VER);
        patient.setSin(SIN);
        patient.setChartNo(CHART_NO);
        patient.setRosterStatus(ROSTER_STATUS);
        patient.setPatientStatus(PATIENT_STATUS);
        return patient;
    }

    /** The patient's demographicExt rows, as DemographicExtDao.getAllValuesForDemo returns them. */
    private static Map<String, String> extensions() {
        Map<String, String> extensions = new LinkedHashMap<>();
        extensions.put("hPhoneExt", HOME_EXT);
        extensions.put("wPhoneExt", WORK_EXT);
        extensions.put("demo_cell", CELL);
        extensions.put("phone_preference", "work");
        extensions.put("cytolNum", CYTOLOGY);
        extensions.put("paper_chart_archived", "YES");
        extensions.put("paper_chart_archived_date", ARCHIVED_DATE);
        extensions.put("paper_chart_archived_program", ARCHIVED_PROGRAM);
        extensions.put("FAKE_Contact_Preference", "Mail & Email");
        extensions.put("FAKE_Research_Sites", "");
        extensions.put("FAKE_Language_Note", LANGUAGE_NOTE);
        return extensions;
    }

    /** An external personal contact; ContactDirectoryService takes its name from ContactDao. */
    private static DemographicContact contact() {
        DemographicContact contact = new DemographicContact();
        contact.setDemographicNo(Integer.parseInt(PATIENT));
        contact.setContactId(String.valueOf(CONTACT_ID));
        contact.setType(DemographicContact.TYPE_CONTACT);
        contact.setCategory(DemographicContact.CATEGORY_PERSONAL);
        contact.setRole(CONTACT_ROLE);
        return contact;
    }

    private static Provider provider(String providerNo, String lastName) {
        Provider provider = new Provider(providerNo);
        provider.setLastName(lastName);
        provider.setFirstName("FAKE");
        provider.setProviderType("doctor");
        return provider;
    }

    private static List<String> infoTexts(Element section) {
        return section.select("span.info").stream().map(Element::text).toList();
    }

    /** The data-custom-select-name of the cell custom-selects.js finds from this select, or null without one. */
    private static String customSelectCellName(Element select) {
        Element cell = select.closest("[data-custom-select-name]");
        return cell == null ? null : cell.attr("data-custom-select-name");
    }

    /** Asserts the one input of that name holds the value whole and its cell holds no element from the value. */
    private static void assertInputValue(Element form, String name, String expected) {
        Elements inputs = form.select("input[name=" + name + "]");
        assertThat(inputs).as(name).hasSize(1);
        assertThat(inputs.first().val()).as(name).isEqualTo(expected);
        assertThat(inputs.first().parent().select(".fake-injected")).as(name).isEmpty();
    }

    /**
     * Asserts the one selected option's submitted value (its value attribute or, without one, its
     * text, as a browser submits it) and its text.
     */
    private static void assertSelected(Element form, String select, String value, String text) {
        Elements selected = form.select("select[name=" + select + "] option[selected]");
        assertThat(selected).as(select).hasSize(1);
        Element option = selected.first();
        assertThat(option.hasAttr("value") ? option.attr("value") : option.text()).as(select).isEqualTo(value);
        assertThat(option.text()).as(select).isEqualTo(text);
    }
}
