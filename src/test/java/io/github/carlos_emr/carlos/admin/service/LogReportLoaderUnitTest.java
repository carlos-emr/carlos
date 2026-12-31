/*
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
package io.github.carlos_emr.carlos.admin.service;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.admin.service.LogReportLoader.Question;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.ReportProvider;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.Row;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The audit log for the report of the administrators")
@Tag("unit")
@Tag("admin")
@Tag("security")
class LogReportLoaderUnitTest extends CarlosUnitTestBase {

    private static final Date FROM = java.sql.Date.valueOf("2026-04-01");
    private static final Date UNTIL = java.sql.Date.valueOf("2026-04-20");

    private final OscarLogDao log = mock(OscarLogDao.class);
    private final ProviderDataDao providers = mock(ProviderDataDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final LogReportLoader loader = new LogReportLoader(log, providers, rights);
    private MockedStatic<IsPropertiesOn> features;

    @BeforeEach
    void setUp() {
        features = mockStatic(IsPropertiesOn.class);
        features.when(IsPropertiesOn::isMultisitesEnable).thenReturn(true);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
    }

    @AfterEach
    void tearDown() {
        features.close();
    }

    private static ProviderData provider(String number, String firstName, String lastName) {
        ProviderData provider = new ProviderData();
        provider.set(number);
        provider.setFirstName(firstName);
        provider.setLastName(lastName);
        return provider;
    }

    private void restrictToTheOwnSites(boolean restricted) {
        when(rights.hasPrivilege(user, "_site_access_privacy", "r", null)).thenReturn(restricted);
    }

    private List<Row> rowsOf(String provider, boolean logins) {
        return loader.rows(user, loader.providersFor(user), new Question(provider, logins, FROM, UNTIL));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSortTheProvidersIgnoringCapitals_withoutLeavingTheOwnSites(boolean restricted) {
        List<ProviderData> stored = List.of(
                provider("alice-z", "alice", "Zebra"),
                provider("bob-a", "Bob", "Able"),
                provider("alice-a", "Alice", "able"),
                provider("bob-z", "bob", "zebra"),
                provider("alice-null", "ALICE", null),
                provider("null-both", null, null),
                provider("null-first", null, "Z"),
                provider("equal-name", "aLiCe", "ABLE"));
        restrictToTheOwnSites(restricted);
        when(restricted ? providers.findByProviderSite("999998") : providers.findAllOrderByLastName()).thenReturn(stored);

        assertThat(loader.providersFor(user)).extracting(ReportProvider::number)
                .containsExactly("null-both", "null-first", "alice-null", "alice-a", "equal-name", "alice-z", "bob-a", "bob-z");

        if (restricted) {
            verify(providers, never()).findAllOrderByLastName();
        } else {
            verify(providers, never()).findByProviderSite(any());
        }
    }

    @Test
    void shouldReadTheLogOfAllProviders_whereTheClinicHasNoSites() {
        features.when(IsPropertiesOn::isMultisitesEnable).thenReturn(false);
        restrictToTheOwnSites(true);
        when(providers.findAllOrderByLastName()).thenReturn(List.of(provider("101", "FAKE", "Target")));

        assertThat(rowsOf(null, false)).isEmpty();

        verify(log).findForReport(FROM, UNTIL, "%", null, null);
        verify(providers, never()).findByProviderSite(any());
    }

    @Test
    void shouldReadNothing_forAProviderOfAnotherSite() {
        restrictToTheOwnSites(true);
        when(providers.findByProviderSite("999998")).thenReturn(List.of(provider("101", "FAKE", "Own")));

        assertThat(rowsOf("202", false)).isEmpty();

        verifyNoInteractions(log);
    }

    @Test
    void shouldReadOnlyTheProvidersOfTheOwnSites_forAllProviders() {
        restrictToTheOwnSites(true);
        when(providers.findByProviderSite("999998"))
                .thenReturn(List.of(provider("101", "FAKE", "Adams"), provider("102", "FAKE", "Baker")));

        rowsOf(null, false);

        verify(log).findForReport(FROM, UNTIL, "%", null, List.of("101", "102"));
    }

    @ParameterizedTest
    @CsvSource({"true, login", "false, %"})
    @DisplayName("lists logins or every content type; no entry has the content admin (#6940)")
    void shouldAskForTheContentType_ofTheQuestion(boolean logins, String content) {
        when(providers.findAllOrderByLastName()).thenReturn(List.of(provider("101", "FAKE", "Target")));

        rowsOf("101", logins);

        verify(log).findForReport(FROM, UNTIL, content, "101", null);
    }

    @Test
    void shouldAnswerTheRowsAsStored_forThePageToEncode() {
        when(providers.findAllOrderByLastName()).thenReturn(List.of(provider("101", "FAKE", "<Target>")));
        OscarLog entry = new OscarLog();
        entry.setAction("read");
        entry.setContent("eChart");
        entry.setContentId("42");
        entry.setIp("10.0.0.1");
        entry.setProviderNo("101");
        entry.setDemographicId(7);
        entry.setData("line1\n<line2>");
        OscarLog bare = new OscarLog();
        bare.setProviderNo("no-longer-known");
        when(log.findForReport(FROM, UNTIL, "%", null, null)).thenReturn(List.of(entry, bare));

        List<Row> rows = rowsOf(null, false);

        assertThat(rows).extracting(Row::action, Row::content, Row::contentId, Row::ip, Row::providerName,
                        Row::demographicNo, Row::data)
                .containsExactly(
                        tuple("read", "eChart", "42", "10.0.0.1", "FAKE <Target>", "7", "line1\n<line2>"),
                        tuple("", "", "", "", "", "", ""));
    }
}
