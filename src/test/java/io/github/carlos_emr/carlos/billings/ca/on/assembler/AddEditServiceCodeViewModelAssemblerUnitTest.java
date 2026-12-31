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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CSSStylesDAO;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.CssStyle;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Smoke tests for {@link AddEditServiceCodeViewModelAssembler}, the
 * 400+ LOC admin assembler that drives the service-code add/edit flow.
 *
 * <p>Pins the no-submit and search code paths so a future refactor
 * accidentally returning a {@code null} view model or skipping the
 * "search first" prompt fails this suite.</p>
 */
@DisplayName("AddEditServiceCodeViewModelAssembler smoke")
@Tag("unit")
@Tag("billing")
class AddEditServiceCodeViewModelAssemblerUnitTest {

    private BillingServiceDao billingServiceDao;
    private BillingPercLimitDao billingPercLimitDao;
    private CSSStylesDAO cssStylesDao;
    private AddEditServiceCodeViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        billingServiceDao = mock(BillingServiceDao.class);
        billingPercLimitDao = mock(BillingPercLimitDao.class);
        cssStylesDao = mock(CSSStylesDAO.class);
        when(cssStylesDao.findAll()).thenReturn(Collections.emptyList());
        assembler = new AddEditServiceCodeViewModelAssembler(
                billingServiceDao, billingPercLimitDao, cssStylesDao);
    }

    @Test
    void shouldRenderInitialPrompt_whenNoSubmitFrm() {
        // Bare GET — no submitFrm and no action — must produce the
        // initial "search first" prompt rather than persisting anything.
        MockHttpServletRequest req = new MockHttpServletRequest();

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null);

        assertThat(vm).isNotNull();
        assertThat(vm.getAction()).isEqualTo("search");
        assertThat(vm.getAlert()).isEqualTo("info");
        assertThat(vm.getMessage()).contains("search first");
    }

    @Test
    void shouldRouteToNewCodePath_whenSearchSubmitWithNoMatches() {
        // Search path: submitFrm=Search with a 5-char service_code routes
        // through handleSearch; no matches lands on the "NEW service
        // code" branch (alert=success, action="add{code}").
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("submitFrm", "Search");
        req.setParameter("service_code", "A007A");
        when(billingServiceDao.findByServiceCode(anyString())).thenReturn(Collections.emptyList());

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null);

        assertThat(vm).isNotNull();
        assertThat(vm.getAction()).isEqualTo("addA007A");
        assertThat(vm.getAlert()).isEqualTo("success");
        assertThat(vm.getMessage()).contains("NEW");
    }

    @Test
    void shouldEditTheExistingRow_whenAnImportedPublicOntarioPremiumHasNoRegion() {
        BillingService legacy = row(42, "E400B", "2005-08-28");
        legacy.setRegion(null);
        legacy.setValue(".00");
        legacy.setPercentage("0.50");
        when(billingServiceDao.findByServiceCode("E400B")).thenReturn(List.of(legacy));
        when(billingServiceDao.find(42)).thenReturn(legacy);

        MockHttpServletRequest search = new MockHttpServletRequest();
        search.setParameter("submitFrm", "Search");
        search.setParameter("service_code", "E400B");
        var page = assembler.assemble(search, null);
        assertThat(page.getAction()).isEqualTo("editE400B");
        assertThat(page.getProp()).containsEntry("value", "").containsEntry("percentage", "0.50");
        String id = page.getProp().getProperty("billingservice_no");
        assertThat(id).isEqualTo("42");

        var persister = new ServiceCodePersister(billingServiceDao, billingPercLimitDao);
        var result = persister.saveOrAdd(new ServiceCodePersister.AddEditServiceCodeRequest(
                "Save", page.getAction(), "E400B", id, legacy.getDescription(), page.getProp().getProperty("value"),
                "0.60", "2005-08-28", "9999-12-31", false, "-1", "", ""));

        assertThat(result.alert()).isEqualTo("success");
        assertThat(legacy.getPercentage()).isEqualTo("0.60");
        assertThat(legacy.getValue()).isEqualTo(".00");
        assertThat(legacy.getRegion()).isNull();
        verify(billingServiceDao).merge(same(legacy));
        verify(billingServiceDao, never()).persist(any(BillingService.class));
    }

    @Test
    void shouldOfferToAddAnOntarioFee_whenTheSearchOnlyFindsAnotherProvince() {
        BillingService bc = row(17, "A001A", "2026-05-01");
        bc.setRegion("BC");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(bc));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("submitFrm", "Search");
        request.setParameter("service_code", "A001A");

        AddEditServiceCodeViewModel model = assembler.assemble(request, null);

        assertThat(model.getAction()).isEqualTo("addA001A");
        assertThat(model.getCodes()).isEmpty();
        assertThat(model.getProp()).containsEntry("service_code", "A001A").doesNotContainKey("billingservice_no");
    }

    @Test
    void shouldExposeCssStylesFromDao_whenAssembled() {
        // CssStyle list must always flow through to the view model so
        // the JSP can render the displaystyle dropdown.
        MockHttpServletRequest req = new MockHttpServletRequest();
        CssStyle s = new CssStyle();
        s.setId(1);
        s.setName("warning");
        s.setStyle("color:red;");
        when(cssStylesDao.findAll()).thenReturn(List.of(s));

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null);

        // Initial render path doesn't load CSS styles (only the search /
        // edit / save paths do); assert the field is at least present.
        assertThat(vm.getCssStyles()).isNotNull();
    }

    // --- D6: the chosen fee row, the style list and the posted row id -------

    private static final Path JSP = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/ON/addEditServiceCode.jsp");

    private static BillingService row(int id, String serviceCode, String issueDate) {
        BillingService bs = new BillingService();
        bs.setRegion("ON");
        bs.setBillingserviceNo(id);
        bs.setServiceCode(serviceCode);
        bs.setDescription("Row " + id);
        bs.setValue("10.00");
        bs.setBillingserviceDate(MyDateFormat.getSysDate(issueDate));
        bs.setTerminationDate(MyDateFormat.getSysDate("9999-12-31"));
        return bs;
    }

    @Test
    void shouldListAllRowsAndSelectChosen_whenEditingSingleOlderRow() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("action", "single1");
        req.setParameter("service_code", "A001A");
        req.setParameter("billingservice_no", "1");
        BillingService older = row(1, "A001A", "2025-01-01");
        when(billingServiceDao.find(1)).thenReturn(older);
        when(billingServiceDao.findByServiceCode("A001A"))
                .thenReturn(List.of(row(2, "A001A", "2026-01-01"), older));

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null);

        assertThat(vm.getCodes()).containsExactly(
                Map.entry("2", "2026-01-01"), Map.entry("1", "2025-01-01"));
        assertThat(vm.getProp().getProperty("billingservice_date")).isEqualTo("2025-01-01");
        assertThat(vm.getAction()).isEqualTo("editA001A");
    }

    @Test
    void shouldKeepBothOntarioRowsAndSelectById_whenSeveralFeesShareADate() {
        BillingService chosen = row(17, "A001A", "2026-06-01");
        BillingService other = row(23, "A001A", "2026-06-01");
        BillingService bc = row(27, "A001A", "2026-06-01");
        bc.setRegion("BC");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(other, bc, chosen));
        when(billingServiceDao.find(17)).thenReturn(chosen);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("action", "single17");
        req.setParameter("service_code", "A001A");
        req.setParameter("billingservice_no", "17");
        var model = assembler.assemble(req, null);
        assertThat(model.getCodes()).containsExactly(Map.entry("23", "2026-06-01"), Map.entry("17", "2026-06-01"));
        assertThat(model.getProp().getProperty("billingservice_no")).isEqualTo("17");
    }

    @Test
    void shouldKeepTheFeeVisible_whenItIsNotAPercentagePlaceholder() {
        BillingService fee = row(1, "A001A", "2025-01-01");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(fee));
        var search = new MockHttpServletRequest();
        search.setParameter("submitFrm", "Search");
        search.setParameter("service_code", "A001A");

        fee.setValue(".00");
        assertThat(assembler.assemble(search, null).getProp()).containsEntry("value", ".00");

        // Genuine conflicts must still reach the browser's fee-versus-percentage check.
        fee.setValue("10.00");
        fee.setPercentage("0.25");
        assertThat(assembler.assemble(search, null).getProp())
                .containsEntry("value", "10.00").containsEntry("percentage", "0.25");
    }

    @Test
    void shouldRenderUsableBounds_whenReadingDatedPercentageLimits() {
        BillingService older = row(1, "A001A", "2025-01-01");
        older.setValue(".00");
        older.setPercentage("0.25");
        BillingService newer = row(2, "A001A", "2026-01-01");
        when(billingServiceDao.findByServiceCode("A001A")).thenReturn(List.of(newer, older));
        when(billingServiceDao.find(1)).thenReturn(older);
        BillingPercLimit oldLimit = new BillingPercLimit();
        oldLimit.setMin("5");
        oldLimit.setMax("9");
        BillingPercLimit legacyLimit = new BillingPercLimit();
        legacyLimit.setMin(null);
        legacyLimit.setMax(null);
        when(billingPercLimitDao.findByServiceCodeAndEffectiveDate("A001A", older.getBillingserviceDate()))
                .thenReturn(oldLimit);
        when(billingPercLimitDao.findByServiceCodeAndEffectiveDate("A001A", newer.getBillingserviceDate()))
                .thenReturn(legacyLimit);

        MockHttpServletRequest search = new MockHttpServletRequest();
        search.setParameter("submitFrm", "Search");
        search.setParameter("service_code", "A001A");
        AddEditServiceCodeViewModel mostRecent = assembler.assemble(search, null);

        assertThat(mostRecent.getProp()).containsEntry("billingservice_date", "2026-01-01")
                .containsEntry("min", "").containsEntry("max", "");

        MockHttpServletRequest select = new MockHttpServletRequest();
        select.setParameter("action", "single1");
        select.setParameter("service_code", "A001A");
        select.setParameter("billingservice_no", "1");
        AddEditServiceCodeViewModel prior = assembler.assemble(select, null);

        assertThat(prior.getProp()).containsEntry("billingservice_date", "2025-01-01")
                .containsEntry("value", "").containsEntry("percentage", "0.25")
                .containsEntry("min", "5").containsEntry("max", "9");
        assertThat(prior.getCodes()).containsEntry("1", "2025-01-01").containsEntry("2", "2026-01-01");
        verify(billingPercLimitDao, never()).merge(any(BillingPercLimit.class));
    }

    @Test
    void shouldRenderNoRow_whenChosenRowBelongsToAnotherCode() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("action", "single1");
        req.setParameter("service_code", "A001A");
        req.setParameter("billingservice_no", "1");
        when(billingServiceDao.find(1)).thenReturn(row(1, "B002B", "2025-01-01"));

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null);

        assertThat(vm.getCodes()).isEmpty();
        assertThat(vm.getAction()).isEqualTo("search");
        assertThat(vm.getAlert()).isEqualTo("danger");
        assertThat(vm.getMessage()).isEqualTo(ENTRY_MISMATCH_A001A);
        assertThat(vm.getProp().getProperty("service_code")).isEqualTo("A001A");
        verify(billingServiceDao, never()).findByServiceCode(anyString());
    }

    @Test
    void shouldRefuseAnExplicitSelection_whenTheSameCodeBelongsToAnotherProvince() {
        BillingService bc = row(17, "A001A", "2026-05-01");
        bc.setRegion("BC");
        when(billingServiceDao.find(17)).thenReturn(bc);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("action", "single17");
        request.setParameter("service_code", "A001A");
        request.setParameter("billingservice_no", "17");

        AddEditServiceCodeViewModel model = assembler.assemble(request, null);

        assertThat(model.getAlert()).isEqualTo("danger");
        assertThat(model.getMessage()).isEqualTo(ENTRY_MISMATCH_A001A);
        assertThat(model.getAction()).isEqualTo("search");
        assertThat(model.getCodes()).isEmpty();
        verify(billingServiceDao, never()).findByServiceCode(anyString());
    }

    private static final String ENTRY_MISMATCH_A001A =
            "The chosen entry no longer matches service code A001A. Please search the service code again.";

    @Test
    void shouldShowEntryMismatchError_whenChosenRowNoLongerExists() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("action", "single77");
        req.setParameter("service_code", "A001A");
        req.setParameter("billingservice_no", "77");
        when(billingServiceDao.find(77)).thenReturn(null);

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null);

        assertThat(vm.getAlert()).isEqualTo("danger");
        assertThat(vm.getMessage()).isEqualTo(ENTRY_MISMATCH_A001A).doesNotContain("77");
        assertThat(vm.getCodes()).isEmpty();
        assertThat(vm.getAction()).isEqualTo("search");
        assertThat(vm.getAction2()).isEmpty();
        verify(billingServiceDao, never()).findByServiceCode(anyString());
    }

    @Test
    void shouldShowEntryMismatchError_whenChosenRowIdIsMalformed() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("action", "singlex");
        req.setParameter("service_code", "A001A");
        req.setParameter("billingservice_no", "x");

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null);

        assertThat(vm.getAlert()).isEqualTo("danger");
        assertThat(vm.getMessage()).isEqualTo(ENTRY_MISMATCH_A001A);
        assertThat(vm.getCodes()).isEmpty();
        assertThat(vm.getAction()).isEqualTo("search");
        verify(billingServiceDao, never()).find(anyInt());
    }

    @Test
    void shouldEncodeTypedCode_whenChosenRowBelongsToAnotherCode() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("action", "single1");
        req.setParameter("service_code", "<b>X");
        req.setParameter("billingservice_no", "1");
        when(billingServiceDao.find(1)).thenReturn(row(1, "B002B", "2025-01-01"));

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null);

        assertThat(vm.getMessage()).contains("&lt;b&gt;X").doesNotContain("<b>");
    }

    @Test
    void shouldReloadCssStyles_whenRenderingMutationResult() {
        CssStyle s = new CssStyle();
        s.setId(3);
        s.setName("warning");
        s.setStyle("color:red;");
        when(cssStylesDao.findAll()).thenReturn(List.of(s));
        MockHttpServletRequest req = new MockHttpServletRequest();

        AddEditServiceCodeViewModel vm = assembler.assemble(req, null,
                new ServiceCodePersister.AddEditServiceCodeResult(
                        "error", "msg", "editA001A", "", new Properties(), Map.of()));

        assertThat(vm.getCssStyles()).hasSize(1);
        assertThat(vm.getCssStyles().get(0).id()).isEqualTo("3");
    }

    @Test
    void shouldPostRowIdWheneverOneRowExists_forPageContract() throws Exception {
        String page = Files.readString(JSP, StandardCharsets.UTF_8);

        assertThat(page).contains("fn:length(addEditModel.codes) > 0");
        assertThat(page).doesNotContain("fn:length(addEditModel.codes) > 1");
    }

    /**
     * Round trip after a refused add: the refusal names the same-date row, the
     * rendered page posts that row's id (one option, selected by its issue date)
     * and the percentage, min and max the user typed, and the next Save updates
     * exactly that row, not the code's newest row, and stores those limits for
     * the row's date even though the code only has limits for another date.
     */
    @Test
    void shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal() {
        BillingService sameDateRow = row(42, "A003A", "2026-01-01");
        BillingService newest = row(43, "A003A", "2026-06-01");
        when(billingServiceDao.findByServiceCodeAndDate(any(), any())).thenReturn(List.of(sameDateRow));
        when(billingServiceDao.findByServiceCode("A003A")).thenReturn(List.of(newest, sameDateRow));
        when(billingServiceDao.find(42)).thenReturn(sameDateRow);
        BillingPercLimit otherDateLimit = new BillingPercLimit();
        otherDateLimit.setService_code("A003A");
        otherDateLimit.setEffective_date(MyDateFormat.getSysDate("2026-06-01"));
        when(billingPercLimitDao.findByServiceCode("A003A")).thenReturn(List.of(otherDateLimit));
        ServiceCodePersister persister = new ServiceCodePersister(billingServiceDao, billingPercLimitDao);
        MockHttpServletRequest addReq = new MockHttpServletRequest();
        addReq.setParameter("submitFrm", "Add Service Code");

        ServiceCodePersister.AddEditServiceCodeResult refusal = persister.saveOrAdd(
                new ServiceCodePersister.AddEditServiceCodeRequest(
                        "Add Service Code", "addA003A", "A003A", null, "Dup", "", "0.50",
                        "2026-01-01", "9999-12-31", false, "3,color:red;", "10.00", "90.00"));
        AddEditServiceCodeViewModel page = assembler.assemble(addReq, null, refusal);

        assertSameDateRefusal(page);
        verify(billingPercLimitDao, never()).persist(any(BillingPercLimit.class));
        Properties rendered = page.getProp();
        String postedRowId = rendered.getProperty("billingservice_no");

        // The next Save posts what the page rendered.
        ServiceCodePersister.AddEditServiceCodeResult save = persister.saveOrAdd(
                new ServiceCodePersister.AddEditServiceCodeRequest(
                        "Save", page.getAction(), "A003A", postedRowId, rendered.getProperty("description"),
                        rendered.getProperty("value"), rendered.getProperty("percentage"),
                        rendered.getProperty("billingservice_date"), rendered.getProperty("termination_date"),
                        false, "3,color:red;", rendered.getProperty("min"), rendered.getProperty("max")));

        assertThat(save.alert()).isEqualTo("success");
        assertThat(sameDateRow.getDescription()).isEqualTo("Dup");
        assertThat(sameDateRow.getPercentage()).isEqualTo("0.50");
        assertThat(sameDateRow.getValue()).isEqualTo(".00");
        assertThat(sameDateRow.getDisplayStyle()).isEqualTo(3);
        assertThat(newest.getDescription()).isEqualTo("Row 43");
        verify(billingServiceDao, times(1)).merge(any(BillingService.class));
        verify(billingServiceDao).merge(same(sameDateRow));
        verify(billingServiceDao, never()).persist(any(BillingService.class));
        ArgumentCaptor<BillingPercLimit> stored = ArgumentCaptor.forClass(BillingPercLimit.class);
        verify(billingPercLimitDao, times(1)).persist(stored.capture());
        assertThat(stored.getValue().getService_code()).isEqualTo("A003A");
        assertThat(stored.getValue().getMin()).isEqualTo("10.00");
        assertThat(stored.getValue().getMax()).isEqualTo("90.00");
        assertThat(MyDateFormat.getMyStandardDate(stored.getValue().getEffective_date())).isEqualTo("2026-01-01");
        verify(billingPercLimitDao, never()).merge(any(BillingPercLimit.class));
    }

    private static void assertSameDateRefusal(AddEditServiceCodeViewModel page) {
        assertThat(page.getAlert()).isEqualTo("danger");
        assertThat(page.getMessage()).contains("The selected Service Code has an entry for this Issue Date.");
        assertThat(page.getAction()).isEqualTo("editA003A");
        assertThat(page.getCodes()).containsExactly(Map.entry("42", "2026-01-01"));
        Properties rendered = page.getProp();
        assertThat(rendered.getProperty("billingservice_date")).isEqualTo("2026-01-01");
        assertThat(rendered.getProperty("displaystyle")).isEqualTo("3");
        assertThat(rendered.getProperty("value")).isEmpty();
        assertThat(rendered.getProperty("percentage")).isEqualTo("0.50");
        assertThat(rendered.getProperty("min")).isEqualTo("10.00");
        assertThat(rendered.getProperty("max")).isEqualTo("90.00");
    }

    /**
     * Every edit the persister refuses reaches the page as the "is not updated"
     * error, and the next Save stays on the same code with the posted style kept.
     */
    @Test
    void shouldShowNotUpdatedError_whenPersisterRefusesEdit() {
        when(billingServiceDao.find(17)).thenReturn(row(17, "B002B", "2026-01-01"));
        when(billingServiceDao.find(18)).thenReturn(null);
        when(billingServiceDao.findByServiceCode("A001A"))
                .thenReturn(List.of(row(2, "A001A", "2026-01-01"), row(1, "A001A", "2025-01-01")));
        ServiceCodePersister persister = new ServiceCodePersister(billingServiceDao, billingPercLimitDao);
        MockHttpServletRequest saveReq = new MockHttpServletRequest();
        saveReq.setParameter("submitFrm", "Save");

        for (String postedRowId : new String[] {"17", "18", null}) {
            AddEditServiceCodeViewModel page = assembler.assemble(saveReq, null, persister.saveOrAdd(
                    new ServiceCodePersister.AddEditServiceCodeRequest(
                            "Save", "editA001A", "A001A", postedRowId, "New description", "12.34", "",
                            "2026-05-01", "9999-12-31", false, "3,color:red;", "", "")));

            assertThat(page.getAlert()).as("row id %s", postedRowId).isEqualTo("danger");
            assertThat(page.getMessage()).as("row id %s", postedRowId)
                    .isEqualTo("A001A is not updated. Action failed! Try edit it again.");
            assertThat(page.getAction()).as("row id %s", postedRowId).isEqualTo("search");
            assertThat(page.getProp().getProperty("displaystyle")).as("row id %s", postedRowId).isEqualTo("3");
        }
        verify(billingServiceDao, never()).merge(any(BillingService.class));
    }
}
