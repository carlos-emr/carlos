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

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSourceVersionValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.service.DrugReasonService;
import io.github.carlos_emr.carlos.prescript.service.RxSavedDrugService;
import io.github.carlos_emr.carlos.prescript.web.DrugReasonController;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * What the Rx module writes into the audit log's {@code data} column: ids that let the row be tied
 * to the records it is about, never the drug name, the instructions, a diagnostic code or a free
 * text comment. The audit log is read by privacy officers and administrators who have no need of,
 * and often no right to, the clinical content of the chart.
 *
 * @since 2026-11-12
 */
@Tag("unit")
@Tag("security")
@DisplayName("Rx audit rows carry ids, not clinical text")
class RxAuditRowContentUnitTest {

    private static final int DEMOGRAPHIC_NO = 1001;
    private static final String PATIENT = String.valueOf(DEMOGRAPHIC_NO);
    private static final String PROVIDER_NO = "999998";
    private static final String DRUG_TEXT = "FAKE-DRUG 500mg 1 tab PO BID";

    private MockedStatic<SpringUtils> springUtilsMock;
    private MockedStatic<LogAction> logActionMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private final Map<Class<?>, Object> dependencies = new HashMap<>();

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        springUtilsMock = mockStatic(SpringUtils.class);
        springUtilsMock.when(() -> SpringUtils.getBean(any(Class.class))).thenAnswer(invocation -> {
            Class<?> type = invocation.getArgument(0);
            return type.equals(SecurityInfoManager.class)
                    ? securityInfoManager
                    : dependencies.computeIfAbsent(type, Mockito::mock);
        });
        logActionMock = mockStatic(LogAction.class);
        // The real services over the mocked rows: what they answer decides what is audited.
        dependencies.put(RxSavedDrugService.class, new RxSavedDrugService(dependency(RxManager.class),
                dependency(RxSourceVersionValidator.class), dependency(DrugDao.class), dependency(CaseManagementManager.class),
                dependency(CaseManagementNoteLinkDAO.class), dependency(SecRoleDao.class)));
        dependencies.put(DrugReasonService.class, new DrugReasonService(dependency(DrugDao.class),
                dependency(DrugReasonDao.class), dependency(Icd9Dao.class)));

        request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRemoteAddr("192.0.2.7");
        request.setParameter("demographicNo", PATIENT);
        response = new MockHttpServletResponse();
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(DEMOGRAPHIC_NO);
        bean.setProviderNo(PROVIDER_NO);
        RxSessionBeanResolver.register(request.getSession(), bean);
    }

    @AfterEach
    void tearDown() {
        loggedInInfoMock.close();
        logActionMock.close();
        springUtilsMock.close();
    }

    @SuppressWarnings("unchecked")
    private <T> T dependency(Class<T> type) {
        return (T) dependencies.computeIfAbsent(type, Mockito::mock);
    }

    /** A stored medication of the open patient whose audit string would be its full outline. */
    private Drug storedDrug(int id) {
        Drug drug = mock(Drug.class);
        when(drug.getId()).thenReturn(id);
        when(drug.getDemographicId()).thenReturn(DEMOGRAPHIC_NO);
        when(drug.getAuditString()).thenReturn(DRUG_TEXT);
        when(dependency(DrugDao.class).find(id)).thenReturn(drug);
        when(dependency(DrugDao.class).archiveIfActive(eq(id), eq(DEMOGRAPHIC_NO), eq(Drug.DELETED), any())).thenReturn(1);
        return drug;
    }

    /** No audit call of the seven-argument overload may carry anything that looks like chart text. */
    private void assertNoClinicalTextIsAudited() {
        logActionMock.verify(() -> LogAction.addLog(any(String.class), anyString(), anyString(), anyString(),
                nullable(String.class), nullable(String.class),
                org.mockito.ArgumentMatchers.argThat((String data) -> data != null
                        && (data.contains("FAKE-DRUG") || data.contains("tab PO") || data.contains("Code:")
                        || data.contains("FAKE-COMMENT")))), never());
    }

    @Test
    void shouldAuditDeleteByDrugIdOnly_whenOneDrugIsDeletedFromTheProfile() throws Exception {
        Drug drug = storedDrug(77);
        request.setParameter("deleteRxId", "rxRow_77");

        PageRequests.call(newController(RxSavedDrugController.class), "deleteDrug", request, response);

        logActionMock.verify(() -> LogAction.addLog(PROVIDER_NO, LogConst.DELETE, LogConst.CON_PRESCRIPTION, "77",
                "192.0.2.7", PATIENT, null));
        Mockito.verify(drug, never()).getAuditString();
        assertNoClinicalTextIsAudited();
    }

    @Test
    void shouldAuditANewReasonByItsMedicationRow_whenADrugReasonIsAdded() throws Exception {
        Drug drug = new Drug();
        drug.setDemographicId(DEMOGRAPHIC_NO);
        when(dependency(DrugDao.class).find(5)).thenReturn(drug);
        when(dependency(Icd9Dao.class).getIcd9Code("250")).thenReturn(List.of(new Icd9()));
        Mockito.doAnswer(call -> {
            call.getArgument(0, DrugReason.class).setId(3);
            return null;
        }).when(dependency(DrugReasonDao.class)).persist(any(DrugReason.class));
        request.setParameter("drugId", "5");
        request.setParameter("codingSystem", "icd9");
        request.setParameter("jsonDxSearch", "250");
        request.setParameter("comments", "FAKE-COMMENT poorly controlled");

        String result = PageRequests.call(newController(DrugReasonController.class), "add", request, response);

        assertThat(result).isEqualTo("forward:/rx/close.html");
        // The diagnostic code (250) and the comment are clinical content: the row names the medication row.
        logActionMock.verify(() -> LogAction.addLog(eq(PROVIDER_NO), eq(LogConst.ADD), eq(LogConst.CON_DRUGREASON),
                eq("3"), eq("192.0.2.7"), eq(PATIENT), eq("drugId=5")));
        assertNoClinicalTextIsAudited();
    }

    @Test
    void shouldAuditAnArchivedReasonByItsMedicationRow_whenADrugReasonIsArchived() throws Exception {
        DrugReason reason = new DrugReason();
        reason.setId(3);
        reason.setDrugId(5);
        reason.setDemographicNo(DEMOGRAPHIC_NO);
        reason.setCodingSystem("icd9");
        reason.setCode("250");
        reason.setComments("FAKE-COMMENT poorly controlled");
        when(dependency(DrugReasonDao.class).find(3)).thenReturn(reason);
        when(dependency(DrugReasonDao.class).archiveIfActive(3, "FAKE-COMMENT entered in error")).thenReturn(1);
        request.setParameter("reasonId", "3");
        request.setParameter("archiveReason", "FAKE-COMMENT entered in error");

        PageRequests.call(newController(DrugReasonController.class), "archive", request, response);

        logActionMock.verify(() -> LogAction.addLog(PROVIDER_NO, LogConst.ARCHIVE, LogConst.CON_DRUGREASON, "3",
                "192.0.2.7", PATIENT, "drugId=5"));
        assertNoClinicalTextIsAudited();
    }

    @Test
    void shouldAuditAReprintByScriptAndDrugIds_whenAScriptIsReprinted() throws Exception {
        RxPrescriptionData.Prescription first = mock(RxPrescriptionData.Prescription.class);
        RxPrescriptionData.Prescription second = mock(RxPrescriptionData.Prescription.class);
        when(first.getDrugId()).thenReturn(501);
        when(second.getDrugId()).thenReturn(502);
        when(first.getAuditString()).thenReturn(DRUG_TEXT);
        when(second.getAuditString()).thenReturn(DRUG_TEXT);
        when(second.Print(any(LoggedInInfo.class))).thenReturn(true);
        RxRePrescribeController action = newController(RxRePrescribeController.class);

        String result;
        try (MockedConstruction<RxPrescriptionData> ignored = mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.getPrescriptionsByScriptNo(9, DEMOGRAPHIC_NO))
                        .thenReturn(List.of(first, second)))) {
            result = action.reprint(request, response, "9");
        }

        assertThat(result).isEqualTo("reprint");
        logActionMock.verify(() -> LogAction.addLog(PROVIDER_NO, LogConst.REPRINT, LogConst.CON_PRESCRIPTION, "9",
                "192.0.2.7", PATIENT, "drugIds=501,502"));
        Mockito.verify(first, never()).getAuditString();
        assertNoClinicalTextIsAudited();
    }

    @Test
    void shouldAuditAReprintByScriptAndDrugIds_whenAScriptIsReprintedFromTheProfile() throws Exception {
        RxPrescriptionData.Prescription only = mock(RxPrescriptionData.Prescription.class);
        when(only.getDrugId()).thenReturn(501);
        when(only.getAuditString()).thenReturn(DRUG_TEXT);
        when(only.Print(any(LoggedInInfo.class))).thenReturn(true);
        request.setParameter("scriptNo", "9");

        try (MockedConstruction<RxPrescriptionData> ignored = mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.getPrescriptionsByScriptNo(9, DEMOGRAPHIC_NO)).thenReturn(List.of(only)))) {
            newController(RxRePrescribeController.class).reprint2(request, response);
        }

        logActionMock.verify(() -> LogAction.addLog(PROVIDER_NO, LogConst.REPRINT, LogConst.CON_PRESCRIPTION, "9",
                "192.0.2.7", PATIENT, "drugIds=501"));
        assertNoClinicalTextIsAudited();
    }

    @Test
    void shouldNotAuditAReprint_whenThePrescriptionDisappearsBeforeRecordingIt() {
        var line = mock(RxPrescriptionData.Prescription.class);
        when(line.Print(any(LoggedInInfo.class))).thenReturn(false);
        request.setParameter("scriptNo", "9");
        try (MockedConstruction<RxPrescriptionData> ignored = mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.getPrescriptionsByScriptNo(9, DEMOGRAPHIC_NO)).thenReturn(List.of(line)))) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> newController(RxRePrescribeController.class).reprint2(request, response))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Could not record prescription reprint");
        }
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldNotAuditADelete_whenTheDrugBelongsToAnotherPatient() throws Exception {
        Drug foreign = mock(Drug.class);
        when(foreign.getDemographicId()).thenReturn(DEMOGRAPHIC_NO + 1);
        when(dependency(DrugDao.class).find(78)).thenReturn(foreign);
        request.setParameter("deleteRxId", "rxRow_78");
        RxSavedDrugController controller = newController(RxSavedDrugController.class);

        assertThatThrownBy(() -> PageRequests.call(controller, "deleteDrug", request, response))
                .hasMessageContaining("403");
        logActionMock.verify(() -> LogAction.addLog(any(String.class), anyString(), anyString(), anyString(),
                nullable(String.class), nullable(String.class), isNull()), never());
    }
}
