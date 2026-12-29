/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.availability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.Privilege;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("Access to the forms of a chart")
class FormAccessUnitTest {
    private static final Registration.Access AUTHOR = new Registration.Access(List.of(), Set.of(), true);
    private final FakeForms site = new FakeForms();

    private FormAccess.Chart rights() {
        return site.access().chart(site.user, FakeForms.CHART);
    }

    private static FormPlan plan(Registration.Access access) {
        return FakeForms.plan("one", "m-one", null, access);
    }

    @Test
    void shouldRefuseEverything_withoutAUserOrPatient() {
        assertThat(site.access().chart(null, FakeForms.CHART).readable(Registration.FORM)).isFalse();
        assertThat(site.access().chart(site.user, 0).readable(Registration.FORM)).isFalse();
        assertThat(site.access().chart(site.user, 0).mayWrite(plan(FakeForms.FREE), null)).isFalse();
    }

    @Test
    void shouldNeedWriteRights_toSave() {
        assertThat(rights().mayWrite(plan(null), null)).isTrue();
        site.grants.remove("_form:w");
        assertThat(rights().readable(Registration.FORM)).isTrue();
        assertThat(rights().mayWrite(plan(null), null)).isFalse();
    }

    @Test
    void shouldAskOnlyForTheRightsThatThePackageNames_whenReadingAndWriting() {
        FormPlan access = plan(new Registration.Access(List.of(new Privilege("_fakeRead", true, false), new Privilege("_fakeWrite", false, true)), Set.of(), false));
        assertThat(rights().mayRead(access, "101")).isFalse();
        site.grants.add("_fakeRead:r");
        assertThat(rights().mayRead(access, "101")).isTrue();
        assertThat(rights().mayWrite(access, "101")).isFalse();
        site.grants.add("_fakeWrite:w");
        assertThat(rights().mayWrite(access, "101")).isTrue();
    }

    @ParameterizedTest
    @CsvSource(value = {"101,101,true", "101,000101,true", "000101,101,true", "101,102,false", "101,1010,false", "101,' ',false", "101,NULL,false",
            "0,000,true", "a01,01,false", "-1,1,false"}, nullValues = "NULL")
    void shouldCompareAuthors_withoutLeadingZeros(String own, String author, boolean expected) {
        site.user.setLoggedInProvider(new Provider(own));
        assertThat(rights().mayRead(plan(AUTHOR), author)).isEqualTo(expected);
        assertThat(rights().mayRead(new HistorySource.Access(List.of(), Set.of(), true), Registration.FORM, author)).isEqualTo(expected);
    }

    @Test
    void shouldAllowANewRecord_whenTheFormBelongsToItsAuthor() {
        assertThat(rights().mayWrite(plan(AUTHOR), null)).isTrue();
        assertThat(rights().mayWrite(plan(AUTHOR), "102")).isFalse();
        assertThat(rights().mayList(plan(AUTHOR))).isTrue();
    }

    /** The other right opens its own forms and no more, and the usual one does not open those. */
    @ParameterizedTest
    @CsvSource({"_form", "_billing"})
    void shouldOpenOnlyTheForms_ofTheRightThatTheUserHas(String own) {
        String other = Registration.RIGHTS.stream().filter(right -> !right.equals(own)).findFirst().orElseThrow();
        site.grants.removeAll(Set.of("_form:r", "_form:w"));
        site.grants.add(own + ":r");
        FormPlan mine = site.installFor(own, "mine", null);
        FormPlan foreign = site.installFor(other, "foreign", null);
        assertThat(rights().readable(own)).isTrue();
        assertThat(rights().readable(other)).isFalse();
        assertThat(rights().mayRead(mine, "101")).isTrue();
        assertThat(rights().mayWrite(mine, null)).isFalse();
        site.grants.add(own + ":w");
        assertThat(rights().writable(own)).isTrue();
        assertThat(rights().mayWrite(mine, null)).isTrue();
        assertThat(rights().mayList(foreign)).isFalse();
        assertThat(rights().mayRead(foreign, "101")).isFalse();
        assertThat(rights().mayWrite(foreign, null)).isFalse();
        assertThat(rights().mayList(FakeForms.OPEN, other)).isFalse();
        assertThat(rights().mayRead(FakeForms.OPEN, own, "101")).isTrue();
        site.grants.remove("_demographic:r");
        assertThat(rights().readable(own)).isFalse();
    }

    /** The chart was not opened for the sake of a form of billing, so only the usual right locks the session. */
    @Test
    void shouldAskForTheOtherRights_withoutLockingTheSession() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        assertThat(FormAccess.mayOpenSome(security, site.user, "7")).isFalse();
        when(security.hasPrivilegeReadOnly(site.user, "_billing", "r", "7")).thenReturn(true);
        assertThat(FormAccess.mayOpenSome(security, site.user, "7")).isTrue();
        verify(security, never()).hasPrivilege(any(), eq("_billing"), any(), any(String.class));
        verify(security, times(2)).hasPrivilege(site.user, "_form", "r", "7");
    }

    /** Only an explicit exclusion denies: nobody has to have a grant on the object. */
    @ParameterizedTest
    @CsvSource({"_fakeBlock,101,o,false", "_fakeBlock,_all,o,false", "_fakeBlock$7,101,o,false", "_fakeBlock$8,101,o,true", "_fakeBlock,102,o,true",
            "_fakeBlock,101,r,true", "_other,101,o,true"})
    void shouldDenyExcludedUsers_only(String object, String who, String right, boolean expected) {
        site.privileges.add(new PrivilegeRow(object, who, right, 0));
        assertThat(rights().mayList(plan(new Registration.Access(List.of(), Set.of("_fakeBlock"), false)))).isEqualTo(expected);
        assertThat(rights().mayList(new HistorySource.Access(List.of(), Set.of("_fakeBlock"), false), Registration.FORM)).isEqualTo(expected);
    }
}
