/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.struts;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
import io.github.carlos_emr.carlos.appt.status.service.impl.AppointmentStatusMgrImpl;
import io.github.carlos_emr.carlos.appt.status.web.AppointmentStatus2Action;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementView2Action;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EpisodeDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancy2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.NavBarDisplayDAO;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.messenger.tld.MsgNewMessageTag;
import io.github.carlos_emr.carlos.prevention.gate.AbstractPreventionGate2Action;
import io.github.carlos_emr.carlos.schedule.service.ScheduleDateOverrideService;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies constructor injection binding and no-arg SpringUtils delegation across all 146 classes
 * migrated under issue #3043.
 *
 * @since 2026-12-04
 */
@DisplayName("Issue #3043 constructor injection unit tests")
@Tag("unit")
@Tag("fast")
class Consolidated3043ConstructorInjectionUnitTest extends CarlosUnitTestBase {

    private static final class TestPreventionGate2Action extends AbstractPreventionGate2Action {
        TestPreventionGate2Action() {
            super();
        }

        TestPreventionGate2Action(SecurityInfoManager securityInfoManager) {
            super(securityInfoManager);
        }

        @Override
        protected String privilegeType() {
            return "r";
        }
    }

    private static final class TestCaseManagementView2Action extends CaseManagementView2Action {
        TestCaseManagementView2Action(IssueDAO issueDao,
                CaseManagementNoteDAO caseManagementNoteDao,
                SecUserRoleDao secUserRoleDao,
                GroupNoteDao groupNoteDao,
                DemographicDao demographicDao,
                CaseManagementIssueNotesDao cmeIssueNotesDao,
                BillingONCHeader1Dao billingONCHeader1Dao,
                NoteService noteService,
                TicklerManager ticklerManager,
                CaseManagementManager caseManagementMgr,
                ClientImageManager clientImageMgr,
                RolesManager roleMgr,
                ProgramManager programMgr,
                AdmissionManager admissionMgr,
                SecurityInfoManager securityInfoManager) {
            super(issueDao, caseManagementNoteDao, secUserRoleDao, groupNoteDao,
                    demographicDao, cmeIssueNotesDao, billingONCHeader1Dao, noteService,
                    ticklerManager, caseManagementMgr, clientImageMgr, roleMgr,
                    programMgr, admissionMgr, securityInfoManager);
        }

        void callAddLocalIssues(String providerNo, ArrayList<io.github.carlos_emr.carlos.casemgmt.web.CheckBoxBean> list,
                Integer demographicNo, boolean hideInactiveIssues, Integer programId) {
            addLocalIssues(providerNo, list, demographicNo, hideInactiveIssues, programId);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldBindExplicitCollaborators_whenConstructedWithArguments() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class)) {
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);

            for (String className : Consolidated3043FieldShimRegressionUnitTest.MIGRATED_CLASS_NAMES) {
                Class<?> clazz = Class.forName(className);
                Object instance;
                Class<?>[] paramTypes;
                Object[] mocks;

                if (Modifier.isAbstract(clazz.getModifiers())) {
                    assertThat(clazz).isEqualTo(AbstractPreventionGate2Action.class);
                    SecurityInfoManager secMock = mock(SecurityInfoManager.class);
                    paramTypes = new Class<?>[]{SecurityInfoManager.class};
                    mocks = new Object[]{secMock};
                    instance = new TestPreventionGate2Action(secMock);
                } else {
                    Constructor<?> ctor = Consolidated3043FieldShimRegressionUnitTest.findParameterizedConstructor(clazz);
                    paramTypes = ctor.getParameterTypes();
                    mocks = new Object[paramTypes.length];
                    for (int i = 0; i < paramTypes.length; i++) {
                        mocks[i] = mock(paramTypes[i]);
                    }
                    instance = ctor.newInstance(mocks);
                }

                for (int i = 0; i < paramTypes.length; i++) {
                    Field field = Consolidated3043FieldShimRegressionUnitTest.findDeclaredCollaboratorField(clazz, paramTypes[i]);
                    assertThat(field).isNotNull();
                    field.setAccessible(true);
                    assertThat(field.get(instance))
                            .as("%s#%s", className, field.getName())
                            .isSameAs(mocks[i]);
                }

                if (instance instanceof AppointmentStatus2Action apptAction) {
                    assertThat(apptAction.getApptStatusMgr()).isSameAs(mocks[1]);
                }
            }
        }
        springUtilsMock.verifyNoInteractions();
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void shouldResolveCollaboratorsFromSpringUtils_whenConstructedWithNoArgs() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Map<Class<?>, Object> registry = new LinkedHashMap<>();

        for (String className : Consolidated3043FieldShimRegressionUnitTest.MIGRATED_CLASS_NAMES) {
            Class<?> clazz = Class.forName(className);
            Constructor<?> ctor = Consolidated3043FieldShimRegressionUnitTest.findParameterizedConstructor(clazz);
            for (Class<?> paramType : ctor.getParameterTypes()) {
                registry.computeIfAbsent(paramType, key -> {
                    Object m = mock(key);
                    registerMock((Class) key, m);
                    return m;
                });
            }
        }

        try (MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class)) {
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);

            for (String className : Consolidated3043FieldShimRegressionUnitTest.MIGRATED_CLASS_NAMES) {
                Class<?> clazz = Class.forName(className);
                Object instance;
                if (Modifier.isAbstract(clazz.getModifiers())) {
                    assertThat(clazz).isEqualTo(AbstractPreventionGate2Action.class);
                    instance = new TestPreventionGate2Action();
                } else {
                    Constructor<?> noArg = clazz.getDeclaredConstructor();
                    instance = noArg.newInstance();
                }

                if (instance instanceof MsgNewMessageTag tag) {
                    Field countField = MsgNewMessageTag.class.getDeclaredField("numNewMessages");
                    countField.setAccessible(true);
                    assertThat(countField.getInt(tag)).isZero();
                    Field demoCountField = MsgNewMessageTag.class.getDeclaredField("numNewDemographicMessages");
                    demoCountField.setAccessible(true);
                    assertThat(demoCountField.getInt(tag)).isZero();
                    continue;
                }

                Constructor<?> paramCtor = Consolidated3043FieldShimRegressionUnitTest.findParameterizedConstructor(clazz);
                for (Class<?> paramType : paramCtor.getParameterTypes()) {
                    if (instance instanceof io.github.carlos_emr.carlos.schedule.web.ScheduleDateSave2Action
                            && paramType.equals(ScheduleDateOverrideService.class)) {
                        continue;
                    }
                    Field field = Consolidated3043FieldShimRegressionUnitTest.findDeclaredCollaboratorField(clazz, paramType);
                    assertThat(field).isNotNull();
                    field.setAccessible(true);
                    assertThat(field.get(instance))
                            .as("%s#%s resolved from SpringUtils", className, field.getName())
                            .isSameAs(registry.get(paramType));
                }
            }
        }
    }

    @Test
    void shouldFallbackToDefaultAppointmentStatusMgrImpl_whenSpringBeanUnavailable() {
        SecurityInfoManager secMock = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, secMock);
        registerMock(AppointmentStatusMgr.class, null);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class)) {
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);

            AppointmentStatus2Action withNullBean = new AppointmentStatus2Action();
            assertThat(withNullBean.getApptStatusMgr()).isInstanceOf(AppointmentStatusMgrImpl.class);

            springUtilsMock.when(() -> SpringUtils.getBean(AppointmentStatusMgr.class))
                    .thenThrow(new NoSuchBeanDefinitionException(AppointmentStatusMgr.class));
            AppointmentStatus2Action withMissingBean = new AppointmentStatus2Action();
            assertThat(withMissingBean.getApptStatusMgr()).isInstanceOf(AppointmentStatusMgrImpl.class);
        }
    }

    @Test
    void shouldQueryCaseManagementMgr_whenAddingLocalIssuesInCaseManagementView2Action() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        CaseManagementManager caseManagementMgr = mock(CaseManagementManager.class);
        when(caseManagementMgr.getIssues(101, false)).thenReturn(List.of());
        when(caseManagementMgr.getIssues(101, null)).thenReturn(List.of());

        try (MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class)) {
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);

            TestCaseManagementView2Action action = new TestCaseManagementView2Action(
                    mock(IssueDAO.class), mock(CaseManagementNoteDAO.class),
                    mock(SecUserRoleDao.class), mock(GroupNoteDao.class),
                    mock(DemographicDao.class), mock(CaseManagementIssueNotesDao.class),
                    mock(BillingONCHeader1Dao.class), mock(NoteService.class),
                    mock(TicklerManager.class), caseManagementMgr,
                    mock(ClientImageManager.class), mock(RolesManager.class),
                    mock(ProgramManager.class), mock(AdmissionManager.class),
                    mock(SecurityInfoManager.class));

            action.callAddLocalIssues("999998", new ArrayList<>(), 101, true, 1);
            action.callAddLocalIssues("999998", new ArrayList<>(), 101, false, 1);
        }

        verify(caseManagementMgr).getIssues(101, false);
        verify(caseManagementMgr).getIssues(101, null);
        springUtilsMock.verifyNoInteractions();
    }

    @Test
    void shouldUseInjectedSecurityInfoManager_whenLoadingPregnancyPanel() {
        SecurityInfoManager secMock = mock(SecurityInfoManager.class);
        EpisodeDao episodeDao = mock(EpisodeDao.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(secMock.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setParameter("demographicNo", "123");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);

        try (MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class)) {
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);

            EctDisplayPregnancy2Action action = new EctDisplayPregnancy2Action(secMock, episodeDao);
            NavBarDisplayDAO panel = new NavBarDisplayDAO();
            boolean result = action.getInfo(new EctSessionBean(), request, panel);

            assertThat(result).isTrue();
            assertThat(panel.numItems()).isZero();
            verify(secMock).isAllowedAccessToPatientRecord(loggedInInfo, 123);
        }
        springUtilsMock.verifyNoInteractions();
    }
}
