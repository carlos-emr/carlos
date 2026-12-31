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
package io.github.carlos_emr.carlos.provider.web;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderViewPersister;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ProviderViewController}.
 *
 * @since 2026-12-04
 */
@DisplayName("ProviderViewController unit tests")
@Tag("unit")
@Tag("provider")
@Tag("security")
class ProviderViewControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProviderViewPersister views = mock(ProviderViewPersister.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ProviderViewController.class,
            () -> new ProviderViewController(views));

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    /** What the list of ticklers sends, with fields that a sender could add. */
    private MockHttpServletRequest form(String method) {
        MockHttpServletRequest form = pages.signedIn(method, "/saveWorkView");
        form.getSession().setAttribute("userrole", "doctor");
        form.setParameter("method", "save");
        form.setParameter("view_name", View.TICKLER_VIEW);
        form.setParameter("userrole", "spoofed_role");
        form.setParameter("providerno", "000001");
        form.setParameter("CSRF-TOKEN", "token123");
        form.setParameter("extraArbitraryKey", "<script>alert(1)</script>");
        form.setParameter("ticklerview", "C");
        form.setParameter("providerview", "999998");
        form.setParameter("assignedTo", "all");
        return form;
    }

    @Test
    void shouldSaveTheKnownSettings_forTheUserAndTheRoleOfTheSession() throws Exception {
        assertThat(pages.send(form("POST")).getStatus()).isEqualTo(200);

        verify(views).save(View.TICKLER_VIEW, "doctor", "999998",
                Map.of("ticklerview", "C", "providerview", "999998", "assignedTo", "all"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "arbitrary_view"})
    void shouldAnswerBadRequest_forAnotherView(String view) throws Exception {
        MockHttpServletRequest form = form("POST");
        form.removeParameter("view_name");
        if (view != null) {
            form.setParameter("view_name", view);
        }

        assertThat(pages.send(form).getStatus()).isEqualTo(400);
        verifyNoInteractions(views);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = " ")
    void shouldAnswerBadRequest_whenTheSessionHasNoRole(String role) throws Exception {
        MockHttpServletRequest form = form("POST");
        form.getSession().setAttribute("userrole", role);

        assertThat(pages.send(form).getStatus()).isEqualTo(400);
        verifyNoInteractions(views);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    void shouldSaveNothing_whenItIsNoPost(String method) throws Exception {
        assertThat(pages.send(form(method)).getStatus()).isEqualTo(405);
        verifyNoInteractions(views);
    }

    @Test
    void shouldSaveNothing_withoutTheRight() throws Exception {
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);

        assertThat(pages.send(form("POST")).getStatus()).isEqualTo(403);
        verifyNoInteractions(views);
    }
}
