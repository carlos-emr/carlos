/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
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



/**
 * Favorite failures must not be reported as successful prescription staging or editing.
 * @since 2026-09-27
 */
@Tag("unit")
@Tag("prescription")
class RxFavoriteFailureUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private MockHttpServletResponse response = new MockHttpServletResponse();
    private final RxSessionBean bean = mock(RxSessionBean.class);
    private final LoggedInInfo login = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private MockedStatic<LoggedInInfo> loginContext;

    @BeforeEach
    void setUpFavoriteRequest() {
        registerMock(SecurityInfoManager.class, security);
        registerMock(FavoriteDao.class, mock(FavoriteDao.class));
        registerMock(RxPrescribeViewModelAssembler.class, mock(RxPrescribeViewModelAssembler.class));
        loginContext = mockStatic(LoggedInInfo.class);
        loginContext.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(jakarta.servlet.http.HttpServletRequest.class))).thenReturn(login);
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

    @Test
    void shouldRejectEditWithoutLookup_whenPrescriptionUpdatePrivilegeIsMissing() throws Exception {
        when(security.hasPrivilege(login, "_rx", "u", null)).thenReturn(false);
        try (var data = mockConstruction(RxPrescriptionData.class)) {

            edit();

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(data.constructed()).isEmpty();
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    /** @return the page that the browser gets, {@code null} if none */
    private String stage(String id) throws Exception {
        request.setParameter("favoriteId", id);
        response = FavoritePages.send(request, "/rx/stageFavorite");
        return response.getForwardedUrl();
    }

    private void edit() throws Exception {
        response = FavoritePages.send(request, "/rx/saveFavorite");
    }

    @Test
    void shouldReturnNotFoundWithoutStaging_whenFavoriteWasDeleted() throws Exception {
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThat(stage("42")).isNotEqualTo(FavoritePages.CARDS);
            assertThat(response.getStatus()).isEqualTo(404);
            verify(data.constructed().getFirst()).getFavorite(42);
            verifyNoMoreInteractions(data.constructed().getFirst());
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    @Test
    void shouldReturnBadRequestWithoutLookup_whenFavoriteIdentifierIsInvalid() throws Exception {
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThat(stage("bad")).isNotEqualTo(FavoritePages.CARDS);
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
            assertThat(stage("42")).isEqualTo(FavoritePages.CARDS);
            assertThat(response.getStatus()).isEqualTo(200);
            verify(prescription).setRandomId(99L);
        }
    }

    @Test
    void shouldReturnServerErrorWithoutSuccessResult_whenFavoriteLookupFails() throws Exception {
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenThrow(new IllegalStateException("fixture failure")))) {
            assertThat(stage("42")).isNotEqualTo(FavoritePages.CARDS);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(data.constructed()).hasSize(1);
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "3, 2, 10, dose-range", "1, 1, 20, dispensing"
    })
    void shouldLeaveTheStashUntouched_whenAnOwnedFavoriteHasConflictingInstructions(
            float minimum, float maximum, String writtenQuantity, String review) throws Exception {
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
            assertThat(stage("42")).isNotEqualTo(FavoritePages.CARDS);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo(review);
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
            verify(bean, org.mockito.Mockito.never()).setStashIndex(org.mockito.ArgumentMatchers.anyInt());
        }
    }

    @Test
    void shouldPreserveSuccessfulStaging_whenFavoriteExists() throws Exception {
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
            assertThat(stage("42")).isEqualTo(FavoritePages.CARDS);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(data.constructed()).hasSize(2);
            verify(prescription).setSpecial("Synthetic instructions");
            verify(bean).addStashItem(login, prescription);
            verify(bean).setStashIndex(3);
            verify(prescription).setRandomId(77L);
        }
    }

    @Test
    void shouldReturnNotFoundBeforeEditing_whenFavoriteWasDeleted() throws Exception {
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            edit();
            assertThat(response.getStatus()).isEqualTo(404);
            verify(data.constructed().getFirst()).getFavorite(42);
            verifyNoMoreInteractions(data.constructed().getFirst());
        }
    }

    @Test
    void shouldReturnBadRequestBeforeEditing_whenFavoriteIdentifierIsInvalid() throws Exception {
        request.setParameter("favoriteId", "bad");
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            edit();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(data.constructed()).isEmpty();
        }
    }

    @Test
    void shouldReturnForbiddenWithoutLookup_whenPrescriptionAccessIsDenied() throws Exception {
        when(security.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(false);
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThat(stage("42")).isNotEqualTo(FavoritePages.CARDS);
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(data.constructed()).isEmpty();
            verify(bean, org.mockito.Mockito.never()).addStashItem(any(), any());
        }
    }

    @Test
    void shouldReturnConflictWithoutLookup_whenPrescriptionSessionIsMissing() throws Exception {
        request.getSession().invalidate();
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            assertThat(stage("42")).isNotEqualTo(FavoritePages.CARDS);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(data.constructed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldRejectUnsupportedMethods_beforeEditingFavorite(String method) throws Exception {
        request.setMethod(method);
        try (var data = mockConstruction(RxPrescriptionData.class)) {
            edit();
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
            response = FavoritePages.send(request, "/rx/ViewEditFavorites2");
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/EditFavorites2.jsp");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(data.constructed()).isEmpty();
        }
    }

    @Test
    void shouldRejectForeignFavorite_beforeApplyingEdits() throws Exception {
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getProviderNo()).thenReturn("999997");
        when(bean.getProviderNo()).thenReturn("999998");
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenReturn(favorite))) {
            edit();
            assertThat(response.getStatus()).isEqualTo(403);
            verify(favorite).getProviderNo();
            verifyNoMoreInteractions(favorite);
        }
    }

    @Test
    void shouldEditOwnFavorite_whenNoPatientWorkspaceIsOpen() throws Exception {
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
            edit();
            assertThat(response.getStatus()).isEqualTo(204);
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
            edit();
            assertThat(response.getStatus()).isEqualTo(204);
            assertThat(response.getContentAsByteArray()).isEmpty();
            if (flag == null) verify(favorite, org.mockito.Mockito.never()).setDispenseInternal(any());
            else verify(favorite).setDispenseInternal("true".equals(flag));
            verify(favorite).Save();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "frequency", "durationUnit"})
    void shouldRefuseUnrepresentableFavoriteEdit_beforeSaving(String field) throws Exception {
        var favorite = mock(RxPrescriptionData.Favorite.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        org.mockito.Mockito.doReturn("999998").when(favorite).getProviderNo();
        favorite.setFavoriteName("Original title");
        request.setParameter("repeat", "0");
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        request.setParameter("duration", "7");
        if ("name".equals(field)) {
            request.setParameter("favoriteName", " ");
        } else if ("frequency".equals(field)) {
            request.setParameter("frequencyCode", "x".repeat(121));
        } else {
            request.setParameter("durationUnit", "DD");
        }
        try (var data = mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getFavorite(42)).thenReturn(favorite))) {
            edit();
            assertThat(response.getStatus()).isEqualTo(400);
            verify(favorite, org.mockito.Mockito.never()).Save();
        }
    }

    @Test
    void shouldNotPublishNoContent_whenFavoriteSaveFails() throws Exception {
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
            edit();
            assertThat(response.getStatus()).isEqualTo(500);
            verify(favorite).Save();
        }
    }

    @Test
    void shouldRejectMissingFavorite_beforeCreatingAnEmptyPrescription() {
        assertThatThrownBy(() -> new RxPrescriptionData().newPrescription("999998", 1,
                (RxPrescriptionData.Favorite) null)).isInstanceOf(IllegalArgumentException.class);
    }
}
