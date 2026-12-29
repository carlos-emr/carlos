/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

import java.util.HashMap;
import java.util.Map;

/**
 * Favorite failures must not be reported as successful prescription staging or editing.
 * @since 2026-09-27
 */
@Tag("unit")
@Tag("prescription")
class RxFavoriteFailureUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final RxSessionBean bean = mock(RxSessionBean.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private MockedStatic<LoggedInInfo> loginContext;

    @BeforeEach
    void setUpFavoriteRequest() {
        registerMock(SecurityInfoManager.class, security);
        loginContext = mockStatic(LoggedInInfo.class);
        loginContext.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(login);
        when(security.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(bean.getProviderNo()).thenReturn("999998");
        when(bean.getDemographicNo()).thenReturn(1);
        request.setParameter("demographicNo", "1");
        request.setParameter("repeat", "0");
        request.setMethod("POST");
        request.setParameter("favoriteId", "42");
        request.setParameter("randomId", "77");
        RxSessionBeanResolver.register(request.getSession(), bean);
    }

    @AfterEach
    void closeFavoriteRequest() {
        loginContext.close();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectEditWithoutLookup_whenPrescriptionUpdatePrivilegeIsMissing(boolean ajax) {
        when(security.hasPrivilege(login, "_rx", "u", null)).thenReturn(false);
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            var action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", "42");
            form.put("repeat", "0");

            if (ajax) request.setParameter("method", "ajaxEditFavorite");
            assertThatThrownBy(() -> PageRequests.answer(action, security, request, response, Forms.of(RxUpdateFavoriteForm.class, form)))
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_rx)");
            assertThat(data.constructed()).isEmpty();
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    private String useFavorite(boolean ajax, String id) throws Exception {
        RxUseFavoriteController action = newController(RxUseFavoriteController.class);
        request.setParameter("favoriteId", id);
        if (ajax) request.setParameter("parameterValue", "useFav2");
        return PageRequests.answer(action, security, request, response, id);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnNotFoundWithoutStaging_whenFavoriteWasDeleted(boolean ajax) throws Exception {
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThat(useFavorite(ajax, "42")).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(404);
            verify(data.constructed().getFirst()).getFavorite(42);
            verifyNoMoreInteractions(data.constructed().getFirst());
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnBadRequestWithoutLookup_whenFavoriteIdentifierIsInvalid(boolean ajax) throws Exception {
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThat(useFavorite(ajax, "-1")).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(400);
            data.constructed().forEach(mock -> verifyNoInteractions(mock));
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "bad", "-1", "2147483648"})
    void shouldGenerateSafeCardKey_whenRandomIdentifierIsInvalid(String randomId) throws Exception {
        request.setParameter("randomId", randomId);
        when(bean.acceptOrNextStashKey(randomId, RxStashIds.DEFAULT_BOUND)).thenReturn(99L);
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getProviderNo()).thenReturn("999998");
        var prescription = mock(RxPrescriptionData.Prescription.class);
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) -> {
            when(mock.getFavorite(42)).thenReturn(favorite);
            when(mock.newPrescription("999998", 1, favorite)).thenReturn(prescription);
        }); var _ = mockStatic(RxUtil.class)) {
            assertThat(useFavorite(true, "42")).isEqualTo("useFav2");
            assertThat(response.getStatus()).isEqualTo(200);
            verify(prescription).setRandomId(99L);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnServerErrorWithoutSuccessResult_whenFavoriteLookupFails(boolean ajax) throws Exception {
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenThrow(new IllegalStateException("fixture failure")))) {
            assertThat(useFavorite(ajax, "42")).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(data.constructed()).hasSize(1);
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "false, 3, 2, 10, dose-range", "true, 3, 2, 10, dose-range",
            "false, 1, 1, 20, dispensing", "true, 1, 1, 20, dispensing"
    })
    void shouldLeaveTheStashUntouched_whenAnOwnedFavoriteHasConflictingInstructions(
            boolean ajax, float minimum, float maximum, String writtenQuantity, String review) throws Exception {
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getProviderNo()).thenReturn("999998");
        when(favorite.getTakeMin()).thenReturn(minimum);
        when(favorite.getTakeMax()).thenReturn(maximum);
        when(favorite.getQuantity()).thenReturn("10");
        when(favorite.getUnitName()).thenReturn("tablets");
        when(favorite.getSpecial()).thenReturn("Synthetic medicine\nTake as directed\nQty:" + writtenQuantity + " tablets Repeats:0");
        when(bean.getProviderNo()).thenReturn("999998");
        when(bean.getDemographicNo()).thenReturn(1);
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) -> {
            when(mock.getFavorite(42)).thenReturn(favorite);
            when(mock.newPrescription("999998", 1, favorite)).thenCallRealMethod();
        })) {
            assertThat(useFavorite(ajax, "42")).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo(review);
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
            verify(bean, org.mockito.Mockito.never()).setStashIndex(org.mockito.ArgumentMatchers.anyInt());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveSuccessfulStaging_whenFavoriteExists(boolean ajax) throws Exception {
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getProviderNo()).thenReturn("999998");
        when(bean.acceptOrNextStashKey("77", RxStashIds.DEFAULT_BOUND)).thenReturn(77L);
        var prescription = mock(RxPrescriptionData.Prescription.class);
        when(bean.getProviderNo()).thenReturn("999998");
        when(bean.getDemographicNo()).thenReturn(1);
        when(bean.addStashItem(login, prescription)).thenReturn(3);
        when(bean.getStashItem(3)).thenReturn(prescription);
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) -> {
            when(mock.getFavorite(42)).thenReturn(favorite);
            when(mock.newPrescription("999998", 1, favorite)).thenReturn(prescription);
        }); var util = mockStatic(RxUtil.class)) {
            util.when(() -> RxUtil.trimSpecial(prescription)).thenReturn("Synthetic instructions");
            assertThat(useFavorite(ajax, "42")).isEqualTo(ajax ? "useFav2" : "success");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(data.constructed()).hasSize(2);
            verify(prescription).setSpecial("Synthetic instructions");
            verify(bean).addStashItem(login, prescription);
            verify(bean).setStashIndex(3);
            if (ajax) verify(prescription).setRandomId(77L);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnNotFoundBeforeEditing_whenFavoriteWasDeleted(boolean ajax) throws Exception {
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            var action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", "42");
            form.put("repeat", "0");
            assertThat(ajax ? action.ajaxEditFavorite(request, response) : action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(404);
            verify(data.constructed().getFirst()).getFavorite(42);
            verifyNoMoreInteractions(data.constructed().getFirst());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnBadRequestBeforeEditing_whenFavoriteIdentifierIsInvalid(boolean ajax) throws Exception {
        request.setParameter("favoriteId", "bad");
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            var action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", "bad");
            assertThat(ajax ? action.ajaxEditFavorite(request, response) : action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(data.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnForbiddenWithoutLookup_whenPrescriptionAccessIsDenied(boolean ajax) throws Exception {
        when(security.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(false);
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThatThrownBy(() -> useFavorite(ajax, "42")).isInstanceOf(SecurityException.class);
            assertThat(data.constructed()).isEmpty();
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturnConflictWithoutLookup_whenPrescriptionSessionIsMissing(boolean ajax) throws Exception {
        request.getSession().invalidate();
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThat(useFavorite(ajax, "42")).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(data.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldRejectUnsupportedMethods_beforeEditingFavorite(String method) throws Exception {
        request.setMethod(method);
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            var action = newController(RxUpdateFavoriteController.class);
            assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, Map.of()))).isEqualTo(PageSupport.NONE);
            response.setCommitted(false);
            response.reset();
            assertThat(action.ajaxEditFavorite(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(data.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldOpenFavoriteEditor_whenNoEditWasRequested(String method) throws Exception {
        request.setMethod(method);
        request.removeParameter("favoriteId");
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThat(newController(io.github.carlos_emr.carlos.prescript.gate.ViewEditFavoritesController.class).execute(request)).isEqualTo("success");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(data.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRejectForeignFavorite_beforeApplyingEdits(boolean ajax) throws Exception {
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getProviderNo()).thenReturn("999997");
        when(bean.getProviderNo()).thenReturn("999998");
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenReturn(favorite))) {
            var action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", "42");
            form.put("repeat", "0");
            assertThat(ajax ? action.ajaxEditFavorite(request, response) : action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(403);
            verify(favorite).getProviderNo();
            verifyNoMoreInteractions(favorite);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldEditOwnFavorite_whenNoPatientWorkspaceIsOpen(boolean ajax) throws Exception {
        request.getSession().invalidate();
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getFavoriteName()).thenReturn("Synthetic favorite");
        when(favorite.getQuantity()).thenReturn("100");
        when(favorite.getUnitName()).thenReturn("mL");
        request.setParameter("quantity", "2 bottles");
        when(favorite.getProviderNo()).thenReturn("999998");
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenReturn(favorite))) {
            var action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", "42");
            form.put("quantity", "2 bottles");
            form.put("repeat", "0");
            form.put("takeMin", "1");
            form.put("takeMax", "1");
            assertThat(ajax ? action.ajaxEditFavorite(request, response) : action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(ajax ? "none" : "success");
            assertThat(response.getStatus()).isEqualTo(ajax ? 204 : 200);
            var writes = org.mockito.Mockito.inOrder(favorite);
            writes.verify(favorite).setQuantity("2");
            writes.verify(favorite).setUnitName("bottles");
            writes.verify(favorite).Save();
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"true", "false"})
    void shouldApplyExplicitDispensingFlag_whenSavingOwnFavorite(String flag) throws Exception {
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getFavoriteName()).thenReturn("Synthetic favorite");
        when(favorite.getProviderNo()).thenReturn("999998");
        when(bean.getProviderNo()).thenReturn("999998");
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        request.setParameter("repeat", "0");
        for (String field : new String[] {"nosubs", "prn", "customInstr"}) request.setParameter(field, "false");
        if (flag != null) request.setParameter("dispenseInternal", flag);
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenReturn(favorite))) {
            assertThat(newController(RxUpdateFavoriteController.class).ajaxEditFavorite(request, response)).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(204);
            assertThat(response.getContentAsByteArray()).isEmpty();
            if (flag == null) verify(favorite, org.mockito.Mockito.never()).setDispenseInternal(any());
            else verify(favorite).setDispenseInternal("true".equals(flag));
            verify(favorite).Save();
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "false, name", "true, name", "false, frequency", "true, frequency", "false, durationUnit", "true, durationUnit"
    })
    void shouldRefuseUnrepresentableFavoriteEdit_beforeSaving(boolean ajax, String field) throws Exception {
        var favorite = mock(RxPrescriptionData.Favorite.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        org.mockito.Mockito.doReturn("999998").when(favorite).getProviderNo();
        favorite.setFavoriteName("Original title");
        var action = newController(RxUpdateFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("favoriteId", "42");
        form.put("repeat", "0");
        form.put("takeMin", "1");
        form.put("takeMax", "1");
        form.put("duration", "7");
        request.setParameter("repeat", "0");
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        request.setParameter("duration", "7");
        if ("name".equals(field)) {
            form.put("favoriteName", " ");
            request.setParameter("favoriteName", " ");
        } else if ("frequency".equals(field)) {
            String tooLong = "x".repeat(121);
            form.put("frequencyCode", tooLong);
            request.setParameter("frequencyCode", tooLong);
        } else {
            form.put("durationUnit", "DD");
            request.setParameter("durationUnit", "DD");
        }
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenReturn(favorite))) {
            assertThat(ajax ? action.ajaxEditFavorite(request, response) : action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo("none");
            assertThat(response.getStatus()).isEqualTo(400);
            verify(favorite, org.mockito.Mockito.never()).Save();
        }
    }

    @Test
    void shouldNotPublishNoContent_whenFavoriteSaveFails() {
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getFavoriteName()).thenReturn("Synthetic favorite");
        when(favorite.getProviderNo()).thenReturn("999998");
        when(bean.getProviderNo()).thenReturn("999998");
        when(favorite.Save()).thenThrow(new IllegalStateException("fixture persistence failure"));
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        request.setParameter("repeat", "0");
        for (String field : new String[] {"nosubs", "prn", "customInstr"}) request.setParameter(field, "false");
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenReturn(favorite))) {
            assertThatThrownBy(() -> newController(RxUpdateFavoriteController.class).ajaxEditFavorite(request, response))
                    .isInstanceOf(IllegalStateException.class);
            assertThat(response.getStatus()).isNotEqualTo(204);
            verify(favorite).Save();
        }
    }

    @Test
    void shouldRejectMissingFavorite_beforeCreatingAnEmptyPrescription() {
        assertThatThrownBy(() -> new RxPrescriptionData().newPrescription("999998", 1,
                (RxPrescriptionData.Favorite) null)).isInstanceOf(IllegalArgumentException.class);
    }
}
