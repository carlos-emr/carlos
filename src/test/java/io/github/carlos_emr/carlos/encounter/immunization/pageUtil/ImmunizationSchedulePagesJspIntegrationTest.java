/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ImmunizationsDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSchedulePersister;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.test.web.JspRenderServer.RenderedPage;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The FAKE patient 900001 has version 5 of a schedule, with a set in use and a deleted one. */
@Tag("integration")
@Tag("prevention")
@DisplayName("Pages of the immunization schedule")
class ImmunizationSchedulePagesJspIntegrationTest {

    private static final String AREA = "/encounter/immunization/";
    private static final String PATIENT = "900001";
    private static final ImmunizationsDao SCHEDULES = mock(ImmunizationsDao.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setLastName("FAKE-Schedule");
        patient.setFirstName("Test");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(), eq(PATIENT))).thenReturn(patient);
        ConfigImmunization set = new ConfigImmunization();
        set.setId(11);
        set.setName("FAKE <b>set</b>");
        ConfigImmunizationDao sets = mock(ConfigImmunizationDao.class);
        when(sets.findAll()).thenReturn(List.of(set));
        ImmunizationScheduleViewModelAssembler assembler = new ImmunizationScheduleViewModelAssembler(
                rights, patients, SCHEDULES, sets, mock(ProviderDao.class));
        server = JspRenderServer.builder(directory)
                .controller(ImmunizationScheduleController.class, () -> new ImmunizationScheduleController(
                        rights, new ImmunizationSchedulePersister(SCHEDULES, sets), assembler))
                .grantRole("doctor", "x", rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeSchedule() {
        Immunizations current = new Immunizations();
        current.setId(5);
        current.setImmunizations("<immunizations>" + set("FAKE used", "") + set("FAKE gone", " status='deleted'")
                + "</immunizations>");
        when(SCHEDULES.findCurrentByDemographicNo(Integer.valueOf(PATIENT))).thenReturn(List.of(current));
    }

    private static String set(String name, String status) {
        return "<immunizationSet headers='true' name='" + name + "'" + status + "><columnList><column name='2 mo&lt;br&gt;&lt;b&gt;'/></columnList>"
                + "<rowList><row name='FAKE vaccine'><cell index='1' lot='FAKE-LOT'/></row></rowList></immunizationSet>";
    }

    private static RenderedPage open(String address) throws Exception {
        return server.open(AREA + address).parameter("demographic_no", PATIENT).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        });
    }

    @Test
    void shouldSendVersionPatientAndDoses_whenTheScheduleIsSaved() throws Exception {
        Element form = open("loadSchedule").assertOk().document().selectFirst("form[action$=/saveSchedule]");

        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.selectFirst("[name=demographic_no]").val()).isEqualTo(PATIENT);
        assertThat(form.selectFirst("[name=scheduleVersion]").val()).isEqualTo("5");
        assertThat(form.selectFirst("[name=tdSet0_Row0_Col1_lot]").val()).isEqualTo("FAKE-LOT");
        assertThat(form.select("[name=hdnAction], [name=xmlDoc]")).isEmpty();
        assertThat(form.select("input[type=button][value=Save]").eachAttr("data-on-click"))
                .containsExactly("encounter.immunization.save", "encounter.immunization.save");
        Element showAll = form.selectFirst("input[value=\"Show All\"]");
        assertThat(showAll.attr("data-on-click")).isEqualTo("encounter.immunization.navigate");
        assertThat(showAll.attr("data-target-url")).isEqualTo("/carlos/encounter/immunization/showAllSets?demographic_no=" + PATIENT);
    }

    /** A line break in the heading of a column is stored as a mark, which is the only markup a heading can have. */
    @Test
    void shouldBreakTheLine_whereTheHeadingOfAColumnDoes() throws Exception {
        Document page = open("loadSchedule").assertOk().document();
        Element heading = page.select("td.head").get(1);

        assertThat(heading.select("br")).hasSize(1);
        assertThat(heading.children()).hasSize(1);
        assertThat(heading.text()).startsWith("2 mo <b>");
        assertThat(page.selectFirst("[data-col-name]").attr("data-col-name")).as("the title of the window of a dose")
                .isEqualTo("FAKE vaccine - 2 mo <b>");
    }

    @Test
    void shouldOfferToDeleteASet_andToRestoreADeletedOne() throws Exception {
        Document page = open("loadSchedule").assertOk().document();
        Element deleteLink = page.select("a[data-on-click=encounter.immunization.mutateSet]").first();
        assertThat(page.select("a[data-on-click=encounter.immunization.mutateSet]")).hasSize(1);
        assertThat(deleteLink.attr("data-mutation-kind")).isEqualTo("delete");
        assertThat(deleteLink.attr("data-set-index")).isEqualTo("0");
        assertThat(page.text()).contains("FAKE used").doesNotContain("FAKE gone");
        Element form = page.getElementById("scheduleMutationForm");
        assertThat(form.select("input").eachAttr("name")).containsExactly("scheduleVersion", "tblSet", "demographic_no");
        assertThat(form.attr("action")).isEqualTo("/carlos/encounter/immunization/deleteScheduleSet");
        assertThat(form.attr("data-delete-action")).isEqualTo("/carlos/encounter/immunization/deleteScheduleSet");
        assertThat(form.attr("data-restore-action")).isEqualTo("/carlos/encounter/immunization/restoreScheduleSet");

        Document all = open("showAllSets").assertOk().document();
        assertThat(all.text()).contains("FAKE used", "FAKE gone");
        Element restoreLink = all.select("a[data-on-click=encounter.immunization.mutateSet]").last();
        assertThat(restoreLink.attr("data-mutation-kind")).isEqualTo("restore");
        assertThat(restoreLink.attr("data-set-index")).isEqualTo("1");
    }

    @Test
    void shouldGoOnToTheChoiceOfSets_whenThePatientHasNoSchedule() throws Exception {
        when(SCHEDULES.findCurrentByDemographicNo(Integer.valueOf(PATIENT))).thenReturn(List.of());

        RenderedPage answer = open("loadSchedule");

        assertThat(answer.status()).isEqualTo(302);
        assertThat(answer.header("Location").orElseThrow()).endsWith("loadConfig?demographic_no=" + PATIENT);
        Element form = open("loadConfig").assertOk().document().selectFirst("form");
        assertThat(form.attr("action")).isEqualTo("/carlos/encounter/immunization/saveConfig");
        assertThat(form.selectFirst("[name=demographic_no]").val()).isEqualTo(PATIENT);
        assertThat(form.selectFirst("[name=chkSet]").val()).isEqualTo("11");
        assertThat(form.text()).contains("FAKE <b>set</b>");
    }
}
