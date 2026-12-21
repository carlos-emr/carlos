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
package io.github.carlos_emr.carlos.struts;

import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.appt.status.service.AppointmentStatusMgr;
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
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayAction;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEconsult2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayPregnancy2Action;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.NavBarDisplayDAO;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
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
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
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

    /**
     * Migrated classes whose sealed clean-room bytes no longer follow the #3043 constructor rule,
     * so the two sweeps below skip them and a dedicated test pins what they must still do.
     *
     * <p>{@link EctDisplayEconsult2Action} was rewritten by the Track 2 eReferral clean-room batches
     * 11b and 11c, and {@code scripts/ci/cleanroom/verify_provenance.py} fails a build whose copy of a
     * sealed file differs from its seal, so the class cannot be edited outside a sealed batch. Its
     * explicit constructor first runs {@link EctDisplayAction}'s no-arg constructor, which asks
     * {@link SpringUtils} for a {@link SecurityInfoManager}, and then replaces that with the injected
     * one; its no-arg constructor leaves the {@link ConsultationManager} unset until the first
     * {@code getInfo}. Both work under Spring, where every bean is there to be asked for, but neither
     * meets the sweeps' rule (no SpringUtils call with arguments; every collaborator set by the no-arg
     * constructor). Remove the entry once a sealed batch calls {@code super(securityInfoManager)} and
     * resolves the manager in the no-arg constructor.</p>
     */
    private static final Set<Class<?>> SEALED_CONTRACT_EXCEPTIONS = Set.of(EctDisplayEconsult2Action.class);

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
                SecurityInfoManager securityInfoManager) {
            super(issueDao, caseManagementNoteDao, secUserRoleDao, groupNoteDao,
                    demographicDao, cmeIssueNotesDao, billingONCHeader1Dao, noteService,
                    ticklerManager, caseManagementMgr, clientImageMgr, programMgr,
                    roleMgr, securityInfoManager);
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
                if (SEALED_CONTRACT_EXCEPTIONS.contains(clazz)) {
                    continue;
                }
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
            if (SEALED_CONTRACT_EXCEPTIONS.contains(clazz)) {
                continue;
            }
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
                if (SEALED_CONTRACT_EXCEPTIONS.contains(clazz)) {
                    continue;
                }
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
    void shouldListOnlyMigratedClasses_asSealedContractExceptions() {
        assertThat(SEALED_CONTRACT_EXCEPTIONS)
                .extracting(Class::getName)
                .isSubsetOf(Consolidated3043FieldShimRegressionUnitTest.MIGRATED_CLASS_NAMES);
    }

    @Test
    void shouldKeepInjectedCollaborators_whenEconsultPanelConstructedWithArguments() throws Exception {
        // The superclass's no-arg constructor may still ask SpringUtils; what was injected must win.
        SecurityInfoManager springSecurity = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, springSecurity);
        SecurityInfoManager injectedSecurity = mock(SecurityInfoManager.class);
        ConsultationManager injectedConsultations = mock(ConsultationManager.class);

        try (MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class)) {
            servletContext.when(ServletActionContext::getRequest).thenReturn(new MockHttpServletRequest());
            servletContext.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            EctDisplayEconsult2Action action = new EctDisplayEconsult2Action(injectedSecurity, injectedConsultations);

            assertThat(collaborator(action, EctDisplayEconsult2Action.class, SecurityInfoManager.class))
                    .isSameAs(injectedSecurity);
            assertThat(collaborator(action, EctDisplayEconsult2Action.class, ConsultationManager.class))
                    .isSameAs(injectedConsultations);
        }
        springUtilsMock.verify(() -> SpringUtils.getBean(ConsultationManager.class), never());
    }

    @Test
    void shouldUseSpringCollaborators_whenEconsultPanelConstructedWithNoArgs() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        ConsultationManager consultations = mock(ConsultationManager.class);
        registerMock(SecurityInfoManager.class, security);
        registerMock(ConsultationManager.class, consultations);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(security.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, "123")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(true);
        when(consultations.getEconsultDocuments(loggedInInfo, 123)).thenReturn(List.of());

        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = "123";

        try (MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class)) {
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());

            EctDisplayEconsult2Action action = new EctDisplayEconsult2Action();
            assertThat(collaborator(action, EctDisplayEconsult2Action.class, SecurityInfoManager.class))
                    .isSameAs(security);

            // The manager may be resolved at construction or on first use; either way it is Spring's.
            NavBarDisplayDAO panel = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, panel)).isTrue();
            assertThat(collaborator(action, EctDisplayEconsult2Action.class, ConsultationManager.class))
                    .isSameAs(consultations);
        }
        verify(security).isAllowedAccessToPatientRecord(loggedInInfo, 123);
        verify(consultations).getEconsultDocuments(loggedInInfo, 123);
    }

    private static Object collaborator(Object instance, Class<?> clazz, Class<?> type) throws IllegalAccessException {
        Field field = Consolidated3043FieldShimRegressionUnitTest.findDeclaredCollaboratorField(clazz, type);
        assertThat(field).as("%s field of type %s", clazz.getSimpleName(), type.getSimpleName()).isNotNull();
        field.setAccessible(true);
        return field.get(instance);
    }

    @Test
    void shouldPropagateMissingAppointmentStatusManager_whenSpringBeanIsUnavailable() {
        registerMock(SecurityInfoManager.class, mock(SecurityInfoManager.class));
        var missing = new NoSuchBeanDefinitionException(AppointmentStatusMgr.class);
        springUtilsMock.when(() -> SpringUtils.getBean(AppointmentStatusMgr.class)).thenThrow(missing);

        assertThatThrownBy(AppointmentStatus2Action::new).isSameAs(missing);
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
                    mock(ProgramManager.class),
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
