/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * What stands in the record after the original British Columbia pages were saved more than once: the requests go through the save
 * action and the record classes into the shipped tables.
 */
@DisplayName("Saves of the original British Columbia forms")
@Tag("integration")
@Tag("form")
class OriginalBcFormSaveIntegrationTest {
    private static final int PATIENT = 101;
    private static final List<String> QUESTIONS = IntStream.rangeClosed(1, 10).mapToObj(number -> "ar2_EPDS" + number).toList();
    private static final Map<String, String> SCALE_NOT_TOUCHED = Map.of("ar2_EPDSscore", "", "ar2_tweakT", "");

    private final List<AutoCloseable> mocks = new ArrayList<>();
    private MockedStatic<SpringUtils> beans;
    private BcFormTables database;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() throws Exception {
        database = new BcFormTables("formBCAR", "formBCAR2007", "formBCAR2012", "formBCNewBorn", "formBCNewBorn2008");
        beans = opened(mockStatic(SpringUtils.class));
        bean(DataSource.class, database.source);
        bean(OriginalFormTable.class, mock(OriginalFormTable.class));
        bean(DemographicExtDao.class, mock(DemographicExtDao.class));
        var demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), anyInt())).thenReturn(patient());
        bean(DemographicManager.class, demographics);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        bean(SecurityInfoManager.class, security);
        var settings = mock(CarlosProperties.class);
        when(settings.getProperty("db_type", "")).thenReturn("mysql");
        when(settings.getProperty("save_as_xml", "false")).thenReturn("false");
        opened(mockStatic(CarlosProperties.class)).when(CarlosProperties::getInstance).thenReturn(settings);
        opened(mockStatic(LogAction.class));
        // MySQL numbers a row inserted with ID = 0 via AUTO_INCREMENT; H2 keeps 0, so wrap saveFormRecord to assign the next ID.
        var realFactory = new FrmRecordFactory();
        opened(mockConstruction(FrmRecordFactory.class, (mockFactory, context) ->
                when(mockFactory.factory(any())).thenAnswer(call -> {
                    String formClass = call.getArgument(0);
                    FrmRecord real = realFactory.factory(formClass);
                    FrmRecord wrapped = spy(real);
                    doAnswer(saveCall -> {
                        Properties answers = saveCall.getArgument(1);
                        real.saveFormRecord(answers);
                        String table = "form" + formClass;
                        int number = database.jdbc.queryForObject("SELECT MAX(ID) FROM " + table, Integer.class);
                        return database.jdbc.update("UPDATE " + table + " SET ID = ? WHERE ID = 0", number + 1) + number;
                    }).when(wrapped).saveFormRecord(any(), any());
                    return wrapped;
                })));
    }

    @AfterEach
    void close() throws Exception {
        Collections.reverse(mocks);
        for (AutoCloseable mock : mocks) mock.close();
        if (database != null) database.close();
    }

    private <T extends AutoCloseable> T opened(T mock) {
        mocks.add(mock);
        return mock;
    }

    private <T> void bean(Class<T> type, T value) {
        beans.when(() -> SpringUtils.getBean(type)).thenReturn(value);
    }

    private static Demographic patient() {
        var patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-ANTENATAL");
        patient.setFirstName("FAKE");
        patient.setYearOfBirth("1990");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("12");
        return patient;
    }

    /** @return the address that comes next, otherwise the outcome of the action */
    private String send(String submit, String form, String page, int record, Map<String, String> answers) throws Exception {
        String path = "printAll".equals(submit) ? "/form/SaveFormAndPrint" : "/form/SaveForm";
        request = new MockHttpServletRequest("POST", "/carlos" + path);
        request.setContextPath("/carlos");
        request.setServletPath(path);
        request.setParameter("form_class", form);
        request.setParameter("form_link", "fake.jsp");
        request.setParameter("demographic_no", Integer.toString(PATIENT));
        request.setParameter("formId", Integer.toString(record));
        request.setParameter("c_lastVisited", page);
        // The pages of the newborn record of 2008 and the first page of the one before have no such box.
        if (!form.equals("BCNewBorn2008") && !(form.equals("BCNewBorn") && page.equals("pg1"))) request.setParameter("commonField", "ar2_");
        if ("printAll".equals(submit)) request.setParameter("submit", submit);
        answers.forEach(request::setParameter);
        var response = new MockHttpServletResponse();
        var actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        FrmController controller = newController(FrmController.class);
        String outcome = "printAll".equals(submit)
                ? controller.saveFormAndPrint(request, response)
                : controller.saveForm(request, response);
        String next = response.getRedirectedUrl() == null ? response.getForwardedUrl() : response.getRedirectedUrl();
        return next == null ? outcome : next;
    }

    /** @return the number of the new version, which the page is opened with next */
    private int save(String form, String page, int record, Map<String, String> answers) throws Exception {
        String address = send("save", form, page, record, answers);
        assertThat(address).as("the save of %s %s", form, page)
                .contains("/form/FormSaved?")
                .doesNotContain("saved=true");
        var number = Pattern.compile("[&?]formId=(\\d++)").matcher(address);
        assertThat(number.find()).as("the number of the new version in %s", address).isTrue();
        return Integer.parseInt(number.group(1));
    }

    private Map<String, Object> row(String form, int record) {
        return database.jdbc.queryForMap("SELECT * FROM form" + form + " WHERE ID = ?", record);
    }

    private boolean ticked(String form, int record, String name) {
        return database.jdbc.queryForObject("SELECT " + name + " FROM form" + form + " WHERE ID = ?", Integer.class, record) == 1;
    }

    /** The empty times of the older newborn record are a fault of their own: a strict server refuses them at the second save. */
    private static Map<String, String> with(String form, Map<String, String> answers) {
        if (!form.equals("BCNewBorn")) return answers;
        var all = new HashMap<>(answers);
        for (String time : List.of("pg1_delRomBirthTime", "pg1_routProEyeTime", "pg1_routProVitTime", "pg1_Time", "ar2_9Test1Time")) all.put(time, "10:00:00");
        return all;
    }

    @ParameterizedTest
    @CsvSource({
            "BCAR,          pg1, ar2_riskStillbirth,    ar2_riskNeonDeath",
            "BCAR,          pg2, ar2_labHivTestY,       ar2_labHivTestN",
            "BCAR,          pg3, ar2_labGBSTestY,       ar2_labGBSTestN",
            "BCAR2007,      pg1, ar2_riskRhImmuN,       ar2_riskRhImmuY",
            "BCAR2007,      pg2, ar2_labHBsAgY,         ar2_labHBsAgN",
            "BCAR2007,      pg3, ar2_topDoula,          ar2_topCall",
            "BCAR2012,      pg1, ar2_riskStillbirth,    ar2_riskNeonDeath",
            "BCAR2012,      pg2, ar2_labHBsAgR,         ar2_labHBsAgNR",
            "BCAR2012,      pg3, ar2_topSafeSleep,      ar2_topPlan",
            "BCNewBorn,     pg2, ar2_13Normal1,         ar2_NeoDeath",
            "BCNewBorn,     pg3, ar2_13Abnormal1,       ar2_13Normal1",
            "BCNewBorn2008, pg1, LMP,                   US",
            "BCNewBorn2008, pg2, Section11HIVYes,       Section11HIVNo",
            "BCNewBorn2008, pg3, Section15GeneralNormal, Section15GeneralAbnormal"})
    void shouldKeepOnlyTheTicksOfThePage_whenOneIsTakenAway(String form, String page, String kept, String takenAway) throws Exception {
        String shown = kept + "," + takenAway;
        int first = save(form, page, 0, with(form, Map.of(kept, "on", takenAway, "on", "carlosShownTicks", shown)));
        int unchanged = save(form, page, first, Map.of(kept, "on", takenAway, "on", "carlosShownTicks", shown));
        int second = save(form, page, unchanged, Map.of(kept, "on", "carlosShownTicks", shown));

        assertThat(ticked(form, unchanged, kept) && ticked(form, unchanged, takenAway)).as("a record with both ticks, saved without a change").isTrue();
        assertThat(ticked(form, second, kept)).isTrue();
        assertThat(ticked(form, second, takenAway)).isFalse();
        assertThat(ticked(form, first, takenAway)).as("the version before").isTrue();
    }

    /** The save looks for the exact name of the column. A page that wrote other capitals lost the tick without a word. */
    @ParameterizedTest
    @CsvSource({
            "BCAR,          pg1, formbcarpg1",
            "BCAR,          pg2, formbcarpg2",
            "BCAR,          pg3, formbcarpg3",
            "BCAR2007,      pg1, formbcar2007pg1",
            "BCAR2007,      pg2, formbcar2007pg2",
            "BCAR2007,      pg3, formbcar2007pg3",
            "BCAR2012,      pg1, formbcar2012pg1",
            "BCAR2012,      pg2, formbcar2012pg2",
            "BCAR2012,      pg3, formbcar2012pg3",
            "BCNewBorn,     pg1, formbcnewbornpg1",
            "BCNewBorn,     pg2, formbcnewbornpg2",
            "BCNewBorn,     pg3, formbcnewbornpg3",
            "BCNewBorn2008, pg1, formBCNewBorn2008pg1",
            "BCNewBorn2008, pg2, formBCNewBorn2008pg2",
            "BCNewBorn2008, pg3, formBCNewBorn2008pg3"})
    void shouldStoreEveryTick_ofThePage(String form, String page, String file) throws Exception {
        var ticks = tickBoxes(file);

        int record = save(form, page, 0, with(form, ticks.stream().collect(Collectors.toMap(name -> name, name -> "on"))));

        var columns = row(form, record).keySet().stream().filter(column -> ticks.stream().anyMatch(column::equalsIgnoreCase)).toList();
        assertThat(columns).as("columns of the tick boxes").hasSizeGreaterThan(20);
        assertThat(columns).as("a column under the name of every box").containsExactlyInAnyOrderElementsOf(ticks);
        assertThat(columns).allSatisfy(column -> assertThat(ticked(form, record, column)).as(column).isTrue());
    }

    private static Set<String> tickBoxes(String file) throws IOException {
        String source = Files.readString(Path.of(System.getProperty("basedir", "."), "src/main/webapp/WEB-INF/jsp/form", file + ".jsp"), StandardCharsets.UTF_8);
        return Pattern.compile("<input(?=\\s[^>]*?type=\"checkbox\")\\s[^>]*?name=\"(\\w+)\"").matcher(source).results()
                .map(found -> found.group(1)).collect(Collectors.toSet());
    }

    @Test
    void shouldKeepTheTicksOfOtherPages_whenAPageIsSaved() throws Exception {
        int first = save("BCAR2007", "pg1", 0, Map.of("ar2_riskNeonDeath", "on", "pg1_bleeding", "on", "carlosShownTicks", "ar2_riskNeonDeath,pg1_bleeding"));

        int second = save("BCAR2007", "pg3", first, Map.of("carlosShownTicks", "ar2_topCall,ar2_labHivTestN"));

        assertThat(ticked("BCAR2007", second, "ar2_riskNeonDeath")).isTrue();
        assertThat(ticked("BCAR2007", second, "pg1_bleeding")).isTrue();
    }

    @Test
    void shouldKeepATick_whenThePageDoesNotSayWhatItShowed() throws Exception {
        int first = save("BCAR", "pg1", 0, Map.of("ar2_riskNeonDeath", "on"));

        assertThat(ticked("BCAR", save("BCAR", "pg1", first, Map.of()), "ar2_riskNeonDeath")).isTrue();
    }

    @Test
    void shouldLeaveSavedTicksAloneAndForwardNoAnswers_whenAskedToPrint() throws Exception {
        int first = save("BCAR2012", "pg1", 0, Map.of("ar2_riskNeonDeath", "on", "ar2_riskStillbirth", "on"));
        int last = save("BCAR2012", "pg2", first, Map.of("ar2_labHivTestN", "on"));

        String next = send("printAll", "BCAR2012", "pg1", last, Map.of("ar2_riskStillbirth", "on",
                "carlosShownTicks", "ar2_riskNeonDeath,ar2_riskStillbirth"));

        assertThat(next).isEqualTo("forward:/form/createpdf");
        assertThat(request.getAttribute("ar2_riskNeonDeath")).isNull();
        assertThat(request.getAttribute("ar2_labHivTestN")).as("a tick of another page").isNull();
        assertThat(ticked("BCAR2012", last, "ar2_riskNeonDeath")).as("the record").isTrue();
    }

    @ParameterizedTest
    @CsvSource({"BCAR2007, pg1", "BCAR2007, pg2", "BCAR2007, pg3", "BCAR2012, pg1", "BCAR2012, pg2", "BCAR2012, pg3"})
    void shouldLeaveAScaleWithoutAnswers_whenItIsSavedAgain(String form, String page) throws Exception {
        int record = save(form, "pg2", 0, SCALE_NOT_TOUCHED);

        for (int again = 0; again < 2; again++) {
            record = save(form, page, record, page.equals("pg2") ? SCALE_NOT_TOUCHED : Map.of());

            assertThat(row(form, record)).extracting(QUESTIONS.toArray(String[]::new)).containsOnlyNulls();
            assertThat(row(form, record)).containsEntry("ar2_EPDSscore", null).containsEntry("ar2_tweakT", null);
        }
    }

    @ParameterizedTest
    @CsvSource({"BCAR2007, pg1", "BCAR2007, pg2", "BCAR2007, pg3", "BCAR2012, pg1", "BCAR2012, pg2", "BCAR2012, pg3"})
    void shouldLeaveTheLastQuestionOpen_whenTheOthersAreAnswered(String form, String page) throws Exception {
        var answers = new HashMap<>(Map.of("ar2_EPDSscore", "8", "ar2_tweakT", ""));
        QUESTIONS.subList(1, 9).forEach(question -> answers.put(question, "1"));
        answers.put("ar2_EPDS1", "0");
        int record = save(form, "pg2", 0, answers);

        for (int again = 0; again < 2; again++) {
            record = save(form, page, record, page.equals("pg2") ? answers : Map.of());

            assertThat(row(form, record)).extracting(QUESTIONS.toArray(String[]::new)).containsExactly(0, 1, 1, 1, 1, 1, 1, 1, 1, null);
            assertThat(row(form, record)).containsEntry("ar2_EPDSscore", 8).containsEntry("ar2_tweakT", null);
        }
    }

    @ParameterizedTest
    @CsvSource({"BCAR2007, pg1", "BCAR2007, pg3", "BCAR2012, pg1", "BCAR2012, pg3"})
    void shouldKeepAZero_whenItWasChosen(String form, String page) throws Exception {
        var answers = new HashMap<>(Map.of("ar2_EPDSscore", "0", "ar2_tweakT", "0"));
        QUESTIONS.forEach(question -> answers.put(question, "0"));

        int record = save(form, page, save(form, "pg2", 0, answers), Map.of());

        assertThat(row(form, record)).extracting(QUESTIONS.toArray(String[]::new)).containsOnly(0);
        assertThat(row(form, record)).containsEntry("ar2_EPDSscore", 0).containsEntry("ar2_tweakT", 0);
    }
}
