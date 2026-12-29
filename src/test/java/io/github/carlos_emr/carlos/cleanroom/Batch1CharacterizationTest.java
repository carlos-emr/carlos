/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.admin.gate.ViewClinicNbrManage2Action;
import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DemographicExtKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Date;
import java.util.Optional;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.stereotype.Repository;

/**
 * Pure black-box characterization tests for Track 1 Batch 1 external Tier A/B contracts.
 *
 * @since 2026-12-18
 */
@DisplayName("Track 1 Batch 1 Clean-Room Characterization")
@Tag("unit")
@Tag("cleanroom")
class Batch1CharacterizationTest extends CarlosUnitTestBase {

    @Nested
    @DisplayName("DemographicExtKey external enum contract")
    class DemographicExtKeyContract {

        @Test
        void shouldExposeActiveDemographicExtKeyConstants_whenValuesEnumerated() {
            assertThat(DemographicExtKey.values())
                    .containsExactlyInAnyOrder(
                            DemographicExtKey.MIDWIFE,
                            DemographicExtKey.NURSE,
                            DemographicExtKey.RESIDENT);
        }

        @ParameterizedTest
        @CsvSource({
            "MIDWIFE, midwife",
            "NURSE, nurse",
            "RESIDENT, resident"
        })
        void shouldReturnExactDatabaseKey_forActiveEnumConstants(String constantName, String expectedKey) {
            DemographicExtKey key = DemographicExtKey.valueOf(constantName);
            assertThat(key.getKey()).isEqualTo(expectedKey);
        }
    }

    @Nested
    @DisplayName("EReferAttachmentDataDao & EReferAttachmentDataDaoImpl Tier B contracts")
    class EReferAttachmentDataDaoContract {

        @Test
        void shouldPreserveExactEReferAttachmentDataDaoInterfaceSignatures_forExternalCallers()
                throws NoSuchMethodException {
            assertThat(EReferAttachmentDataDao.class.isInterface()).isTrue();
            assertThat(AbstractDao.class.isAssignableFrom(EReferAttachmentDataDao.class)).isTrue();

            Method getRecent = EReferAttachmentDataDao.class.getMethod(
                    "getRecentByDocumentId", Integer.class, String.class, Integer.class, Date.class);
            assertThat(getRecent.getReturnType()).isEqualTo(EReferAttachmentData.class);

            Method removeFromPending = EReferAttachmentDataDao.class.getMethod(
                    "removeFromPendingQueue", EReferAttachmentData.class);
            assertThat(removeFromPending.getReturnType()).isEqualTo(void.class);

            Method removeRecent = EReferAttachmentDataDao.class.getMethod(
                    "removeRecentByDocumentId", int.class, String.class, int.class, Date.class);
            assertThat(removeRecent.getReturnType()).isEqualTo(int.class);
        }

        @Test
        void shouldRemainNonFinalSpringRepositoryBean_forCglibConcreteInjection() throws NoSuchMethodException {
            assertThat(Modifier.isFinal(EReferAttachmentDataDaoImpl.class.getModifiers())).isFalse();
            assertThat(EReferAttachmentDataDaoImpl.class.isAnnotationPresent(Repository.class)).isTrue();
            assertThat(AbstractDaoImpl.class.isAssignableFrom(EReferAttachmentDataDaoImpl.class)).isTrue();
            assertThat(EReferAttachmentDataDao.class.isAssignableFrom(EReferAttachmentDataDaoImpl.class)).isTrue();
            assertThat(EReferAttachmentDataDaoImpl.class.getConstructor()).isNotNull();
        }

        @Test
        void shouldRejectInvalidPendingAttachmentScope_whenRemoveRecentCalledWithBadArguments() {
            EReferAttachmentDataDaoImpl dao = new EReferAttachmentDataDaoImpl();
            Date now = new Date();

            assertThatThrownBy(() -> dao.removeRecentByDocumentId(0, "DOC", 10, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(-1, "DOC", 10, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "DOC", 0, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, " ", 10, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, null, 10, now))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> dao.removeRecentByDocumentId(5, "DOC", 10, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("ClinicNbr entity, DAO interface & admin gate contract")
    class ClinicNbrContract {

        @Test
        void shouldMapClinicNbrTableAndExposeExternalGetters_whenEntityCreated() throws NoSuchMethodException {
            assertThat(ClinicNbr.class.isAnnotationPresent(Entity.class)).isTrue();
            assertThat(AbstractModel.class.isAssignableFrom(ClinicNbr.class)).isTrue();
            Table table = ClinicNbr.class.getAnnotation(Table.class);
            assertThat(table).isNotNull();
            assertThat(table.name()).isEqualTo("clinic_nbr");

            assertThat(ClinicNbr.class.getMethod("getId").getReturnType()).isEqualTo(Integer.class);
            assertThat(ClinicNbr.class.getMethod("getNbrString").getReturnType()).isEqualTo(String.class);
            assertThat(ClinicNbr.class.getMethod("getNbrValue").getReturnType()).isEqualTo(String.class);

            ClinicNbr nbr = new ClinicNbr();
            assertThat(nbr.getId()).isNull();
            assertThat(nbr.getNbrString()).isNull();
            assertThat(nbr.getNbrValue()).isNull();
        }

        @Test
        void shouldPreserveExactClinicNbrDaoInterfaceSignatures_forExternalCallers() throws NoSuchMethodException {
            assertThat(ClinicNbrDao.class.isInterface()).isTrue();
            assertThat(AbstractDao.class.isAssignableFrom(ClinicNbrDao.class)).isTrue();

            Method addEntry = ClinicNbrDao.class.getMethod("addEntry", String.class, String.class);
            assertThat(addEntry.getReturnType()).isEqualTo(int.class);

            Method findAll = ClinicNbrDao.class.getMethod("findAll");
            assertThat(findAll.getReturnType()).isEqualTo(ArrayList.class);

            Method removeEntry = ClinicNbrDao.class.getMethod("removeEntry", Integer.class);
            assertThat(removeEntry.getReturnType()).isEqualTo(Integer.class);
        }

        @Test
        void shouldEnforceAdminReadPrivilege_whenViewingClinicNbrManagePage() throws Exception {
            SecurityInfoManager security = mock(SecurityInfoManager.class);
            ClinicNbrDao clinicNbrDao = mock(ClinicNbrDao.class);
            LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/ViewClinicNbrManage");
            registerMock(SecurityInfoManager.class, security);
            registerMock(ClinicNbrDao.class, clinicNbrDao);
            when(security.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("r"), isNull())).thenReturn(false);

            try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
                 MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
                servletMock.when(ServletActionContext::getRequest).thenReturn(request);
                loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                        .thenReturn(loggedInInfo);

                ViewClinicNbrManage2Action action = instantiateViewClinicNbrManage(security, clinicNbrDao);
                assertThatThrownBy(action::execute)
                        .isInstanceOf(SecurityException.class)
                        .hasMessageContaining("_admin");
            }
        }
    }

    @Nested
    @DisplayName("External Tier A Struts action route contracts")
    class StrutsRouteContracts {

        @Test
        void shouldResolveOntarioMohStrutsActions_fromStrutsBillingXml() throws Exception {
            Optional<String> lreportAction = StrutsActionDispatchTestHarness.resolveActionClass(
                    "struts-billing.xml", "billing/CA/ON/billingLreport");
            Optional<String> moveMohAction = StrutsActionDispatchTestHarness.resolveActionClass(
                    "struts-billing.xml", "billing/CA/ON/moveMOHFiles");
            Optional<String> clinicNbrViewAction = StrutsActionDispatchTestHarness.resolveActionClass(
                    "struts-admin.xml", "admin/ViewClinicNbrManage");

            assertThat(lreportAction).isPresent();
            assertThat(moveMohAction).isPresent();
            assertThat(clinicNbrViewAction).isPresent();
        }
    }

    private static ViewClinicNbrManage2Action instantiateViewClinicNbrManage(
            SecurityInfoManager security, ClinicNbrDao clinicNbrDao) throws Exception {
        Constructor<?>[] publicConstructors = ViewClinicNbrManage2Action.class.getConstructors();
        assertThat(publicConstructors)
                .as("ViewClinicNbrManage2Action must declare a public constructor")
                .isNotEmpty();

        Constructor<?> selected = null;
        for (Constructor<?> ctor : publicConstructors) {
            for (Class<?> paramType : ctor.getParameterTypes()) {
                if (paramType == SecurityInfoManager.class) {
                    if (selected == null || ctor.getParameterCount() > selected.getParameterCount()) {
                        selected = ctor;
                    }
                    break;
                }
            }
        }
        if (selected == null) {
            for (Constructor<?> ctor : publicConstructors) {
                if (ctor.getParameterCount() == 0) {
                    selected = ctor;
                    break;
                }
            }
        }
        if (selected == null) {
            selected = publicConstructors[0];
        }

        Class<?>[] paramTypes = selected.getParameterTypes();
        Object[] args = new Object[paramTypes.length];
        for (int i = 0; i < paramTypes.length; i++) {
            if (paramTypes[i] == SecurityInfoManager.class) {
                args[i] = security;
            } else if (paramTypes[i] == ClinicNbrDao.class) {
                args[i] = clinicNbrDao;
            } else {
                args[i] = mock(paramTypes[i]);
            }
        }
        return (ViewClinicNbrManage2Action) selected.newInstance(args);
    }
}
