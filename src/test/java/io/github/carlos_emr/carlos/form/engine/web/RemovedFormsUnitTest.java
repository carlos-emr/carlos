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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.web.WebFixture.Exchange;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.struts2.ActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class RemovedFormsUnitTest {
    private final Set<String> engineTables = new HashSet<>();
    private boolean databaseFails;
    private final FakeForms site = new FakeForms() {
        @Override
        public boolean isWrittenByEngine(String table) {
            if (databaseFails) throw new IllegalStateException("FAKE database error");
            return engineTables.contains(table);
        }
    };
    private final FormAudit audit = WebFixture.audit();
    private final RemovedForms removed = new RemovedForms(site.registry, site, site.access(), audit);
    private final Exchange exchange = Exchange.get("/form/fakegone", "demographic_no", "7");

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    private FormExplanation explanation() {
        assertThat(exchange.response.getStatus()).isEqualTo(503);
        return (FormExplanation) exchange.request.getAttribute("formExplanation");
    }

    @Test
    void shouldExplainARetiredWriter_withoutALedgerEntryForItsTable() throws Exception {
        assertThat(removed.explainUnsaved(exchange.request, exchange.response, "Gone", false)).isFalse();
        assertThat(removed.explainUnsaved(exchange.request, exchange.response, "Gone", true)).isTrue();
        assertThat(explanation().text()).startsWith("What you did last was not saved.").contains("not installed");
    }

    @Test
    void shouldExplainARegisteredAddress_underTheNameOfTheClinic() throws Exception {
        site.register("FAKE clinic name", "../form/fakegone.jsp?demographic_no=", "form_fakeSource", 1);
        site.describe("fakeSource");

        assertThat(removed.explainPage(exchange.request, exchange.response, "/form/fakegone", false)).isTrue();

        FormExplanation page = explanation();
        assertThat(page.form()).isEqualTo("FAKE clinic name");
        assertThat(page.text()).contains("not installed", "The saved record is kept");
        assertThat(page.links()).extracting(FormExplanation.Link::url)
                .isEqualTo(List.of("/form/nativeHistory?form=fakeSource&demographic_no=7", "/encounter/ViewFormlist?demographic_no=7"));
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.UNAVAILABLE), eq(null), eq("fakeSource"), eq(null), eq(7), eq("removed"));
    }

    @Test
    void shouldExplainAnOriginalPage_thatTheSiteNeverRegistered() throws Exception {
        assertThat(removed.explainPage(exchange.request, exchange.response, "/form/fakegone", true)).isTrue();

        assertThat(explanation().form()).isNull();
        assertThat(explanation().links()).hasSize(1);
    }

    @Test
    void shouldLeaveAnUnknownAddress_toTheCaller() throws Exception {
        assertThat(removed.explainPage(exchange.request, exchange.response, "/form/never", false)).isFalse();
        assertThat(removed.explainName(exchange.request, exchange.response, "never")).isFalse();
        assertThat(removed.explainName(exchange.request, exchange.response, " ")).isFalse();
        assertThat(removed.explainName(exchange.request, exchange.response, null)).isFalse();

        assertThat(exchange.response.getForwardedUrl()).isNull();
        verifyNoInteractions(audit);
    }

    @Test
    void shouldExplainAName_thatOnlyTheInventoryStillKnows() throws Exception {
        site.describe("fakeSource");

        assertThat(removed.explainName(exchange.request, exchange.response, "name-fake%53ource")).isTrue();

        assertThat(explanation().form()).isEqualTo("name-fakeSource");
        assertThat(explanation().links().getFirst().url()).isEqualTo("/form/nativeHistory?form=fakeSource&demographic_no=7");
    }

    @Test
    void shouldNotExplainAName_whoseAddressStillExists() throws Exception {
        site.register("FAKE annual", "../form/formannual.jsp?demographic_no=", "formAnnual", 1);

        assertThat(removed.explainName(exchange.request, exchange.response, "FAKE annual")).isFalse();
    }

    @Test
    void shouldStillExplain_whenTheInventoryCannotBeRead() throws Exception {
        site.register("FAKE clinic name", "../form/fakegone.jsp?demographic_no=", "form_fakeSource", 1);
        site.inventoryFails = true;

        assertThat(removed.explainPage(exchange.request, exchange.response, "/form/fakegone", false)).isTrue();

        assertThat(explanation().form()).isEqualTo("FAKE clinic name");
    }

    @Test
    void shouldNotNameThePatient_whenTheChartIsClosedToTheUser() throws Exception {
        site.locked.add(FakeForms.CHART);

        removed.explainPage(exchange.request, exchange.response, "/form/fakegone", true);

        assertThat(explanation().patient()).isZero();
        assertThat(explanation().links()).isEmpty();
    }

    @Test
    void shouldExplainAnOriginalPage_afterItsInstalledFormWasRemoved() throws Exception {
        site.register("FAKE annual", "../form/formannual.jsp?demographic_no=", "formAnnual", 1);
        assertThat(removed.explainUninstalled(exchange.request, exchange.response, "/form/formannual")).isFalse();

        engineTables.add("formAnnual");

        assertThat(removed.explainUninstalled(exchange.request, exchange.response, "/form/other")).isFalse();
        verifyNoInteractions(audit);
        assertThat(removed.explainUninstalled(exchange.request, exchange.response, "/form/formannual")).isTrue();
        assertThat(explanation().form()).isEqualTo("FAKE annual");
        assertThat(explanation().text()).contains("not installed", "The saved record is kept");
        assertThat(explanation().patient()).isEqualTo(7);
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.UNAVAILABLE), eq(null), eq(null), eq(null), eq(7), eq("removed"));
    }

    @Test
    void shouldSayThatNothingWasSaved_whenTheFormWasRemovedWhileItsPageWasOpen() throws Exception {
        site.register("FAKE annual", "../form/formannual.jsp?demographic_no=", "formAnnual", 1);
        assertThat(removed.explainUnsaved(exchange.request, exchange.response, "Annual", false)).isFalse();

        engineTables.add("formAnnual");

        assertThat(removed.explainUnsaved(exchange.request, exchange.response, "Never", false)).isFalse();
        assertThat(removed.explainUnsaved(exchange.request, exchange.response, null, false)).isFalse();
        verifyNoInteractions(audit);
        assertThat(removed.explainUnsaved(exchange.request, exchange.response, "Annual", false)).isTrue();
        assertThat(explanation().form()).isEqualTo("FAKE annual");
        assertThat(explanation().text()).startsWith("What you did last was not saved.").contains("not installed");
        verify(audit).write(same(WebFixture.USER), eq(FormAudit.Event.UNAVAILABLE), eq(null), eq(null), eq(null), eq(7), eq("removed"));
    }

    @Test
    void shouldLeaveTheAnswerToTheCaller_whenTheDatabaseCannotTell() throws Exception {
        site.register("FAKE annual", "../form/formannual.jsp?demographic_no=", "formAnnual", 1);
        databaseFails = true;

        assertThat(removed.explainUninstalled(exchange.request, exchange.response, "/form/formannual")).isFalse();
        assertThat(removed.explainUnsaved(exchange.request, exchange.response, "Annual", false)).isFalse();

        assertThat(exchange.response.getForwardedUrl()).isNull();
    }
}
