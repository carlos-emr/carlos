/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.carlosrx;

import io.github.carlos_emr.carlos.app.HttpMethodGuardFilter;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.util.WebUtils;

import java.util.Collections;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

class CarlosRxFilterUnitTest extends CarlosUnitTestBase {
    private final MockHttpSession session = new MockHttpSession();
    private final LoggedInInfo login = new LoggedInInfo();

    private MockHttpServletRequest request(String path, int patient) {
        var request = new MockHttpServletRequest("POST", "/carlos" + path);
        request.setServletPath(path);
        request.setContextPath("/carlos");
        request.setSession(session);
        request.setParameter("demographicNo", String.valueOf(patient));
        return request;
    }

    private HttpServletRequest enabledRequest(String path, int patient) throws Exception {
        var chain = new MockFilterChain();
        LoggedInInfo.setLoggedInInfoIntoSession(session, login);
        try (var resolver = mockStatic(RxPageResolver.class)) {
            resolver.when(() -> RxPageResolver.enabled(login)).thenReturn(true);
            new CarlosRxFilter().doFilter(request(path, patient), new MockHttpServletResponse(), chain);
        }
        return (HttpServletRequest) chain.getRequest();
    }

    @Test
    void shouldKeepDraftsAndReprintsSeparate_forTheSamePatientInBothModules() throws Exception {
        var legacy = request("/rx/choosePatient", 42);
        var oldDraft = RxSessionBeanResolver.activate(legacy, 42, "123");
        var oldPrint = RxReprintWorkspace.store(session, oldDraft, "Legacy");
        var modern = enabledRequest("/carlosrx/prescribe", 42);
        assertThat(RxSessionBeanResolver.resolveForWrite(modern)).isNull();
        assertThat(RxReprintWorkspace.find(modern.getSession(), 42)).isNull();

        var newDraft = RxSessionBeanResolver.activate(modern, 42, "123");
        assertThat(newDraft).isNotSameAs(oldDraft);
        var newPrint = RxReprintWorkspace.store(modern.getSession(), newDraft, "CARLOS Rx");
        var save = enabledRequest("/carlosrx/writeScriptSaveAllDrugs", 42);
        assertThat(RxSessionBeanResolver.resolveForWrite(save)).isSameAs(newDraft);
        assertThat(RxSessionBeanResolver.resolveForWrite(enabledRequest("/carlosrx/writeScriptSaveAllDrugs", 43))).isNull();
        assertThat(RxReprintWorkspace.find(enabledRequest("/carlosrx/createcustomedpdf", 42).getSession(false), 42))
                .isSameAs(newPrint);
        assertThat(RxSessionBeanResolver.resolveForWrite(legacy)).isSameAs(oldDraft);
        assertThat(RxReprintWorkspace.find(session, 42)).isSameAs(oldPrint);
        assertThat(CarlosRxFilter.route(legacy, "old", "new")).isEqualTo("old");
        assertThat(CarlosRxFilter.route(modern, "old", "new")).isEqualTo("new");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldProtectEditedRenewals_whenChangingDisplayInOtherWorkspace(boolean stageInModern) throws Exception {
        var legacy = request("/rx/choosePatient", 42);
        var modern = enabledRequest("/carlosrx/prescribe", 42);
        var source = RxSessionBeanResolver.activate(stageInModern ? modern : legacy, 42, "123");
        var card = new RxPrescriptionData.Prescription(0, "123", 42);
        card.setDrugReferenceId(77);
        card.setSourceRowVersion(3L);
        source.getStashList().add(card);
        var other = stageInModern ? legacy : modern;
        var updates = new java.util.ArrayList<String>();
        assertThat(RxProfileUpdate.applyUnlessStaged(other.getSession(), 42, Set.of(77),
                () -> updates.add("hide"))).isFalse();
        assertThat(RxSessionBeanResolver.resolve(other)).isNull();
        var otherDraft = RxSessionBeanResolver.activate(other, 42, "123");
        otherDraft.getStashList().add(new RxPrescriptionData.Prescription(0, "123", 42));
        assertThat(RxProfileUpdate.applyUnlessStaged(other.getSession(), 42, Set.of(78, 77),
                () -> updates.add("swap"))).isFalse();
        assertThat(RxProfileUpdate.applyUnlessStaged(other.getSession(), 42, Set.of(78),
                () -> updates.add("unrelated"))).isTrue();
        assertThat(updates).containsExactly("unrelated");
        assertThat(source.getStashItem(0)).isSameAs(card);
        assertThat(otherDraft.getStashSize()).isOne();
    }

    @Test
    void shouldShareLoginAndSessionMutex_whileIsolatingModuleDraftKeys() throws Exception {
        session.setAttribute(WebUtils.SESSION_MUTEX_ATTRIBUTE, new Object());
        session.setAttribute("RX_ADDR", "first clinic");
        var modern = enabledRequest("/carlosrx/prescribe", 42);
        var view = modern.getSession();
        assertThat(view).isSameAs(modern.getSession(false));
        assertThat(view.getAttribute("RX_ADDR")).isNull();
        assertThat(Collections.list(view.getAttributeNames())).doesNotContain("RX_ADDR");
        view.setAttribute("RX_ADDR", "second clinic");
        assertThat(Collections.list(view.getAttributeNames())).containsOnlyOnce("RX_ADDR");
        assertThat(view.getAttribute("RX_ADDR")).isEqualTo("second clinic");
        view.removeAttribute("RX_ADDR");
        assertThat(session.getAttribute("RX_ADDR")).isEqualTo("first clinic");
        assertThat(LoggedInInfo.getLoggedInInfoFromSession(modern)).isSameAs(login);
        assertThat(WebUtils.getSessionMutex(view)).isSameAs(WebUtils.getSessionMutex(session));
        assertThat(view.getId()).isEqualTo(session.getId());
        assertThat(view.getServletContext()).isSameAs(session.getServletContext());
        assertThat(view.getCreationTime()).isEqualTo(session.getCreationTime());
        assertThat(view.getLastAccessedTime()).isEqualTo(session.getLastAccessedTime());
        assertThat(view.isNew()).isEqualTo(session.isNew());
        view.setMaxInactiveInterval(60);
        assertThat(view.getMaxInactiveInterval()).isEqualTo(60);
        view.invalidate();
        assertThat(modern.getSession(false)).isNull();
    }

    @Test
    void shouldRejectStalePostsWithoutChangingEitherDraft_afterOptOut() throws Exception {
        var oldDraft = RxSessionBeanResolver.activate(request("/rx/choosePatient", 42), 42, "123");
        var newDraft = RxSessionBeanResolver.activate(enabledRequest("/carlosrx/prescribe", 42), 42, "123");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        new CarlosRxFilter().doFilter(request("/carlosrx/writeScriptSaveAllDrugs", 42), response, chain);
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(chain.getRequest()).isNull();
        assertThat(RxSessionBeanResolver.find(session, 42)).isSameAs(oldDraft);
        assertThat(RxSessionBeanResolver.resolve(enabledRequest("/carlosrx/prescribe", 42))).isSameAs(newDraft);
    }

    @Test
    void shouldRequirePost_forFavouriteEdits() throws Exception {
        var guard = new HttpMethodGuardFilter();
        guard.init(new MockFilterConfig());
        var editing = request("/carlosrx/favoriteGroups", 42);
        editing.setMethod("GET");
        editing.setParameter("command", "rename");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        guard.doFilter(editing, response, chain);
        assertThat(chain.getRequest()).isNull();
        assertThat(response.getStatus()).isEqualTo(405);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/carlosrx/js/rx.js", "/carlosrx/workspace.css", "/carlosrx/img/rx.gif"})
    void shouldLeaveResourcesUnwrapped_whenServingStaticAssets(String path) throws Exception {
        var request = request(path, 42);
        var chain = new MockFilterChain();
        new CarlosRxFilter().doFilter(request, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isSameAs(request);
    }
}
