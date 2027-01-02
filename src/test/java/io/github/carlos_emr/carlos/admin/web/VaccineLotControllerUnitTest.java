/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.admin.service.VaccineLotService;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.PreventionsLotNrsDao;
import io.github.carlos_emr.carlos.commn.model.PreventionsLotNrs;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@DisplayName("The lot numbers of vaccines")
class VaccineLotControllerUnitTest {

    private final PreventionsLotNrsDao lots = mock(PreventionsLotNrsDao.class);
    private final VaccineLotController controller = new VaccineLotController(new VaccineLotService(lots));
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final Model model = new ExtendedModelMap();

    @ParameterizedTest
    @CsvSource({"showSearch,w", "search,r", "showAddForm,w", "add,w", "showDeleteForm,w", "delete,w"})
    void shouldNeedTheRightToAdminister_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_admin");
    }

    @Test
    void shouldHandThePostedFormToThePage_whenALotIsAdded() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, VaccineLotController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("POST", "/admin/LotNrAddRecord");
            request.setParameter("prevention", "Flu");
            request.setParameter("lotnr", "LOT123");

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/lotnraddrecord.jsp");

            verify(lots).findByName("Flu", "LOT123", true);
            assertThat(request.getAttribute("prevention")).isEqualTo("Flu");
            assertThat(request.getAttribute("resultMsg")).isEqualTo("Lot number record added successfully.");
        }
    }

    @Nested
    @DisplayName("Adding one")
    class Adding {

        private Object add(String prevention, String lotNumber) {
            assertThat(controller.add(prevention, lotNumber, user, model)).isEqualTo("admin/lotnraddrecord");
            assertThat(model.getAttribute("prevention")).as("for the links of the page").isEqualTo(prevention);
            return model.getAttribute("resultMsg");
        }

        @Test
        void shouldStoreTheLot_whenItIsNew() {
            when(user.getLoggedInProviderNo()).thenReturn("999998");

            assertThat(add("Flu", "LOT123")).isEqualTo("Lot number record added successfully.");

            ArgumentCaptor<PreventionsLotNrs> stored = ArgumentCaptor.forClass(PreventionsLotNrs.class);
            verify(lots).persist(stored.capture());
            assertThat(stored.getValue()).extracting(PreventionsLotNrs::getPreventionType, PreventionsLotNrs::getLotNr,
                    PreventionsLotNrs::getProviderNo).containsExactly("Flu", "LOT123", "999998");
        }

        @Test
        void shouldBringTheLotBack_whenItWasDeleted() {
            PreventionsLotNrs deleted = new PreventionsLotNrs();
            deleted.setDeleted(true);
            when(lots.findByName("Flu", "LOT123", true)).thenReturn(deleted);

            assertThat(add("Flu", "LOT123")).isEqualTo("Lot number record restored successfully.");

            assertThat(deleted.isDeleted()).isFalse();
            verify(lots).merge(deleted);
            verify(lots, never()).persist(any());
        }

        @Test
        void shouldStoreNothing_whenTheLotIsThereAlready() {
            when(lots.findByName("Flu", "LOT123", false)).thenReturn(new PreventionsLotNrs());

            assertThat(add("Flu", "LOT123"))
                    .isEqualTo("Duplicate: this lot number already exists for the selected prevention type.");

            verify(lots, never()).persist(any());
            verify(lots, never()).merge(any());
        }

        @Test
        void shouldReportAFailure_whenTheDatabaseRefuses() {
            when(lots.findByName("Flu", "LOT123", true)).thenThrow(new IllegalStateException("FAKE failure"));

            assertThat(add("Flu", "LOT123")).isEqualTo("Failed to add lot number record.");
        }
    }

    @Nested
    @DisplayName("Deleting one")
    class Deleting {

        private Object delete(String prevention, String lotNumber) {
            assertThat(controller.delete(prevention, lotNumber, model)).isEqualTo("admin/lotnrdeleterecord");
            return model.getAttribute("resultMsg");
        }

        @Test
        void shouldOnlyMarkTheLot_whenItIsThere() {
            PreventionsLotNrs lot = new PreventionsLotNrs();
            when(lots.findByName("Flu", "LOT123", false)).thenReturn(lot);

            assertThat(delete("Flu", "LOT123")).isEqualTo("Lot number record deleted successfully.");

            assertThat(lot.isDeleted()).isTrue();
            verify(lots).merge(lot);
        }

        @Test
        void shouldSaySo_whenThereIsNoSuchLot() {
            assertThat(delete("Flu", "LOT123")).isEqualTo("Lot number record not found.");

            verify(lots, never()).merge(any());
        }

        @Test
        void shouldReportAFailure_whenTheDatabaseRefuses() {
            when(lots.findByName("Flu", "LOT123", false)).thenThrow(new IllegalStateException("FAKE failure"));

            assertThat(delete("Flu", "LOT123")).isEqualTo("Failed to delete lot number record.");
        }
    }

    /** The text of an exception can hold anything that was sent. The lines are read as a log file shows them. */
    @Test
    void shouldLogTheTraceWithoutTheText_whenTheDatabaseRefuses() {
        when(lots.findByName(any(), any(), anyBoolean())).thenThrow(new IllegalStateException("FAKE failure"));
        try (LogCapture logs = LogCapture.forLogger(VaccineLotController.class)) {
            controller.add("Flu", "LOT123", user, model);
            controller.delete("Flu", "LOT123", model);

            PatternLayout file = PatternLayout.newBuilder().withPattern("%m%n%throwable").build();
            assertThat(logs.events()).hasSize(2).map(file::toSerializable).allSatisfy(line -> assertThat(line)
                    .doesNotContain("FAKE failure").contains("java.lang.IllegalStateException",
                            "at " + VaccineLotController.class.getName() + "."));
        }
    }

    @ParameterizedTest
    @CsvSource({",LOT123", "Flu,", ",", "'',LOT123", "Flu,''", "'   ',LOT123", "Flu,'   '"})
    void shouldAskForBothValues_whenOneIsMissingOrBlank(String prevention, String lotNumber) {
        controller.add(prevention, lotNumber, user, model);
        assertThat(model.getAttribute("resultMsg")).isEqualTo("Both prevention type and lot number are required.");

        controller.delete(prevention, lotNumber, model);
        assertThat(model.getAttribute("resultMsg")).isEqualTo("Both prevention type and lot number are required.");

        verifyNoInteractions(lots);
    }

    @Test
    void shouldPopulateDeleteFormValues_whenOpenedWithParameters() {
        assertThat(controller.showDeleteForm("Flu", "LOT123", model)).isEqualTo("admin/lotnrdeleterecordhtm");
        assertThat(model.getAttribute("prevention")).isEqualTo("Flu");
        assertThat(model.getAttribute("lotnr")).isEqualTo("LOT123");

        assertThat(controller.showDeleteForm(null, null, model)).isEqualTo("admin/lotnrdeleterecordhtm");
        assertThat(model.getAttribute("prevention")).isEqualTo("");
        assertThat(model.getAttribute("lotnr")).isEqualTo("");
    }

    @Test
    void shouldPopulateSearchModel_withLowercasedPrefixAndSafeBounds() {
        PreventionsLotNrs rec = new PreventionsLotNrs();
        rec.setPreventionType("Flu");
        rec.setLotNr("LOT123");
        when(lots.findPagedData("flu%", false, 0, 10)).thenReturn(java.util.List.of(rec));

        assertThat(controller.search("  Flu ", "search_prev", "invalid", "-5", model))
                .isEqualTo("admin/lotnrsearchresults");

        VaccineLotSearchModel view = (VaccineLotSearchModel) model.getAttribute("lotSearch");
        assertThat(view).isNotNull();
        assertThat(view.keyword()).isEqualTo("  Flu ");
        assertThat(view.searchMode()).isEqualTo("search_prev");
        assertThat(view.limit1()).isEqualTo(0);
        assertThat(view.limit2()).isEqualTo(10);
        assertThat(view.lastPageOffset()).isEqualTo(-10);
        assertThat(view.nextPageOffset()).isEqualTo(10);
        assertThat(view.rows()).containsExactly(new VaccineLotSearchModel.Row("Flu", "LOT123"));
    }

    @Test
    void shouldClampLargeOffsets_withoutOverflowingNextPageOffset() {
        when(lots.findPagedData("%", false, Integer.MAX_VALUE - 1000, 1000)).thenReturn(java.util.List.of());

        assertThat(controller.search(null, null, String.valueOf(Integer.MAX_VALUE), "5000", model))
                .isEqualTo("admin/lotnrsearchresults");

        VaccineLotSearchModel view = (VaccineLotSearchModel) model.getAttribute("lotSearch");
        assertThat(view).isNotNull();
        assertThat(view.limit1()).isEqualTo(Integer.MAX_VALUE - 1000);
        assertThat(view.limit2()).isEqualTo(1000);
        assertThat(view.nextPageOffset()).isEqualTo(Integer.MAX_VALUE);
        assertThat(view.rows()).isEmpty();
    }
}
