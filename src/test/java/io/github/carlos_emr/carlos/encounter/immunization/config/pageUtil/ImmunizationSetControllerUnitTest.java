/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSetGrid;
import io.github.carlos_emr.carlos.encounter.immunization.service.ImmunizationSetPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The clinic has the FAKE set 41 in use and the FAKE set 42 among the deleted ones. */
@Tag("unit")
@Tag("prevention")
@DisplayName("Immunization sets of the clinic")
class ImmunizationSetControllerUnitTest {

    private static final String AREA = "/encounter/immunization/config/";
    private static final String PAGES = "/WEB-INF/jsp/encounter/immunization/config/";
    private static final String LIST = "/carlos/encounter/immunization/config/initConfig";

    private final ConfigImmunizationDao sets = mock(ConfigImmunizationDao.class);
    private final ImmunizationSetPersister persister = mock(ImmunizationSetPersister.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ConfigImmunization inUse = new ConfigImmunization();
    private final ConfigImmunization deleted = new ConfigImmunization();
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        grant("_prevention", "w", true);
        grant("_demographic", "w", true);
        grant("_eChart", "r", true);
        inUse.setId(41);
        inUse.setName("FAKE infants");
        inUse.setXmlDoc("<immunizationSet name='FAKE infants'/>");
        deleted.setId(42);
        deleted.setName("FAKE archived");
        when(sets.find(41)).thenReturn(inUse);
        when(sets.findByArchived(0, true)).thenReturn(List.of(inUse));
        when(sets.findByArchived(2, true)).thenReturn(List.of(deleted));
        ImmunizationSetViewModelAssembler viewModels = new ImmunizationSetViewModelAssembler(sets);
        pages = PageServletFixture.with(rights, ImmunizationSetController.class,
                () -> new ImmunizationSetController(rights, persister, viewModels));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void grant(String object, String level, boolean granted) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(granted);
    }

    /** @param parameters name and value in turn; a value that is null is not sent */
    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        request = pages.signedIn(method, AREA + address);
        for (int i = 0; i < parameters.length; i += 2) {
            if (parameters[i + 1] != null) {
                request.addParameter(parameters[i], parameters[i + 1]);
            }
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CreateInitImmunization", "CreateImmunizationSetConfig", "deleteImmunizationSet",
        "restoreImmunizationSet"})
    void shouldAnswerPostOnly_forAButton(String address) throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            assertThat(send(method, address, "chkSetId", "41", "name", "FAKE").getStatus()).isEqualTo(405);
        }
        verifyNoInteractions(sets, persister);
    }

    @ParameterizedTest
    @CsvSource({"_prevention,w,GET,initConfig", "_prevention,w,GET,ImmunizationSetDisplay",
        "_prevention,w,POST,CreateInitImmunization", "_prevention,w,POST,CreateImmunizationSetConfig",
        "_demographic,w,POST,deleteImmunizationSet", "_demographic,w,POST,restoreImmunizationSet",
        "_eChart,r,GET,initConfig", "_eChart,r,GET,ImmunizationSetDisplay",
        "_eChart,r,POST,CreateInitImmunization"})
    void shouldRefuseUser_withoutTheRight(String object, String level, String method, String address) throws Exception {
        grant(object, level, false);

        assertThat(send(method, address, "setId", "41", "chkSetId", "41").getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("fieldErrors")).isNull();
        verifyNoInteractions(sets, persister);
    }

    @Test
    void shouldListTheSetsInUse_orTheDeletedOnes() throws Exception {
        assertThat(send("GET", "initConfig").getForwardedUrl()).isEqualTo(PAGES + "AdministrateImmunizationSets.jsp");
        CarlosImmunizationSetListViewModel activeVm = (CarlosImmunizationSetListViewModel) request.getAttribute("page");
        assertThat(activeVm.deletedList()).isFalse();
        assertThat(activeVm.sets()).extracting(CarlosImmunizationSetListViewModel.SetSummary::name)
                .containsExactly("FAKE infants");

        send("GET", "initConfig", "stat", "2");
        CarlosImmunizationSetListViewModel deletedVm = (CarlosImmunizationSetListViewModel) request.getAttribute("page");
        assertThat(deletedVm.deletedList()).isTrue();
        assertThat(deletedVm.sets()).extracting(CarlosImmunizationSetListViewModel.SetSummary::name)
                .containsExactly("FAKE archived");
    }

    @Test
    void shouldShowTheSet_thatTheAddressNames() throws Exception {
        assertThat(send("GET", "ImmunizationSetDisplay", "setId", "41").getForwardedUrl())
                .isEqualTo(PAGES + "ImmunizationSetDisplay.jsp");
        CarlosImmunizationSetDisplayViewModel vm = (CarlosImmunizationSetDisplayViewModel) request.getAttribute("page");
        assertThat(vm.setName()).isEqualTo("FAKE infants");
    }

    @ParameterizedTest
    @CsvSource({"43,404", "x,400", ",400"})
    void shouldShowNoSet_whenItIsNotThere(String set, int status) throws Exception {
        assertThat(send("GET", "ImmunizationSetDisplay", "setId", set).getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "NULL|NULL|NULL|You must enter a Set Name;You must enter a Row Number;You must enter a Column number",
            "FAKE set|0|3|Row value must be greater than 0", "' '|3|3|You must enter a Set Name",
            "FAKE set|3|x|You must enter a numeric value for the Columns",
            "FAKE set|x|-1|You must enter a numeric value for the Rows;Column value must be greater than 0",
            "FAKE set|' 3'|1.5|You must enter a numeric value for the Rows;You must enter a numeric value for the Columns",
            "FAKE set|2147483648|-0|You must enter a numeric value for the Rows;Column value must be greater than 0",
            "FAKE set|' '||You must enter a Row Number;You must enter a Column number"})
    @DisplayName("should show the form again with the reasons")
    void shouldShowFormAgain_whenValueCannotBeUsed(String name, String rows, String columns, String reasons)
            throws Exception {
        MockHttpServletResponse answer = send("POST", "CreateInitImmunization",
                "setName", name, "numRows", rows, "numCols", columns);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo(PAGES + "CreateImmunizationSetInit.jsp");
        assertThat(((Map<?, ?>) request.getAttribute("fieldErrors")).values()).asString()
                .isEqualTo(Stream.of(reasons.split(";")).map(List::of).toList().toString());
    }

    @Test
    @DisplayName("should go on to the table with the chosen size")
    void shouldGoOn_withUsableValues() throws Exception {
        MockHttpServletResponse answer = send("POST", "CreateInitImmunization",
                "setName", "FAKE set", "numRows", "2", "numCols", "3");

        assertThat(answer.getForwardedUrl()).isEqualTo(PAGES + "CreateImmunizationSetConfig.jsp");
        CarlosImmunizationSetConfigViewModel vm = (CarlosImmunizationSetConfigViewModel) request.getAttribute("page");
        assertThat(vm.setName()).isEqualTo("FAKE set");
        assertThat(vm.rows()).isEqualTo(3);
        assertThat(vm.cols()).isEqualTo(4);
        assertThat(vm.rowIndices()).containsExactly(0, 1, 2);
        assertThat(vm.colIndices()).containsExactly(0, 1, 2, 3);
    }

    @Test
    void shouldStoreTheSet_asOneOfTheUser() throws Exception {
        MockHttpServletResponse answer = send("POST", "CreateImmunizationSetConfig", "name", "FAKE set, new",
                "heading0D1", "Dose 1", "immunization1D0", "FAKE vaccine", "yearAge1D1", "on");

        verify(persister).create("FAKE set, new", "999998", new ImmunizationSetGrid(List.of("Dose 1"),
                List.of(new ImmunizationSetGrid.Row("FAKE vaccine", List.of(1)))));
        assertThat(answer.getRedirectedUrl()).isEqualTo(LIST);
    }

    @Test
    void shouldDeleteTheTickedSets_andShowTheOthers() throws Exception {
        MockHttpServletResponse answer = send("POST", "deleteImmunizationSet", "chkSetId", "41", "chkSetId", "44");

        verify(persister).setDeleted(List.of(41, 44), true);
        assertThat(answer.getRedirectedUrl()).isEqualTo(LIST);
    }

    @Test
    void shouldRestoreTheTickedSets_andShowTheDeletedOnes() throws Exception {
        MockHttpServletResponse answer = send("POST", "restoreImmunizationSet", "chkSetId", "42");

        verify(persister).setDeleted(List.of(42), false);
        assertThat(answer.getRedirectedUrl()).isEqualTo(LIST + "?stat=2");
    }

    @ParameterizedTest
    @CsvSource({"deleteImmunizationSet,true", "restoreImmunizationSet,false"})
    void shouldShowTheListAgain_whenNoSetIsTicked(String address, boolean deleted) throws Exception {
        assertThat(send("POST", address).getStatus()).isEqualTo(302);
        verify(persister).setDeleted(List.of(), deleted);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "restore", "Supprimer"})
    void shouldRefuseTheRequest_thatNamesAnOperation(String operation) throws Exception {
        assertThat(send("POST", "deleteImmunizationSet", "chkSetId", "41", "operation", operation).getStatus())
                .isEqualTo(400);
        verifyNoInteractions(persister);
    }
}
