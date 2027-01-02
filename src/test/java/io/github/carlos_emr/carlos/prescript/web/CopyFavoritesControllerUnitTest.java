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
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.FavoritesDao;
import io.github.carlos_emr.carlos.commn.dao.FavoritesPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Favorites;
import io.github.carlos_emr.carlos.managers.RxFavoriteCopyService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;


/** Conditional mutation guard adapted from Copilot's PR #2478; reads remain GET-compatible. */
@Tag("unit")
@Tag("prescription")
@Tag("security")
@DisplayName("CopyFavoritesController method contract")
class CopyFavoritesControllerUnitTest extends CarlosUnitTestBase {
    private MockedStatic<LoggedInInfo> sessionInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager security;
    private FavoritesDao favoritesDao;
    private FavoritesPrivilegeDao privilegeDao;

    private void send(String address) throws Exception {
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath(address);
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + address);
        try (var pages = PageServletFixture.with(security, CopyFavoritesController.class,
                () -> new CopyFavoritesController(new RxFavoriteCopyService(favoritesDao, privilegeDao),
                        mock(CopyFavoritesViewModelAssembler.class)))) {
            response = pages.send(request);
        }
    }

    private void copy() throws Exception {
        send("/rx/copySelectedFavorites");
    }

    private void share(String choice) throws Exception {
        request.setMethod("POST");
        request.setParameter("rb_share", choice);
        send("/rx/saveFavoriteSharing");
    }

    private void open() throws Exception {
        send("/rx/copyFavorite");
    }

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "");
        security = mock(SecurityInfoManager.class);
        favoritesDao = mock(FavoritesDao.class);
        privilegeDao = mock(FavoritesPrivilegeDao.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(true);
        sessionInfo = mockStatic(LoggedInInfo.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        sessionInfo.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        sessionInfo.close();
    }

    @ParameterizedTest
    @CsvSource({"GET,saveFavoriteSharing", "HEAD,saveFavoriteSharing", "GET,copySelectedFavorites", "HEAD,copySelectedFavorites"})
    @DisplayName("should refuse GET and HEAD writes before any favourite or privilege DAO access")
    void shouldRejectMutation_whenMethodIsGetOrHead(String httpMethod, String operation) throws Exception {
        copyRequest();
        request.setMethod(httpMethod);
        request.setParameter("rb_share", "1");

        send("/rx/" + operation);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(favoritesDao, privilegeDao);
    }

    @Test
    @DisplayName("should render the favourite selection page through GET without writing")
    void shouldRenderReadView_whenMethodIsGet() throws Exception {
        request.setMethod("GET");
        request.setParameter("ddl_provider", "999997");
        publicSource();

        open();
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/CopyFavorites2.jsp");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("copyProviderNo")).isEqualTo("999997");
        verify(favoritesDao).findByProviderNo("999997");
        verify(favoritesDao, never()).persist(any());
        verify(privilegeDao, never()).setFavoritesPrivilege(any(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    @DisplayName("should store the sharing choice and return to the page of the patient")
    void shouldUpdateSharing_whenMethodIsPost(String directory) throws Exception {
        request.setParameter("demographicNo", "1001");
        request.setParameter("userProviderNo", "999998");
        request.setParameter("rb_share", "1");

        send("/" + directory + "/saveFavoriteSharing");

        verify(privilegeDao).setFavoritesPrivilege("999998", true, false);
        verifyNoInteractions(favoritesDao);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/" + directory + "/copyFavorite?demographicNo=1001");
    }

    @ParameterizedTest
    @CsvSource({
            "rx, 999997, &ddl_provider=999997",
            "carlosrx, 999997, &ddl_provider=999997",
            "rx, '   ', ''",
            "carlosrx, '   ', ''"
    })
    @DisplayName("should preserve a chosen provider and omit a blank one after saving sharing preference")
    void shouldPreserveChosenProvider_whenSavingSharingPreference(String directory, String source,
            String expectedProviderQuery) throws Exception {
        request.setParameter("demographicNo", "1001");
        request.setParameter("userProviderNo", "999998");
        request.setParameter("rb_share", "1");
        request.setParameter("ddl_provider", source);

        send("/" + directory + "/saveFavoriteSharing");

        verify(privilegeDao).setFavoritesPrivilege("999998", true, false);
        verifyNoInteractions(favoritesDao);
        assertThat(response.getRedirectedUrl()).isEqualTo(
                "/carlos/" + directory + "/copyFavorite?demographicNo=1001" + expectedProviderQuery);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"2", "true"})
    @DisplayName("should refuse a sharing choice that the page does not offer")
    void shouldKeepSharing_whenTheChoiceIsUnknown(String choice) throws Exception {
        share(choice);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(privilegeDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    @DisplayName("should copy the selected favourite through the existing POST workflow")
    void shouldCopyFavorite_whenMethodIsPost(String directory) throws Exception {
        copyRequest();
        request.setParameter("providerNo", "999998");
        request.setParameter("demographicNo", "1001");
        Favorites source = favorite(7, "999997");
        publicSource();

        send("/" + directory + "/copySelectedFavorites");

        verify(favoritesDao).persist(argThat(model -> model instanceof Favorites copy && copy != source
                && copy.getId() == null && "999998".equals(copy.getProviderNo())));
        assertThat(response.getRedirectedUrl()).isEqualTo(
                "/carlos/" + directory + "/copyFavorite?demographicNo=1001&ddl_provider=999997&copied=1");
        verify(privilegeDao, never()).setFavoritesPrivilege(any(), org.mockito.ArgumentMatchers.anyBoolean(),
                org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    @DisplayName("should carry the dispensing flag onto the copy instead of resetting it")
    void shouldCarryDispensingFlag_whenFavoriteIsCopied() throws Exception {
        copyRequest();
        Favorites source = favorite(7, "999997");
        source.setDispenseInternal(true);
        publicSource();

        copy();
        verify(favoritesDao).persist(argThat(model -> model instanceof Favorites copy && copy != source
                && copy.isDispenseInternal()));
    }

    private void publicSource() {
        var privilege = new io.github.carlos_emr.carlos.commn.model.FavoritesPrivilege();
        privilege.setProviderNo("999997");
        privilege.setOpenToPublic(true);
        when(privilegeDao.findByProviderNo("999997")).thenReturn(privilege);
    }

    private Favorites favorite(int id, String owner) {
        Favorites value = new Favorites();
        value.setId(id);
        value.setProviderNo(owner);
        when(favoritesDao.find((Object) Integer.valueOf(id))).thenReturn(value);
        return value;
    }

    private void copyRequest() {
        request.setParameter("ddl_provider", "999997");
        request.setParameter("favoriteIds", "7");
    }

    @ParameterizedTest
    @CsvSource({"saveFavoriteSharing,userProviderNo", "saveFavoriteSharing,providerNo", "copySelectedFavorites,userProviderNo",
            "copySelectedFavorites,providerNo"})
    @DisplayName("should refuse a forged destination before changing anyone's favourites or sharing")
    void shouldRejectForeignDestination_whenHiddenProviderIsTampered(String operation, String parameter) throws Exception {
        copyRequest();
        request.setParameter(parameter, "999996");
        request.setParameter("rb_share", "1");

        send("/rx/" + operation);

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(favoritesDao, privilegeDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    @DisplayName("should refuse private sources before reading or copying their favourites")
    void shouldRejectPrivateSource_whenSharingIsMissingOrRevoked(String method) throws Exception {
        copyRequest();
        request.setMethod(method);
        var privilege = new io.github.carlos_emr.carlos.commn.model.FavoritesPrivilege();
        privilege.setProviderNo("999997");
        privilege.setOpenToPublic(false);
        when(privilegeDao.findByProviderNo("999997")).thenReturn(privilege);

        send("GET".equals(method) ? "/rx/copyFavorite" : "/rx/copySelectedFavorites");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("copyFavorites")).isNull();
        verifyNoInteractions(favoritesDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"foreign", "missing", "null-owner"})
    @DisplayName("should validate every selected favourite before writing any copy")
    void shouldRejectWholeSelection_whenLaterFavoriteDoesNotBelongToSource(String invalid) throws Exception {
        copyRequest();
        publicSource();
        favorite(7, "999997");
        request.addParameter("favoriteIds", "8");
        if (!"missing".equals(invalid)) favorite(8, "foreign".equals(invalid) ? "999996" : null);

        copy();
        assertThat(response.getStatus()).isEqualTo("missing".equals(invalid) ? 404 : 403);
        verify(favoritesDao, never()).persist(any());
        assertThat(request.getAttribute("copiedFavoritesCount")).isNull();
    }

    @Test
    @DisplayName("should refuse an excessive selection before loading favourites")
    void shouldRejectSelection_whenItIsExcessive() throws Exception {
        copyRequest();
        publicSource();
        request.setParameter("favoriteIds", java.util.stream.IntStream.rangeClosed(1, 10_001).mapToObj(String::valueOf)
                .toArray(String[]::new));

        copy();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(favoritesDao);
    }

    @Test
    @DisplayName("should copy a repeated selected ID only once")
    void shouldCopyOnce_whenSelectedIdsAreRepeated() throws Exception {
        copyRequest();
        publicSource();
        favorite(7, "999997");
        request.addParameter("favoriteIds", "7");

        copy();
        verify(favoritesDao).persist(any());
        assertThat(response.getRedirectedUrl()).endsWith("&copied=1");
    }

    @Test
    @DisplayName("should report an unconfirmed copy explicitly instead of showing success")
    void shouldReportIncompleteCopy_whenLaterPersistFails() throws Exception {
        copyRequest();
        publicSource();
        favorite(7, "999997");
        favorite(8, "999997");
        request.addParameter("favoriteIds", "8");
        java.util.concurrent.atomic.AtomicInteger writes = new java.util.concurrent.atomic.AtomicInteger();
        doAnswer(invocation -> {
            if (writes.incrementAndGet() == 2) throw new IllegalStateException("database unavailable");
            return null;
        }).when(favoritesDao).persist(any());

        copy();
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getRedirectedUrl()).isNull();
        verify(favoritesDao, times(2)).persist(any());
    }

    @Test
    @DisplayName("should report sharing persistence failure without confirming success")
    void shouldReportSharingFailure_whenPreferenceWriteFails() throws Exception {
        doThrow(new IllegalStateException("database unavailable")).when(privilegeDao)
                .setFavoritesPrivilege("999998", true, false);

        share("1");

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getRedirectedUrl()).isNull();
        verifyNoInteractions(favoritesDao);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid", "2147483648", "1.5"})
    @DisplayName("should refuse malformed selected IDs before loading or copying favourites")
    void shouldRejectMalformedSelection_whenFavoriteIdIsInvalid(String id) throws Exception {
        copyRequest();
        publicSource();
        if (id == null) request.removeParameter("favoriteIds");
        else request.setParameter("favoriteIds", id);

        copy();
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(favoritesDao);
    }

    @Test
    @DisplayName("should reject a missing source sharing record before reading its favourites")
    void shouldRejectMissingSharing_whenSourceHasNoPrivilegeRecord() throws Exception {
        copyRequest();

        copy();
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(favoritesDao);
    }

    @Test
    @DisplayName("should refuse a session without an authenticated provider identity")
    void shouldRejectUnauthenticatedProvider_whenSessionIdentityIsMissing() throws Exception {
        copyRequest();
        sessionInfo.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(null);

        copy();

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(favoritesDao, privilegeDao);
    }

    @Test
    @DisplayName("should preserve self-copy without requiring public sharing")
    void shouldAllowOwnSource_whenFavoritesArePrivate() throws Exception {
        copyRequest();
        request.setParameter("ddl_provider", "999998");
        favorite(7, "999998");

        copy();
        verify(favoritesDao).persist(argThat(model -> model instanceof Favorites copy
                && "999998".equals(copy.getProviderNo())));
    }

    @Test
    @DisplayName("should refuse the complete batch when a later favourite lookup fails")
    void shouldAvoidPartialCopy_whenLookupFails() throws Exception {
        copyRequest();
        publicSource();
        favorite(7, "999997");
        request.addParameter("favoriteIds", "8");
        when(favoritesDao.find((Object) Integer.valueOf(8))).thenThrow(new IllegalStateException("database unavailable"));

        copy();
        assertThat(response.getStatus()).isEqualTo(500);
        verify(favoritesDao, never()).persist(any());
    }

    @Test
    @DisplayName("should show how many were copied when the page is opened afterwards, and copy nothing")
    void shouldShowTheCount_afterCopying() throws Exception {
        request.setMethod("GET");
        request.setParameter("ddl_provider", "999997");
        request.setParameter("copied", "2");
        publicSource();

        open();

        assertThat(request.getAttribute("copiedFavoritesCount")).isEqualTo(2);
        verify(favoritesDao, never()).persist(any());
    }
}
