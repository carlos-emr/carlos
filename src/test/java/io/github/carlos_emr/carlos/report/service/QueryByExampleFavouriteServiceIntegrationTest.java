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
package io.github.carlos_emr.carlos.report.service;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportByExamplesFavoriteDao;
import io.github.carlos_emr.carlos.report.service.QueryByExampleFavouriteService.Favourite;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Tag("report")
@Tag("security")
@DisplayName("Favourites of Query by Example")
@Transactional
class QueryByExampleFavouriteServiceIntegrationTest extends CarlosTestBase {

    private static final String USER = "990101";
    private static final String OTHER = "990102";
    private static final String QUERY = "select demographic_no, last_name from demographic where last_name = 'O''Neil'";

    @Autowired
    private ReportByExamplesFavoriteDao stored;

    private QueryByExampleFavouriteService favourites;

    @BeforeEach
    void setUp() {
        favourites = new QueryByExampleFavouriteService(stored);
    }

    @Test
    void shouldKeepAQueryOnce_underEachName() {
        favourites.add(USER, "FAKE mine", QUERY);
        favourites.add(USER, "FAKE mine", QUERY);
        favourites.add(USER, "FAKE second", QUERY);
        favourites.add(OTHER, "FAKE other", QUERY);

        assertThat(favourites.all(USER)).extracting(Favourite::name).containsExactlyInAnyOrder("FAKE mine", "FAKE second");
        assertThat(favourites.all(USER)).extracting(Favourite::query).containsOnly(QUERY);
        assertThat(favourites.nameOf(OTHER, QUERY)).contains("FAKE other");
        assertThat(favourites.nameOf(OTHER, "select 1")).isEmpty();
    }

    @Test
    void shouldTakeOverTheSpelling_whenOnlyTheCaseDiffers() {
        int first = add(USER, "FAKE mine");

        favourites.add(USER, "FAKE Mine", QUERY);

        assertThat(favourites.all(USER)).containsExactly(new Favourite(first, "FAKE Mine", QUERY));
    }

    @Test
    void shouldKeepNothing_withoutAQuery() {
        favourites.add(USER, "FAKE empty", "");

        assertThat(favourites.all(USER)).isEmpty();
    }

    @Test
    void shouldChangeOnlyTheChosenFavourite_ofTheUser() {
        int changed = add(USER, "FAKE old name");
        add(USER, "FAKE stays");

        favourites.change(USER, changed, "FAKE new name", "select 2");

        assertThat(favourites.own(USER, changed)).isEqualTo(new Favourite(changed, "FAKE new name", "select 2"));
        assertThat(favourites.all(USER)).extracting(Favourite::name)
                .containsExactlyInAnyOrder("FAKE new name", "FAKE stays");
    }

    @Test
    void shouldKeepTheStoredQuery_whenTheEditorSendsNone() {
        int changed = add(USER, "FAKE old name");

        favourites.change(USER, changed, "FAKE new name", "");

        assertThat(favourites.own(USER, changed)).isEqualTo(new Favourite(changed, "FAKE new name", QUERY));
    }

    @Test
    void shouldDeleteOnlyTheChosenFavourite_ofTheUser() {
        int deleted = add(USER, "FAKE deleted");
        int kept = add(USER, "FAKE stays");

        favourites.delete(USER, deleted);

        assertThat(favourites.all(USER)).extracting(Favourite::id).containsExactly(kept);
    }

    @Test
    void shouldRefuse_forTheFavouriteOfAnotherUser() {
        int foreign = add(OTHER, "FAKE other");

        for (int id : new int[] {foreign, -1}) {
            assertRefused(() -> favourites.own(USER, id));
            assertRefused(() -> favourites.change(USER, id, "FAKE spoofed", "select 2"));
            assertRefused(() -> favourites.delete(USER, id));
        }
        assertThat(favourites.own(OTHER, foreign)).isEqualTo(new Favourite(foreign, "FAKE other", QUERY));
    }

    private static void assertRefused(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(SecurityException.class)
                .hasMessage("Favorite does not belong to the current provider");
    }

    private int add(String providerNo, String name) {
        favourites.add(providerNo, name, QUERY);
        return stored.findByEverything(providerNo, name, QUERY).get(0).getId();
    }
}
