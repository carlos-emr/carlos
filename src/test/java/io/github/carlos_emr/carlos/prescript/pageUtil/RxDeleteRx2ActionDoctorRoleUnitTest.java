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

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying {@link RxDeleteRx2Action} handles a renamed or removed {@code doctor} role gracefully.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("prescript")
@DisplayName("RxDeleteRx2Action doctor role fallback tests")
class RxDeleteRx2ActionDoctorRoleUnitTest extends CarlosUnitTestBase {

    private static final class NoOpTransactionManager extends AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { }
        @Override protected void doRollback(DefaultTransactionStatus status) { }
    }

    @Test
    void shouldRefuseDiscontinuationBeforeReadingTheDrug_whenTheSessionHasExpired() {
        DrugDao drugs = createAndRegisterMock(DrugDao.class);
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        var request = new MockHttpServletRequest();
        request.setMethod("POST");
        try (var servlet = mockStatic(ServletActionContext.class);
             var loggedIn = mockStatic(LoggedInInfo.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(null);
            var action = new RxDeleteRx2Action();

            assertThatThrownBy(action::Discontinue).isInstanceOf(SecurityException.class);
            verifyNoInteractions(drugs, security);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should fall back to role zero when doctor role or its ID is missing")
    void shouldFallBackToRoleZero_whenDoctorRoleHasNoId(boolean roleExists) throws Exception {
        int patient = 7001;
        int drugId = 8001;
        Drug drug = new Drug();
        drug.setId(drugId);
        drug.setDemographicId(patient);
        drug.setProviderNo("999998");
        drug.setBrandName("FAKE prescription");
        drug.setArchived(false);
        drug.setSpecial("1 tab daily");

        DrugDao drugDao = createAndRegisterMock(DrugDao.class);
        when(drugDao.find(drugId)).thenReturn(drug);
        when(drugDao.archiveIfActive(eq(drugId), eq(patient), eq("adverse reaction"), any(Date.class)))
                .thenReturn(1);
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        SecRoleDao secRoleDao = createAndRegisterMock(SecRoleDao.class);
        SecRole role = mock(SecRole.class);
        when(role.getId()).thenReturn(null);
        when(secRoleDao.findByName("doctor")).thenReturn(roleExists ? role : null);
        registerMock(PlatformTransactionManager.class, new NoOpTransactionManager());

        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(login), eq("_rx"), eq("u"), isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(login), eq("_rx"), eq("u"), eq(patient))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, patient)).thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setMethod("POST");
        request.setParameter("demographicNo", String.valueOf(patient));
        request.setParameter("drugId", String.valueOf(drugId));
        request.setParameter("reason", "adverse reaction");
        request.setParameter("comment", "FAKE discontinued comment");
        request.getSession().setAttribute("user", "999998");
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(patient);
        bean.setProviderNo("999998");
        RxSessionBeanResolver.register(request.getSession(), bean);

        CaseManagementManager caseManagementManager = mock(CaseManagementManager.class);
        when(caseManagementManager.saveNoteSimpleReturnID(any(CaseManagementNote.class))).thenReturn(55L);
        WebApplicationContext webCtx = mock(WebApplicationContext.class);
        when(webCtx.getBean(CaseManagementManager.class)).thenReturn(caseManagementManager);

        try (var servlet = mockStatic(ServletActionContext.class);
             var loggedIn = mockStatic(LoggedInInfo.class);
             var contexts = mockStatic(WebApplicationContextUtils.class);
             var programs = mockConstruction(EctProgram.class,
                     (program, ctx) -> when(program.getProgram("999998")).thenReturn("1"));
             var documents = mockStatic(EDocUtil.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            servlet.when(ServletActionContext::getResponse).thenReturn(response);
            loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(login);
            contexts.when(() -> WebApplicationContextUtils.getRequiredWebApplicationContext(any())).thenReturn(webCtx);
            documents.when(EDocUtil::getDmsDateTimeAsDate).thenReturn(new Date());

            new RxDeleteRx2Action().Discontinue();

            assertThat(response.getStatus()).isEqualTo(200);
            ArgumentCaptor<CaseManagementNote> savedNote = ArgumentCaptor.forClass(CaseManagementNote.class);
            verify(caseManagementManager).saveNoteSimpleReturnID(savedNote.capture());
            assertThat(savedNote.getValue().getProviderNo()).isEqualTo("999998");
            assertThat(savedNote.getValue().getReporter_caisi_role()).isEqualTo("0");
            documents.verify(() -> EDocUtil.addCaseMgmtNoteLink(any()));
        }
    }
}
