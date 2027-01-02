/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** The addresses for the favourite drugs of a prescriber, answered by the page servlet with the mocks of a test. */
final class FavoritePages {

    static final String CARDS = "/WEB-INF/jsp/rx/prescribe.jsp";

    private FavoritePages() {
    }

    static MockHttpServletResponse send(MockHttpServletRequest request, String address) throws Exception {
        if (address.endsWith("/addFavorite")) {
            return send(request, address, RxAddFavoriteController.class);
        }
        return address.endsWith("/stageFavorite") ? send(request, address, RxUseFavoriteController.class)
                : send(request, address, RxEditFavoritesController.class);
    }

    private static <T> MockHttpServletResponse send(MockHttpServletRequest request, String address, Class<T> type)
            throws Exception {
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath(address);
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + address);
        RxFavoriteService favorites = new RxFavoriteService(registered(FavoriteDao.class));
        try (var pages = PageServletFixture.with(registered(SecurityInfoManager.class), type,
                () -> type == RxEditFavoritesController.class
                        ? newController(type, favorites, org.mockito.Mockito.mock(RxEditFavoritesViewModelAssembler.class))
                        : newController(type, favorites))) {
            return pages.send(request);
        }
    }
}
