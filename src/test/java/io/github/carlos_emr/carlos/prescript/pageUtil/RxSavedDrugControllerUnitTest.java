/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Deletes, discontinues, hides and moves the drugs 77 and 78 of patient 1001 through the page servlet. What the
 * database keeps after a failure is in {@code RxSavedDrugServiceIntegrationTest}.
 */
@Tag("unit")
@Tag("prescript")
@Tag("security")
class RxSavedDrugControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";
    private static final int PATIENT = 1001;
    private static final int OTHER_PATIENT = 2002;
    private static final Map<String, String> DELETE = Map.of("demographicNo", "1001", "deleteRxId", "del_77");
    private static final Map<String, String> DISCONTINUE =
            Map.of("demographicNo", "1001", "drugId", "77", "reason", "adverse reaction");
    private static final Map<String, String> HIDE = Map.of("prescriptId", "77", "value", "true");
    private static final Map<String, String> SWAP = Map.of("demographicNo", "1001", "drugId", "78", "swapDrugId", "77");

    private SecurityInfoManager rights;
    private DrugDao drugs;
    private CaseManagementManager notes;
    private CaseManagementNoteLinkDAO noteLinks;
    private SecRoleDao roles;
    private MockedStatic<LogAction> audit;
    private Drug drug;
    private Drug other;
    private RxSessionBean workspace;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        drugs = createAndRegisterMock(DrugDao.class);
        notes = createAndRegisterMock(CaseManagementManager.class);
        noteLinks = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        roles = createAndRegisterMock(SecRoleDao.class);
        audit = mockStatic(LogAction.class);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("u"), (String) any())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("u"), anyInt())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        drug = saved(77, 1);
        other = saved(78, 2);
        when(drugs.findSelectedForPatient(eq(PATIENT), any())).thenAnswer(call -> Stream.of(drug, other)
                .filter(row -> row.getDemographicId() == PATIENT && call.<List<Integer>>getArgument(1).contains(row.getId()))
                .toList());
        workspace = open(PATIENT);
    }

    @AfterEach
    void tearDown() {
        audit.close();
    }

    private Drug saved(int id, int position) {
        Drug row = new Drug();
        row.setId(id);
        row.setDemographicId(PATIENT);
        row.setSpecial("1 tab daily");
        row.setPosition(position);
        when(drugs.find(id)).thenReturn(row);
        return row;
    }

    private static RxSessionBean open(int patient) {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(patient);
        bean.setProviderNo(PROVIDER);
        return bean;
    }

    private MockHttpServletResponse send(String address, Map<String, String> parameters) throws Exception {
        return send("POST", address, parameters, true);
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> parameters,
            boolean prescribing) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(RxSavedDrugController.class)) {
            MockHttpServletRequest request = pages.signedIn(method, address);
            request.setRemoteAddr("192.0.2.7");
            parameters.forEach(request::setParameter);
            if (prescribing) {
                RxSessionBeanResolver.register(request.getSession(), workspace);
                RxSessionBeanResolver.register(request.getSession(), open(OTHER_PATIENT));
            }
            return pages.send(request);
        }
    }

    /** The program of the provider is 1. */
    private static MockedConstruction<EctProgram> programs() {
        return mockConstruction(EctProgram.class, (program, context) -> when(program.getProgram(PROVIDER)).thenReturn("1"));
    }

    private static Map<String, String> with(Map<String, String> parameters, String name, String value) {
        Map<String, String> changed = new HashMap<>(parameters);
        changed.put(name, value);
        return changed;
    }

    private void expectNoChange() {
        verify(drugs, never()).archiveIfActive(anyInt(), anyInt(), any(), any());
        verify(drugs, never()).setHideFromCpp(anyInt(), anyInt(), anyBoolean());
        verify(drugs, never()).movePosition(anyInt(), anyInt(), anyInt(), anyInt());
        verify(drugs, never()).merge(any());
        verifyNoInteractions(notes, noteLinks);
        audit.verifyNoInteractions();
    }

    static Stream<Arguments> writes() {
        return Stream.of("rx", "carlosrx").flatMap(directory -> Stream.of(
                Arguments.of("/" + directory + "/deleteDrug", DELETE),
                Arguments.of("/" + directory + "/discontinueDrug", DISCONTINUE),
                Arguments.of("/" + directory + "/hideCpp", HIDE),
                Arguments.of("/" + directory + "/reorderDrug", SWAP)));
    }

    @ParameterizedTest
    @MethodSource("writes")
    void shouldChangeNothing_onGet(String address, Map<String, String> parameters) throws Exception {
        MockHttpServletResponse response = send("GET", address, parameters, true);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(drugs, rights);
    }

    @ParameterizedTest
    @MethodSource("writes")
    void shouldChangeNothing_withoutTheRightOfTheRole(String address, Map<String, String> parameters) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("u"), (String) any())).thenReturn(false);

        assertThat(send(address, parameters).getStatus()).isEqualTo(403);
        verifyNoInteractions(drugs);
        expectNoChange();
    }

    @ParameterizedTest
    @MethodSource("writes")
    void shouldChangeNothing_withoutAccessToTheRecord(String address, Map<String, String> parameters) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);

        assertThat(send(address, parameters).getStatus()).isEqualTo(403);
        expectNoChange();
    }

    @ParameterizedTest
    @MethodSource("writes")
    void shouldChangeNothing_withoutTheRightForThePatient(String address, Map<String, String> parameters) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("u"), eq(PATIENT))).thenReturn(false);

        assertThat(send(address, parameters).getStatus()).isEqualTo(403);
        expectNoChange();
    }

    /** A request that does not say whose drug it means, or whose page has expired. */
    @ParameterizedTest
    @CsvSource({"/rx/deleteDrug, true", "/rx/discontinueDrug, true", "/rx/deleteDrug, false", "/rx/discontinueDrug, false"})
    void shouldAnswerConflict_withoutAnOpenPatient(String address, boolean open) throws Exception {
        Map<String, String> parameters = Map.of("deleteRxId", "del_77", "drugId", "77", "reason", "other");

        assertThat(send("POST", address, open ? parameters : with(parameters, "demographicNo", "1001"), open).getStatus())
                .isEqualTo(409);
        verifyNoInteractions(drugs);
    }

    @ParameterizedTest
    @CsvSource({"/rx/deleteDrug, foreign", "/rx/deleteDrug, missing", "/rx/deleteDrug, without a patient",
            "/rx/discontinueDrug, foreign", "/rx/discontinueDrug, missing", "/rx/discontinueDrug, without a patient"})
    void shouldRefuseADrug_thatThePatientDoesNotHave(String address, String kind) throws Exception {
        if ("missing".equals(kind)) {
            when(drugs.find(77)).thenReturn(null);
        } else {
            drug.setDemographicId("foreign".equals(kind) ? OTHER_PATIENT : null);
        }
        boolean delete = address.endsWith("deleteDrug");

        try (MockedConstruction<EctProgram> programs = programs()) {
            assertThat(send(address, delete ? DELETE : DISCONTINUE).getStatus()).isEqualTo(403);
            assertThat(programs.constructed()).hasSize(delete ? 0 : 1);
        }
        expectNoChange();
    }

    @Nested
    class Delete {

        /** The entry in the audit log names the row and never what is in it. */
        @Test
        void shouldArchiveTheDrug_andRecordItsNumberOnly() throws Exception {
            when(drugs.archiveIfActive(eq(77), eq(PATIENT), eq(Drug.DELETED), any())).thenReturn(1);

            MockHttpServletResponse response = send("/rx/deleteDrug", DELETE);

            assertThat(response.getStatus()).isEqualTo(204);
            assertThat(response.getContentAsString()).isEmpty();
            audit.verify(() -> LogAction.addLog(PROVIDER, LogConst.DELETE, LogConst.CON_PRESCRIPTION, "77", "192.0.2.7",
                    "1001", null));
            verify(drugs, never()).merge(any());
        }

        @Test
        void shouldRecordNothing_whenTheDrugIsArchivedAlready() throws Exception {
            drug.archive("doseChange", new Date(1234));

            assertThat(send("/rx/deleteDrug", DELETE).getStatus()).isEqualTo(204);

            assertThat(drug.getArchivedReason()).isEqualTo("doseChange");
            verify(drugs, never()).merge(any());
            audit.verifyNoInteractions();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"77", "del_", "del_77_extra", "del_bad", "del_2147483648"})
        void shouldRefuse_anUnreadableId(String id) throws Exception {
            Map<String, String> patient = Map.of("demographicNo", "1001");

            assertThat(send("/rx/deleteDrug", id == null ? patient : with(patient, "deleteRxId", id)).getStatus())
                    .isEqualTo(400);
            verifyNoInteractions(drugs);
        }

        @Test
        void shouldAnswerWithAnError_whenTheDatabaseFails() throws Exception {
            when(drugs.archiveIfActive(anyInt(), anyInt(), any(), any())).thenThrow(new IllegalStateException("FAKE cause"));

            MockHttpServletResponse response = send("/rx/deleteDrug", DELETE);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).doesNotContain("FAKE cause");
            audit.verifyNoInteractions();
        }
    }

    @Nested
    class Discontinue {

        @BeforeEach
        void letTheChangeSucceed() {
            when(drugs.archiveIfActive(eq(77), eq(PATIENT), eq("adverse reaction"), any())).thenReturn(1);
            when(notes.saveNoteSimpleReturnID(any())).thenReturn(123L);
        }

        private MockHttpServletResponse discontinue(Map<String, String> parameters) throws Exception {
            try (MockedConstruction<EctProgram> programs = programs()) {
                MockHttpServletResponse response = send("/rx/discontinueDrug", parameters);
                assertThat(programs.constructed()).hasSize(1);
                return response;
            }
        }

        /** Directions and another patient in the request have no effect. A clinic can rename the role "doctor". */
        @ParameterizedTest
        @CsvSource({"5, FAKE comment, 5", "5, , 5", ", FAKE comment, 0", "0, FAKE comment, 0"})
        void shouldFileTheReasonInTheChart_ofThePatientWhoHasTheDrug(Integer doctorRole, String comment, String roleOfNote)
                throws Exception {
            if (doctorRole != null) {
                SecRole doctor = new SecRole();
                ReflectionTestUtils.setField(doctor, "id", doctorRole == 0 ? null : doctorRole);
                when(roles.findByName("doctor")).thenReturn(doctor);
            }
            Map<String, String> parameters = with(with(DISCONTINUE, "demoNo", "2002"), "drugSpecial", "Unverified directions");

            MockHttpServletResponse response = discontinue(comment == null ? parameters : with(parameters, "comment", comment));

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsString()).contains("\"id\":\"77\"", "\"reason\":\"adverse reaction\"");
            ArgumentCaptor<CaseManagementNote> stored = ArgumentCaptor.forClass(CaseManagementNote.class);
            verify(notes).saveNoteSimpleReturnID(stored.capture());
            CaseManagementNote note = stored.getValue();
            // Without a comment the note does not say "null".
            assertThat(note.getNote()).isEqualTo("1 tab daily\nDiscontinued reason: adverse reaction"
                    + "\nDiscontinued comment: " + (comment == null ? "" : comment));
            assertThat(note.getHistory()).isEqualTo(note.getNote());
            assertThat(List.of(note.getDemographic_no(), note.getProviderNo(), note.getSigning_provider_no(),
                    note.getProgram_no(), note.getReporter_caisi_role(), note.getReporter_program_team()))
                    .containsExactly("1001", PROVIDER, PROVIDER, "1", roleOfNote, "0");
            assertThat(note.isSigned()).isTrue();
            ArgumentCaptor<CaseManagementNoteLink> link = ArgumentCaptor.forClass(CaseManagementNoteLink.class);
            verify(noteLinks).save(link.capture());
            assertThat(link.getValue().getTableName()).isEqualTo(CaseManagementNoteLink.DRUGS);
            assertThat(link.getValue().getTableId()).isEqualTo(77L);
            assertThat(link.getValue().getNoteId()).isEqualTo(123L);
            audit.verify(() -> LogAction.addLog(PROVIDER, LogConst.DISCONTINUE, LogConst.CON_PRESCRIPTION, "77",
                    "192.0.2.7", "1001", "Prescription discontinued"));
        }

        @ParameterizedTest
        @CsvSource({"drugId, '77,78'", "drugId, ''", "reason, ''", "reason, ' '"})
        void shouldRefuse_withoutADrugOrAReason(String name, String value) throws Exception {
            assertThat(send("/rx/discontinueDrug", with(DISCONTINUE, name, value)).getStatus()).isEqualTo(400);
            verifyNoInteractions(drugs);
        }

        @Test
        void shouldSaySo_whenTheDrugHasLeftTheList() throws Exception {
            drug.archive("doseChange", new Date(1234));
            when(drugs.archiveIfActive(anyInt(), anyInt(), any(), any())).thenReturn(0);

            MockHttpServletResponse response = discontinue(DISCONTINUE);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"STALE_RX_DISCONTINUE\"}");
            assertThat(drug.getArchivedReason()).isEqualTo("doseChange");
            verifyNoInteractions(notes, noteLinks);
            audit.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(strings = {"note", "note without a number", "note with the number zero", "link"})
        void shouldSaySo_whenTheNoteCannotBeStored(String fault) throws Exception {
            switch (fault) {
                case "note" -> when(notes.saveNoteSimpleReturnID(any())).thenThrow(new IllegalStateException("FAKE cause"));
                case "note without a number" -> when(notes.saveNoteSimpleReturnID(any())).thenReturn(null);
                case "note with the number zero" -> when(notes.saveNoteSimpleReturnID(any())).thenReturn(0L);
                default -> doThrow(new IllegalStateException("FAKE cause")).when(noteLinks).save(any());
            }

            MockHttpServletResponse response = discontinue(DISCONTINUE);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"RX_DISCONTINUE_FAILED\"}");
            audit.verifyNoInteractions();
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldUseTheProgramOfTheChart_unlessTheProviderHasLeftIt(boolean available) throws Exception {
            try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(RxSavedDrugController.class);
                 MockedConstruction<EctProgram> programs = mockConstruction(EctProgram.class, (program, context) -> {
                     if (!available) {
                         doThrow(new SecurityException("Unavailable program")).when(program)
                                 .requireAvailableProgram(PROVIDER, "2");
                     }
                 })) {
                MockHttpServletRequest request = pages.signedIn("POST", "/rx/discontinueDrug");
                RxSessionBeanResolver.register(request.getSession(), workspace);
                DISCONTINUE.forEach(request::setParameter);
                ChartProgramContext.remember(request, "2");
                request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));

                assertThat(pages.send(request).getStatus()).isEqualTo(available ? 200 : 403);

                verify(programs.constructed().getFirst()).requireAvailableProgram(PROVIDER, "2");
            }
            if (available) {
                ArgumentCaptor<CaseManagementNote> note = ArgumentCaptor.forClass(CaseManagementNote.class);
                verify(notes).saveNoteSimpleReturnID(note.capture());
                assertThat(note.getValue().getProgram_no()).isEqualTo("2");
            } else {
                expectNoChange();
            }
        }

        @Test
        void shouldRefuse_aChartThatTheSessionDoesNotKnow() throws Exception {
            assertThat(send("/rx/discontinueDrug", with(DISCONTINUE, ChartProgramContext.PARAMETER, "invalid")).getStatus())
                    .isEqualTo(403);
            expectNoChange();
        }
    }

    /** A card that prescribes a drug again would be refused when it is saved, if the drug changed meanwhile. */
    @ParameterizedTest
    @CsvSource({"/rx/hideCpp, 77, 409", "/rx/hideCpp, 78, 200", "/rx/reorderDrug, 77, 409", "/rx/reorderDrug, 78, 409",
            "/rx/reorderDrug, 79, 200"})
    void shouldLeaveTheDrugAsItIs_whileACardPrescribesItAgain(String address, int source, int status) throws Exception {
        when(drugs.setHideFromCpp(77, PATIENT, true)).thenReturn(1);
        when(drugs.movePosition(anyInt(), anyInt(), anyInt(), anyInt())).thenReturn(1);
        RxPrescriptionData.Prescription card = new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT);
        card.setDrugReferenceId(source);
        card.setSourceRowVersion(3L);
        card.setSpecial("Edited directions");
        workspace.getStashList().add(card);

        MockHttpServletResponse response = send(address, address.endsWith("hideCpp") ? HIDE : SWAP);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo(status == 409 ? "staged-renewal" : null);
        assertThat(workspace.getStashItem(0)).isSameAs(card);
        assertThat(card.getSpecial()).isEqualTo("Edited directions");
        assertThat(card.getSourceRowVersion()).isEqualTo(3L);
        if (status == 409) {
            expectNoChange();
        }
    }

    @Nested
    class HideFromChart {

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldStoreTheChoice_forTheDrugOfThePatient(boolean hide) throws Exception {
            when(drugs.setHideFromCpp(77, PATIENT, hide)).thenReturn(1);

            MockHttpServletResponse response = send("/rx/hideCpp", with(HIDE, "value", String.valueOf(hide)));

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).startsWith("text/plain");
            assertThat(response.getContentAsString().trim()).isEqualTo("ok");
            verify(drugs).setHideFromCpp(77, PATIENT, hide);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "abc", "-1", "1234567890", "77;drop"})
        void shouldRefuse_anUnreadableId(String id) throws Exception {
            assertThat(send("/rx/hideCpp", with(HIDE, "prescriptId", id)).getStatus()).isEqualTo(400);
            verifyNoInteractions(drugs);
        }

        @Test
        void shouldAnswerNotFound_forAnUnknownDrug() throws Exception {
            when(drugs.find(77)).thenReturn(null);

            assertThat(send("/rx/hideCpp", HIDE).getStatus()).isEqualTo(404);
            expectNoChange();
        }

        @Test
        void shouldAnswerConflict_whenTheDrugIsGone() throws Exception {
            MockHttpServletResponse response = send("/rx/hideCpp", HIDE);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isNull();
        }
    }

    @Nested
    class SwapPositions {

        @Test
        void shouldExchangeThePlaces_inTheOrderOfTheNumbers() throws Exception {
            when(drugs.movePosition(77, PATIENT, 1, 2)).thenReturn(1);
            when(drugs.movePosition(78, PATIENT, 2, 1)).thenReturn(1);

            MockHttpServletResponse response = send("/rx/reorderDrug", SWAP);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsString().trim()).isEqualTo("ok");
            InOrder order = inOrder(drugs);
            order.verify(drugs).movePosition(77, PATIENT, 1, 2);
            order.verify(drugs).movePosition(78, PATIENT, 2, 1);
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {"abc|77|78", "''|77|78", "1001|-1|78", "1001|77|7.5", "1001|1234567890|78",
                "1001|77|''"})
        void shouldRefuse_anUnreadableNumber(String patient, String drugId, String swapDrugId) throws Exception {
            assertThat(send("/rx/reorderDrug", Map.of("demographicNo", patient, "drugId", drugId, "swapDrugId", swapDrugId))
                    .getStatus()).isEqualTo(400);
            verifyNoInteractions(drugs);
            verify(rights, never()).isAllowedAccessToPatientRecord(any(), any());
        }

        /** The list can show the drugs of a merged chart, which have an order of their own. */
        @ParameterizedTest
        @CsvSource({"1001, 2002, 1, 2", "2002, 1001, 1, 2", "2002, 2002, 1, 2", "1001, 1001, 1, 1", "1001, 1001, , 2",
                "1001, 1001, 1,"})
        void shouldAnswerConflict_whenTheTwoCannotChangePlaces(int first, int second, Integer from, Integer to) throws Exception {
            drug.setDemographicId(first);
            other.setDemographicId(second);
            drug.setPosition(from);
            other.setPosition(to);

            assertThat(send("/rx/reorderDrug", SWAP).getStatus()).isEqualTo(409);
            expectNoChange();
        }

        @ParameterizedTest
        @ValueSource(strings = {"99", "78"})
        void shouldAnswerConflict_withoutASecondDrugOfThePatient(String swapDrugId) throws Exception {
            assertThat(send("/rx/reorderDrug", with(SWAP, "swapDrugId", swapDrugId)).getStatus()).isEqualTo(409);
            expectNoChange();
        }

        @Test
        void shouldAnswerConflict_whenSomebodyElseHasMovedOneOfThem() throws Exception {
            when(drugs.movePosition(77, PATIENT, 1, 2)).thenReturn(1);

            assertThat(send("/rx/reorderDrug", SWAP).getStatus()).isEqualTo(409);
        }
    }
}
