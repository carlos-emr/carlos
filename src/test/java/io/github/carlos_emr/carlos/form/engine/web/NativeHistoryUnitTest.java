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
package io.github.carlos_emr.carlos.form.engine.web;

import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.CHART;
import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.FREE;
import static io.github.carlos_emr.carlos.form.engine.history.FakeForms.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.SavedRelease;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch;
import io.github.carlos_emr.carlos.form.engine.web.WebFixture.Exchange;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** {@code form/nativeHistory} over a FAKE chart. */
@Tag("unit")
class NativeHistoryUnitTest {
    private final FakeForms site = new FakeForms();
    private final ProviderDao providers = mock(ProviderDao.class);
    private final FormAudit audit = WebFixture.audit();
    private Exchange exchange;

    @BeforeEach
    void setUp() {
        when(site.security.hasPrivilege(any(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> site.grants.contains(call.getArgument(1) + ":" + call.getArgument(2))
                        && !site.locked.contains(Integer.valueOf(call.getArgument(3))));
        when(site.security.isAllowedAccessToPatientRecord(any(), anyInt()))
                .thenAnswer(call -> !site.locked.contains(call.getArgument(1)));
        when(providers.getProviderName("101")).thenReturn("FAKE Author ");
        when(providers.getProviderName("102")).thenReturn("");
    }

    private String ask(String... parameters) throws Exception {
        exchange = Exchange.get("/form/nativeHistory", parameters);
        var pages = new HistoryPageAssembler(site.history(), site, site, site.access(), providers, mock(io.github.carlos_emr.carlos.managers.DemographicManager.class));
        return PageRequests.call(new NativeHistoryController(pages, site.security, audit), "show", exchange.request, exchange.response);
    }

    private HistoryPage page(String form, String... more) throws Exception {
        String[] parameters = Stream.concat(Stream.of("form", form, "demographic_no", "7"), Stream.of(more)).toArray(String[]::new);
        assertThat(ask(parameters)).isEqualTo("form/engine/history");
        return (HistoryPage) exchange.request.getAttribute("page");
    }

    @Test
    void shouldListTheRecordsOfOneForm_withReleaseAuthorAndState() throws Exception {
        site.install("one");
        site.install("two");
        site.saved("one", "m-one", 1, "2024-01-01T10:20:30");
        site.saved("one", "m-one", 2, "2025-01-01");
        site.saved("two", "m-two", 3, "2026-01-01");

        HistoryPage page = page("one");

        assertThat(page.form()).isEqualTo("FAKE one");
        assertThat(page.patient()).isEqualTo(CHART);
        assertThat(page.problems()).isEmpty();
        assertThat(page.rows()).containsExactly(
                new HistoryPage.Row(2, "FAKE one", "2025-01-01", "2025-01-01 09:00", "FAKE Author", "1.0.0", true, true, null,
                        "/form/native?form=one&source=one&demographic_no=7&formId=2", "/form/native?form=one&source=one&demographic_no=7&formId=2&view=print",
                        "/form/nativeExport?form=one&source=one&demographic_no=7&formId=2"),
                new HistoryPage.Row(1, "FAKE one", "2024-01-01", "2024-01-01 10:20", "FAKE Author", "1.0.0", true, false, null,
                        "/form/native?form=one&source=one&demographic_no=7&formId=1", "/form/native?form=one&source=one&demographic_no=7&formId=1&view=print",
                        "/form/nativeExport?form=one&source=one&demographic_no=7&formId=1"));
        assertThat(exchange.response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(exchange.response.getHeader("Content-Security-Policy")).contains("script-src 'self'");
        verify(audit).write(WebFixture.USER, FormAudit.Event.OPENED, "one", null, null, 7, "history");
    }

    @Test
    void shouldAddressTheSource_forARecordThatTheFormDoesNotNumber() throws Exception {
        site.describe("a");
        site.install("map", "a", FREE, entry("map", "FAKE map", true, 1));
        site.row(CHART, "a", 9, "2020-01-01", "102", null);

        assertThat(page("map").rows()).singleElement().satisfies(row -> {
            assertThat(row.exportUrl()).isEqualTo("/form/nativeExport?form=map&source=a&demographic_no=7&formId=9");
            assertThat(row.printUrl()).isEqualTo("/form/native?form=map&source=a&demographic_no=7&formId=9&view=print");
            assertThat(row.author()).as("a provider without a name keeps the number").isEqualTo("102");
            assertThat(row.release()).isEmpty();
            assertThat(row.complete()).isNull();
        });
    }

    @Test
    void shouldKeepRecordsOfARemovedForm_withTheReasonAndNoOtherAction() throws Exception {
        site.saved("gone", "m-gone", 4, "2024-01-01");
        site.labels.put("gone", "FAKE removed form");
        site.savedReleases.put("m-gone", new SavedRelease("gone", "0.9.0", "FAKE removed form"));

        HistoryPage page = page("gone");

        assertThat(page.form()).isEqualTo("FAKE removed form");
        assertThat(page.rows()).singleElement().satisfies(row -> {
            assertThat(row.release()).isEqualTo("0.9.0");
            assertThat(row.problem()).startsWith("This form is not installed");
            assertThat(row.openUrl()).startsWith("/form/native?form=gone&source=gone&");
            assertThat(row.printUrl()).isNull();
            assertThat(row.exportUrl()).isNull();
        });
    }

    @ParameterizedTest
    @CsvSource({"0,1,1,0", "1,1,1,1", "50,1,1,50", "51,1,2,50", "51,2,2,1", "101,9,3,1"})
    void shouldDivideTheListIntoPages_atFiftyRecords(int records, int wanted, int pages, int shown) throws Exception {
        site.install("one");
        for (int id = 1; id <= records; id++) site.saved("one", "m-one", id, "2024-01-01");

        HistoryPage page = page("one", "page", Integer.toString(wanted));

        assertThat(page.total()).isEqualTo(records);
        assertThat(page.pages()).isEqualTo(pages);
        assertThat(page.page()).isEqualTo(Math.min(wanted, pages));
        assertThat(page.rows()).hasSize(shown);
        assertThat(page.previousUrl()).isEqualTo(page.page() == 1 ? null : "/form/nativeHistory?form=one&demographic_no=7&page=" + (page.page() - 1));
        assertThat(page.nextUrl()).isEqualTo(page.page() == pages ? null : "/form/nativeHistory?form=one&demographic_no=7&page=" + (page.page() + 1));
        if (shown == 1 && records > 1) assertThat(page.rows().getFirst().number()).as("the oldest is last").isEqualTo(1);
    }

    @Test
    void shouldReportTheFailure_whenTheRecordsCannotBeRead() throws Exception {
        site.describe("a");
        site.failures.put("a", new StorageMismatch(StorageMismatch.Reason.UNAVAILABLE, "FAKE"));

        HistoryPage page = page("a");

        assertThat(page.rows()).isEmpty();
        assertThat(page.problems()).singleElement().satisfies(problem -> assertThat(problem.text()).startsWith("Saved records could not be read"));
    }

    @Test
    void shouldNotNameAForm_whenTheUserMayNotSeeIt() throws Exception {
        site.install("secret", null, new Registration.Access(List.of(new Registration.Privilege("_fake", true, false)), Set.of(), false),
                entry("secret", "FAKE secret", true, 1));
        site.saved("secret", "m-secret", 1, "2024-01-01");

        HistoryPage page = page("secret");

        assertThat(page.form()).isNull();
        assertThat(page.rows()).isEmpty();
        assertThat(page.problems()).isEmpty();
        assertThat(page).as("the same answer as for a form that does not exist").isEqualTo(page("nothing"));
    }

    @ParameterizedTest
    @CsvSource({"form,one,'',''", "demographic_no,7,'',''", "form,a b,demographic_no,7", "form,one,demographic_no,7x", "form,one,demographic_no,-1"})
    void shouldRefuseAnAddress_whenItIsNotComplete(String first, String value, String second, String other) throws Exception {
        String[] parameters = second.isEmpty() ? new String[] {first, value} : new String[] {first, value, second, other};

        assertThat(ask(parameters)).isEqualTo("form/engine/unavailable");
        assertThat(exchange.response.getStatus()).isEqualTo(400);
        assertThat(exchange.request.getAttribute("page")).isInstanceOf(FormExplanation.class);
    }

    /** A form of billing has its history for a user who has only that right, and the other forms do not exist for this user. */
    @Test
    void shouldAskForTheRightOfTheForm_whenItIsNotTheUsualOne() throws Exception {
        site.describe("b");
        site.installFor("_billing", "bill", "b");
        site.install("one");
        site.row("b", 1, "2025-01-01");
        site.grants.remove("_form:r");
        site.grants.add("_billing:r");

        assertThat(page("bill").rows()).hasSize(1);
        assertThat(page("b").rows()).hasSize(1);
        assertThatThrownBy(() -> ask("form", "one", "demographic_no", "7")).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");

        site.grants.remove("_billing:r");
        site.grants.add("_form:r");
        assertThatThrownBy(() -> ask("form", "bill", "demographic_no", "7")).isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_billing)");
    }

    @Test
    void shouldRefuseAndAudit_whenThePatientIsBlocked() {
        site.locked.add(CHART);

        assertThatThrownBy(() -> ask("form", "one", "demographic_no", "7")).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verify(site.security).hasPrivilege(WebFixture.USER, "_demographic", "r", "7");
        verify(audit).write(WebFixture.USER, FormAudit.Event.REFUSED, new FormAddress("one", null, 7, null), "denied");
    }

    @Test
    void shouldRefuseAndAudit_whenPatientRecordAccessIsDenied() {
        when(site.security.isAllowedAccessToPatientRecord(WebFixture.USER, CHART)).thenReturn(false);

        assertThatThrownBy(() -> ask("form", "one", "demographic_no", "7")).isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
        verify(audit).write(WebFixture.USER, FormAudit.Event.REFUSED, new FormAddress("one", null, 7, null), "denied");
    }

    @Test
    void shouldRefuseAndAudit_withoutDemographicAccess() {
        site.grants.remove("_demographic:r");

        assertThatThrownBy(() -> ask("form", "one", "demographic_no", "7")).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verify(audit).write(WebFixture.USER, FormAudit.Event.REFUSED, new FormAddress("one", null, 7, null), "denied");
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldRefuseOtherMethods_withoutReading(String method) throws Exception {
        exchange = Exchange.get("/form/nativeHistory", "form", "one", "demographic_no", "7");
        exchange.request.setMethod(method);

        DeclaredMethods.refuse(new NativeHistoryController(null, site.security, audit), "show", exchange.request, exchange.response);
        assertThat(exchange.response.getStatus()).isEqualTo(405);
    }
}
