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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDeletedDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementTypeDeleted;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Pins the action that deletes measurement types ({@code encounter/oscarMeasurements/DeleteMeasurementTypes},
 * posted by the Display Measurement Types page): the POST-only answer that comes first, the
 * {@code _admin} write OR {@code _admin.measurements} write check that comes second, and the delete
 * itself, which for each ticked type removes every group link carrying the type's display name,
 * archives the type's definition in the deleted-types table and removes the type, then refreshes the
 * shared measurement-type catalogue.
 *
 * <p>This class pins the action as it is, FAKE data only. Not pinned: the transaction around the
 * loop (the action has none; a failure part way keeps what was already deleted, which one test
 * shows). The action never touches patients' recorded measurements, so a recorded measurement of a
 * deleted type is left in place with no type definition; that is stated here, not asserted, because
 * the action has no collaborator for it. The route's GET/HEAD refusal in front of the action is
 * covered by {@code HttpMethodGuardFilterUnitTest}.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Delete measurement types action: method, privilege, delete and archive")
class EctDeleteMeasurementTypes2ActionUnitTest {

    private static final Set<String> BOTH = Set.of("_admin", "_admin.measurements");

    /** One request, the mocked collaborators and the static mocks the action reads when it is built. */
    private static final class Scenario implements AutoCloseable {
        final MockHttpServletRequest request = new MockHttpServletRequest();
        final MockHttpServletResponse response = new MockHttpServletResponse();
        final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        final MeasurementTypeDao typeDao = mock(MeasurementTypeDao.class);
        final MeasurementGroupDao groupDao = mock(MeasurementGroupDao.class);
        final MeasurementTypeDeletedDao deletedDao = mock(MeasurementTypeDeletedDao.class);
        final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        final MeasurementTypes catalogue = mock(MeasurementTypes.class);
        final MockedStatic<ServletActionContext> servletContext = mockStatic(ServletActionContext.class);
        final MockedStatic<SpringUtils> springUtils = mockStatic(SpringUtils.class);
        final MockedStatic<LoggedInInfo> loggedInInfoStatic = mockStatic(LoggedInInfo.class);
        final MockedStatic<MeasurementTypes> measurementTypes = mockStatic(MeasurementTypes.class);

        Scenario(String method) {
            request.setMethod(method);
            servletContext.when(ServletActionContext::getRequest).thenReturn(request);
            servletContext.when(ServletActionContext::getResponse).thenReturn(response);
            springUtils.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(securityInfoManager);
            springUtils.when(() -> SpringUtils.getBean(MeasurementTypeDao.class)).thenReturn(typeDao);
            springUtils.when(() -> SpringUtils.getBean(MeasurementGroupDao.class)).thenReturn(groupDao);
            springUtils.when(() -> SpringUtils.getBean(MeasurementTypeDeletedDao.class)).thenReturn(deletedDao);
            loggedInInfoStatic.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            measurementTypes.when(MeasurementTypes::getInstance).thenReturn(catalogue);
        }

        /** Only the one object and right is granted; every other question is answered no. */
        void grantOnly(String object, String right) {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> object.equals(call.getArgument(1)) && right.equals(call.getArgument(2)));
        }

        /** Every object and right is granted except write on the two objects the action accepts. */
        void grantEverythingButTheTwoWriteRights() {
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), isNull()))
                    .thenAnswer(call -> !(BOTH.contains(call.<String>getArgument(1)) && "w".equals(call.getArgument(2))));
        }

        MeasurementType type(int id, String type, String displayName, String description, String instruction,
                             String validation) {
            MeasurementType t = mock(MeasurementType.class);
            when(t.getId()).thenReturn(id);
            when(t.getType()).thenReturn(type);
            when(t.getTypeDisplayName()).thenReturn(displayName);
            when(t.getTypeDescription()).thenReturn(description);
            when(t.getMeasuringInstruction()).thenReturn(instruction);
            when(t.getValidation()).thenReturn(validation);
            when(typeDao.find(id)).thenReturn(t);
            return t;
        }

        MeasurementGroup group(int id, String displayName) {
            MeasurementGroup g = new MeasurementGroup();
            g.setId(id);
            g.setTypeDisplayName(displayName);
            return g;
        }

        @Override
        public void close() {
            measurementTypes.close();
            loggedInInfoStatic.close();
            springUtils.close();
            servletContext.close();
        }
    }

    // ---- method ----

    @ParameterizedTest(name = "{0} is answered 405 with Allow: POST before any right is asked")
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "OPTIONS", "post"})
    @DisplayName("should answer 405 and touch nothing when the method is not exactly POST")
    void shouldAnswer405BeforeThePrivilege_whenTheMethodIsNotExactlyPost(String method) throws Exception {
        try (Scenario scenario = new Scenario(method)) {
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11"});

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            // sendError, not setStatus: the answer is committed.
            assertThat(scenario.response.isCommitted()).isTrue();
            verifyNoInteractions(scenario.securityInfoManager, scenario.typeDao, scenario.groupDao,
                    scenario.deletedDao, scenario.catalogue);
        }
    }

    // ---- privilege ----

    @Test
    @DisplayName("should refuse naming _admin.measurements and touch nothing when nothing is granted")
    void shouldRefuseNamingAdminMeasurements_whenNothingIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_none", "w");
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11"});

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.measurements)");
            verifyNoInteractions(scenario.typeDao, scenario.groupDao, scenario.deletedDao, scenario.catalogue);
        }
    }

    @Test
    @DisplayName("should admit a caller granted only _admin write, asking it with the signed-in user and no patient")
    void shouldAdmit_whenOnlyAdminWriteIsGranted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");

            String result = new EctDeleteMeasurementTypes2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_admin", "w", null);
        }
    }

    @Test
    @DisplayName("should admit a caller granted only _admin.measurements write, asking it with the signed-in user and no patient")
    void shouldAdmit_whenOnlyAdminMeasurementsWriteIsGranted() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.measurements", "w");

            String result = new EctDeleteMeasurementTypes2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, "_admin.measurements", "w", null);
        }
    }

    @ParameterizedTest(name = "only {0} read is not enough")
    @ValueSource(strings = {"_admin", "_admin.measurements"})
    @DisplayName("should refuse a caller granted only the read right of one of the two objects")
    void shouldRefuse_whenOnlyAReadRightIsGranted(String object) {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly(object, "r");
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11"});

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.measurements)");
            verifyNoInteractions(scenario.typeDao, scenario.groupDao, scenario.deletedDao, scenario.catalogue);
        }
    }

    @Test
    @DisplayName("should refuse a caller granted every right but write on the two objects")
    void shouldRefuse_whenEveryRightButTheTwoWriteRightsIsGranted() {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantEverythingButTheTwoWriteRights();
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11"});

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.measurements)");
            verifyNoInteractions(scenario.typeDao, scenario.groupDao, scenario.deletedDao, scenario.catalogue);
        }
    }

    // ---- delete ----

    @Test
    @DisplayName("should remove the group links, archive the definition, remove the type and refresh the catalogue, in that order")
    void shouldRemoveLinksArchiveThenRemoveTheType_whenOneTypeIsTicked() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            scenario.type(11, "FAKE-BP", "Fake blood pressure", "Fake description", "Fake instruction", "3");
            when(scenario.groupDao.findByTypeDisplayName("Fake blood pressure"))
                    .thenReturn(List.of(scenario.group(1, "Fake blood pressure"), scenario.group(2, "Fake blood pressure")));
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11"});
            Date before = new Date();

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<MeasurementTypeDeleted> archived = ArgumentCaptor.forClass(MeasurementTypeDeleted.class);
            InOrder order = inOrder(scenario.groupDao, scenario.deletedDao, scenario.typeDao, scenario.catalogue);
            order.verify(scenario.groupDao).remove((Object) 1);
            order.verify(scenario.groupDao).remove((Object) 2);
            order.verify(scenario.deletedDao).persist(archived.capture());
            order.verify(scenario.typeDao).remove((Object) 11);
            order.verify(scenario.catalogue).reInit();
            MeasurementTypeDeleted row = archived.getValue();
            assertThat(row.getType()).isEqualTo("FAKE-BP");
            assertThat(row.getTypeDisplayName()).isEqualTo("Fake blood pressure");
            assertThat(row.getTypeDescription()).isEqualTo("Fake description");
            assertThat(row.getMeasuringInstruction()).isEqualTo("Fake instruction");
            assertThat(row.getValidation()).isEqualTo("3");
            assertThat(row.getDateDeleted()).isBetween(before, new Date(), true, true);
        }
    }

    @Test
    @DisplayName("should archive and remove each ticked type in turn and refresh the catalogue once")
    void shouldDeleteEachTickedType_andRefreshOnce() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin.measurements", "w");
            scenario.type(11, "FAKE-BP", "Fake blood pressure", "d1", "i1", "1");
            scenario.type(12, "FAKE-WT", "Fake weight", "d2", "i2", "2");
            when(scenario.groupDao.findByTypeDisplayName("Fake blood pressure"))
                    .thenReturn(List.of(scenario.group(1, "Fake blood pressure")));
            when(scenario.groupDao.findByTypeDisplayName("Fake weight"))
                    .thenReturn(List.of(scenario.group(5, "Fake weight")));
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11", "12"});

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            ArgumentCaptor<MeasurementTypeDeleted> archived = ArgumentCaptor.forClass(MeasurementTypeDeleted.class);
            verify(scenario.deletedDao, times(2)).persist(archived.capture());
            assertThat(archived.getAllValues()).extracting(MeasurementTypeDeleted::getType)
                    .containsExactly("FAKE-BP", "FAKE-WT");
            InOrder order = inOrder(scenario.groupDao, scenario.typeDao);
            order.verify(scenario.groupDao).remove((Object) 1);
            order.verify(scenario.typeDao).remove((Object) 11);
            order.verify(scenario.groupDao).remove((Object) 5);
            order.verify(scenario.typeDao).remove((Object) 12);
            verify(scenario.catalogue, times(1)).reInit();
        }
    }

    @Test
    @DisplayName("should look the group links up by the display name only and leave other names alone")
    void shouldLookTheLinksUpByDisplayName_only() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            scenario.type(11, "FAKE-BP", "Fake blood pressure", "d", "i", "1");
            when(scenario.groupDao.findByTypeDisplayName("Fake blood pressure")).thenReturn(List.of());
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11"});

            action.execute();

            verify(scenario.groupDao).findByTypeDisplayName("Fake blood pressure");
            verify(scenario.groupDao, never()).findByTypeDisplayName("FAKE-BP");
            verify(scenario.groupDao, never()).remove(any(Object.class));
            verify(scenario.deletedDao).persist(any(MeasurementTypeDeleted.class));
            verify(scenario.typeDao).remove((Object) 11);
        }
    }

    @Test
    @DisplayName("should archive null definition fields as null")
    void shouldArchiveNullFieldsAsNull_whenTheTypeHasNone() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            scenario.type(11, "FAKE-BP", "Fake blood pressure", null, null, null);
            when(scenario.groupDao.findByTypeDisplayName("Fake blood pressure")).thenReturn(new ArrayList<>());
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11"});

            action.execute();

            ArgumentCaptor<MeasurementTypeDeleted> archived = ArgumentCaptor.forClass(MeasurementTypeDeleted.class);
            verify(scenario.deletedDao).persist(archived.capture());
            assertThat(archived.getValue().getTypeDescription()).isNull();
            assertThat(archived.getValue().getMeasuringInstruction()).isNull();
            assertThat(archived.getValue().getValidation()).isNull();
        }
    }

    @Test
    @DisplayName("should skip an unknown type id and still delete the others")
    void shouldSkipTheUnknownId_andDeleteTheOthers() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            when(scenario.typeDao.find(404)).thenReturn(null);
            scenario.type(11, "FAKE-BP", "Fake blood pressure", "d", "i", "1");
            when(scenario.groupDao.findByTypeDisplayName("Fake blood pressure")).thenReturn(List.of());
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"404", "11"});

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verify(scenario.typeDao, never()).remove((Object) 404);
            verify(scenario.typeDao).remove((Object) 11);
            verify(scenario.deletedDao, times(1)).persist(any(MeasurementTypeDeleted.class));
            verify(scenario.catalogue).reInit();
        }
    }

    @Test
    @DisplayName("should delete nothing but still refresh the catalogue when no type is ticked")
    void shouldDeleteNothingAndRefresh_whenNoTypeIsTicked() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");

            String result = new EctDeleteMeasurementTypes2Action().execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verifyNoInteractions(scenario.typeDao, scenario.groupDao, scenario.deletedDao);
            verify(scenario.catalogue).reInit();
        }
    }

    @Test
    @DisplayName("should delete nothing but still refresh the catalogue when the ticked list is empty")
    void shouldDeleteNothingAndRefresh_whenTheTickedListIsEmpty() throws Exception {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[0]);

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            verifyNoInteractions(scenario.typeDao, scenario.groupDao, scenario.deletedDao);
            verify(scenario.catalogue).reInit();
        }
    }

    @ParameterizedTest(name = "a second id \"{0}\" is not a number: the first type stays deleted and the catalogue is not refreshed")
    @ValueSource(strings = {"", "abc", " 12", "1.5"})
    @DisplayName("should throw a number format exception part way and keep what was already deleted")
    void shouldKeepTheFirstDeletion_whenALaterIdIsNotAnInteger(String bad) {
        try (Scenario scenario = new Scenario("POST")) {
            scenario.grantOnly("_admin", "w");
            scenario.type(11, "FAKE-BP", "Fake blood pressure", "d", "i", "1");
            when(scenario.groupDao.findByTypeDisplayName("Fake blood pressure")).thenReturn(List.of());
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            action.setDeleteCheckbox(new String[] {"11", bad});

            assertThatThrownBy(action::execute).isInstanceOf(NumberFormatException.class);
            verify(scenario.typeDao).remove((Object) 11);
            verify(scenario.catalogue, never()).reInit();
        }
    }

    @Test
    @DisplayName("should hand back the ticked ids it was given")
    void shouldReturnTheTickedIds_thatWereSet() {
        try (Scenario scenario = new Scenario("POST")) {
            EctDeleteMeasurementTypes2Action action = new EctDeleteMeasurementTypes2Action();
            assertThat(action.getDeleteCheckbox()).isNull();

            action.setDeleteCheckbox(new String[] {"11", "12"});

            assertThat(action.getDeleteCheckbox()).containsExactly("11", "12");
        }
    }

    @Test
    @DisplayName("should let Struts bind the ticked ids because the setter carries @StrutsParameter")
    void shouldBindTheTickedIds_becauseTheSetterIsAnnotated() throws Exception {
        Method setter = EctDeleteMeasurementTypes2Action.class.getMethod("setDeleteCheckbox",
                String[].class);

        assertThat(setter.isAnnotationPresent(StrutsParameter.class)).isTrue();
    }
}
