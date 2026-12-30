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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.MedicationReceipt;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationReceiptFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxInteractionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Favourite edits and deletes: POST-only, own favourites only, and a missing favourite or a
 * malformed id or repeat is a 4xx rather than an NPE or NumberFormatException (#3908).
 *
 * @since 2026-09-24
 */
@DisplayName("Rx favourite writes")
@Tag("unit")
@Tag("prescript")
@Tag("security")
class RxFavoriteWriteUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER_NO = "999998";
    private static final int FAVORITE_ID = 12;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private FavoriteDao favoriteDao;
    private SecurityInfoManager securityInfoManager;
    private Favorite stored;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<RxPatientData> patientDataMock;
    private MockedStatic<RxInteractionData> interactionDataMock;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest("POST", "/rx/updateFavorite2");
        response = new MockHttpServletResponse();
        securityInfoManager = mock(SecurityInfoManager.class);
        favoriteDao = mock(FavoriteDao.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(FavoriteDao.class, favoriteDao);
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq("u"), isNull())).thenReturn(true);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);

        stored = new Favorite();
        stored.setId(FAVORITE_ID);
        stored.setProviderNo(PROVIDER_NO);
        when(favoriteDao.find(FAVORITE_ID)).thenReturn(stored);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (interactionDataMock != null) interactionDataMock.close();
        if (patientDataMock != null) patientDataMock.close();
        loggedInInfoMock.close();
    }

    private String ajaxEdit() throws Exception {
        request.setParameter("method", "ajaxEditFavorite");
        return newController(RxUpdateFavoriteController.class).execute(request, response, Forms.of(RxUpdateFavoriteForm.class, Map.of()));
    }

    private void editParameters(String favoriteId, String repeat) {
        request.setParameter("favoriteId", favoriteId);
        request.setParameter("repeat", repeat);
        request.setParameter("favoriteName", "renamed");
        request.setParameter("takeMin", "1");
        request.setParameter("takeMax", "1");
        request.setParameter("nosubs", "false");
        request.setParameter("prn", "true");
        request.setParameter("customInstr", "false");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"customName,121", "quantity,1025", "favoriteName,51", "duration,1025"})
    void shouldRefuseOversizedFields_whenEditingAFavorite(String field, int size) throws Exception {
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter(field, "a".repeat(size));
        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(favoriteDao, never()).merge(any());
    }

    @Test
    void shouldRefuseANewMissingUpperBound_whenEditingAConfirmedFavorite() throws Exception {
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("takeMin", "2");
        request.setParameter("takeMax", "0");
        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(favoriteDao, never()).merge(any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"3", "NaN", "-1", "invalid", "0.123456789", "1e-50"})
    void shouldRefuseInvalidNewBounds_whenEditingAFavorite(String minimum) throws Exception {
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("takeMin", minimum);
        request.setParameter("takeMax", "2");
        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(favoriteDao, never()).merge(any());
    }

    @ParameterizedTest
    @CsvSource(nullValues = "OMITTED", value = {
            "OMITTED,OMITTED,1,3", "OMITTED,4,1,4", "2,OMITTED,2,3", "1,2,1,2"
    })
    void shouldPreserveOmittedDoseBounds_whenEditingAFavoriteThroughTheForm(
            String minimum, String maximum, float expectedMinimum, float expectedMaximum) throws Exception {
        stored.setTakeMin(1);
        stored.setTakeMax(3);
        var action = newController(RxUpdateFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("favoriteId", String.valueOf(FAVORITE_ID));
        form.put("favoriteName", "renamed");
        form.put("repeat", "0");
        form.put("takeMin", minimum);
        form.put("takeMax", maximum);
        assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.SUCCESS);
        verify(favoriteDao).merge(stored);
        assertThat(stored.getTakeMin()).isEqualTo(expectedMinimum);
        assertThat(stored.getTakeMax()).isEqualTo(expectedMaximum);
    }

    @ParameterizedTest
    @CsvSource({"-1,3,-1,4,true", "1,-1,2,-1,true", "2,0,3,0,true", "2,4,3,0,false",
            "0,0,3,0,false", "1,3,-2,3,false", "1,3,1,-2,false"})
    void shouldRetainOnlyAnExistingMissingDoseMarker_whenEditingTheOtherFavouriteBound(
            float oldMinimum, float oldMaximum, String submittedMinimum, String submittedMaximum,
            boolean accepted) throws Exception {
        stored.setTakeMin(oldMinimum);
        stored.setTakeMax(oldMaximum);
        var action = newController(RxUpdateFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("favoriteId", String.valueOf(FAVORITE_ID));
        form.put("favoriteName", "Reviewed favourite");
        form.put("repeat", "0");
        form.put("takeMin", submittedMinimum);
        form.put("takeMax", submittedMaximum);

        assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(accepted ? PageSupport.SUCCESS : PageSupport.NONE);

        if (accepted) {
            verify(favoriteDao).merge(stored);
            assertThat(stored.getTakeMin()).isEqualTo(Float.parseFloat(submittedMinimum));
            assertThat(stored.getTakeMax()).isEqualTo(Float.parseFloat(submittedMaximum));
        } else {
            assertThat(response.getStatus()).isEqualTo(400);
            verify(favoriteDao, never()).merge(any());
            assertThat(stored.getTakeMin()).isEqualTo(oldMinimum);
            assertThat(stored.getTakeMax()).isEqualTo(oldMaximum);
        }
    }

    @Test
    void shouldKeepARecordedRepeatCount_whenTheFavouriteFormPostsAnEmptyCount() throws Exception {
        stored.setRepeat(2);
        stored.setName("Recorded favourite");
        var action = newController(RxUpdateFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("favoriteId", String.valueOf(FAVORITE_ID));
        form.put("favoriteName", "New name");
        form.put("repeat", "");

        assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verify(favoriteDao, never()).merge(any());
        assertThat(stored.getRecordedRepeat()).isEqualTo(2);
        assertThat(stored.getName()).isEqualTo("Recorded favourite");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"Infinity", "NaN", "-1", "invalid"})
    void shouldRefuseInvalidUpperBoundsWithoutChangingTheSavedFavorite_whenTheFormUpdatesIt(String maximum) throws Exception {
        stored.setTakeMin(1);
        stored.setTakeMax(3);
        var action = newController(RxUpdateFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("favoriteId", String.valueOf(FAVORITE_ID));
        form.put("favoriteName", "renamed");
        form.put("repeat", "0");
        form.put("takeMin", "1");
        form.put("takeMax", maximum);
        assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(favoriteDao, never()).merge(any());
        assertThat(stored.getTakeMin()).isEqualTo(1);
        assertThat(stored.getTakeMax()).isEqualTo(3);
    }

    @Test
    @DisplayName("should save an edit of the caller's own favourite")
    void shouldSaveEdit_whenFavoriteIsOwn() throws Exception {
        editParameters(String.valueOf(FAVORITE_ID), "2");

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(204);
        verify(favoriteDao).merge(stored);
        assertThat(stored.getName()).isEqualTo("renamed");
        assertThat(stored.getRepeat()).isEqualTo(2);
        assertThat(stored.isPrn()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"7, bottle, 7, 7,", "7, bottle, 7 mL, 7, mL", "7, bottle, 8, 8,",
            "1/2, bottle, 1/2 bottle, 1/2, bottle", "7.00, bottle, 7.00 bottle, 7.00, bottle",
            "7, bottle, '', ,", "7, bottle, , 7, bottle", "7.00, bottle, 7.00, 7.00,",
            "1/2, bottle, 1/2 tube, 1/2, tube", "7, bottle, 70 mL, 70, mL", "7,,7,7,",
            "' 7 ', bottle, 7 bottle, ' 7 ', bottle", "7,bottle,7 as directed,7 as directed,"})
    void shouldSaveTheEditedDispenseFields(String quantity, String unit, String submitted,
            String savedQuantity, String savedUnit) throws Exception {
        stored.setQuantity(quantity);
        stored.setUnitName(unit);
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("quantityIncludesUnit", "true");
        if (submitted != null) request.setParameter("quantity", submitted);

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(204);
        verify(favoriteDao).merge(stored);
        assertThat(stored.getQuantity()).isEqualTo(savedQuantity);
        assertThat(stored.getUnitName()).isEqualTo(savedUnit);
    }

    @ParameterizedTest(name = "initialUnit={0}, quantity \"{1}\" -> \"{2}\" ({3}) (ajax={4})")
    @CsvSource(nullValues = "NULL", value = {
            "NULL, 30.0, 30, NULL, true",
            "NULL, .5, 0.5, NULL, true",
            "NULL, 1/2, 1/2, NULL, true",
            "mL, 2.5, 2.5, mL, true",
            "mL, 1/2, 1/2, mL, true",
            "mL, +1/2, +1/2, mL, true",
            "mL, '', '', mL, false",
            "mL, .5 mL, 0.5, mL, true",
            "mL, 2 bottles, 2, bottles, true",
            "mL, 1 prefilled syringe, 1, prefilled syringe, false",
            "mL, 1 bottle (120 mL), 1, bottle (120 mL), false",
            "mL, one bottle, one bottle, NULL, false",
            "NULL, 30.0 mL, 30, mL, false",
            "NULL, .5, 0.5, NULL, false",
            "NULL, 1e25, 10000000000000000000000000, NULL, false",
            "NULL, 1e25 mL, 10000000000000000000000000, mL, false",
            "NULL, 1/2 bottle, 1/2, bottle, false",
            "NULL, 100000000000000000000.00, 100000000000000000000, NULL, false",
            "NULL, 1 bottle (120 mL), 1, bottle (120 mL), false",
            "NULL, NULL, NULL, NULL, false"
    })
    @DisplayName("should write plain decimals and split bounded dispense units for favourite quantities in both edit paths")
    void shouldNormalizeNumericQuantity_whenEditingFavorite(String initialUnit, String submitted,
                                                            String expectedQuantity, String expectedUnit,
                                                            boolean ajax) throws Exception {
        stored.setUnitName(initialUnit);
        if (ajax) {
            editParameters(String.valueOf(FAVORITE_ID), "0");
            request.setParameter("quantity", submitted);
            assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(204);
        } else {
            RxUpdateFavoriteController action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", String.valueOf(FAVORITE_ID));
            form.put("favoriteName", "renamed");
            form.put("repeat", "0");
            form.put("takeMin", "1");
            form.put("takeMax", "1");
            form.put("quantity", submitted);
            assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(stored.getQuantity()).isEqualTo(expectedQuantity);
        assertThat(stored.getUnitName()).isEqualTo(expectedUnit);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
        "1 prefilled syringe, 1, prefilled syringe",
        ".5 prefilled syringe, 0.5, prefilled syringe",
        "1 bottle (120 mL), 1, bottle (120 mL)",
        "one bottle, one bottle, NULL",
        "1 to 2 bottles, 1 to 2 bottles, NULL",
        "2 bottles, 2, bottles"
    })
    void shouldStageReplacementDispenseUnit_whenEditedFavoriteIsUsed(String replacement, String amount, String unit)
            throws Exception {
        stored.setBn("SYNTHETIC MEDICATION");
        stored.setGcnSeqno("12345");
        stored.setQuantity("2.5");
        stored.setUnitName("mL");
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("quantity", replacement);
        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(204);

        RxSessionBean bean = openRxForWrite(1001);
        assertThat(useFav2(String.valueOf(FAVORITE_ID))).isEqualTo("useFav2");

        assertThat(bean.getStashSize()).isOne();
        assertThat(bean.getStashItem(0).getQuantity()).isEqualTo(amount);
        assertThat(bean.getStashItem(0).getUnitName()).isEqualTo(unit);
    }

    @Test
    void shouldKeepTheRecordedAmount_whenItsDecimalExpansionWouldExceedTheStorageLimit() throws Exception {
        String amount = "1e-1025";
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("quantity", amount);
        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(stored.getQuantity()).isEqualTo(amount);
    }

    @Test
    void shouldKeepTheSeparateUnit_whenTheAmountOnlyFormEchoesTheSavedQuantity() throws Exception {
        stored.setQuantity("7");
        stored.setUnitName("bottle");
        var action = newController(RxUpdateFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("favoriteId", String.valueOf(FAVORITE_ID));
        form.put("favoriteName", "renamed");
        form.put("repeat", "0");
        form.put("quantity", "7");

        assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.SUCCESS);
        verify(favoriteDao).merge(stored);
        assertThat(stored.getQuantity()).isEqualTo("7");
        assertThat(stored.getUnitName()).isEqualTo("bottle");
    }

    @ParameterizedTest
    @CsvSource({"50,7", "51,7", "50,8", "51,8"})
    void shouldRetainTheCompletePackage_whenItsUnitIsAtTheStorageLimit(int unitLength, String amount) throws Exception {
        String unit = "bottle (" + " ".repeat(unitLength - "bottle (120 mL)".length()) + "120 mL)";
        String supply = amount + " " + unit;
        stored.setQuantity("7");
        stored.setUnitName("tablet");
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("quantityIncludesUnit", "true");
        request.setParameter("quantity", supply);

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(204);
        verify(favoriteDao).merge(stored);
        assertThat(stored.getQuantity()).isEqualTo(unitLength == 50 ? amount : supply);
        assertThat(stored.getUnitName()).isEqualTo(unitLength == 50 ? unit : null);
    }

    @ParameterizedTest
    @CsvSource({"1024,204", "1025,400"})
    void shouldRefuseAnOversizeAmountWithoutSavingAPartialFavorite_whenTheUnitFits(int length, int status) throws Exception {
        String amount = "9".repeat(length);
        stored.setQuantity("7");
        stored.setUnitName("tablet");
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("quantityIncludesUnit", "true");
        request.setParameter("quantity", amount + " mL");

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(status);
        if (status == 204) {
            verify(favoriteDao).merge(stored);
            assertThat(stored.getQuantity()).isEqualTo(amount);
            assertThat(stored.getUnitName()).isEqualTo("mL");
        } else {
            verify(favoriteDao, never()).merge(any());
            assertThat(stored.getQuantity()).isEqualTo("7");
            assertThat(stored.getUnitName()).isEqualTo("tablet");
        }
    }

    @Test
    void shouldNormalizeEmbeddedUnit_whenEditingLegacyFavoriteWithCombinedField() throws Exception {
        stored.setQuantity("2 bottles");
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("quantityIncludesUnit", "true");
        request.setParameter("quantity", "2 bottles");

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(stored.getQuantity()).isEqualTo("2");
        assertThat(stored.getUnitName()).isEqualTo("bottles");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,0,2", "false,0,2", "true,missing,missing", "false,missing,missing"})
    void shouldStageTheEditedQuantityAndExactRepeat_whenTheFullFavoriteFormEchoesTheOldFooter(
            boolean ajax, String oldCount, String newCount) throws Exception {
        Integer oldRepeat = "missing".equals(oldCount) ? null : Integer.valueOf(oldCount);
        Integer newRepeat = "missing".equals(newCount) ? null : Integer.valueOf(newCount);
        stored.setRecordedRepeat(oldRepeat);
        stored.setQuantity("21");
        stored.setUnitName("cap");
        stored.setCustomName(null);
        String directions = "Recorded product\nTake one capsule daily";
        String original = directions + "\nQty:21 cap" + (oldRepeat == null ? "" : " Repeats:" + oldRepeat);
        stored.setSpecial(original);
        if (ajax) {
            editParameters(String.valueOf(FAVORITE_ID), java.util.Objects.toString(newRepeat, ""));
            request.setParameter("special", original);
            request.setParameter("customName", "");
            request.setParameter("quantity", "30 cap");
            request.setParameter("quantityIncludesUnit", "true");
            assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(204);
        } else {
            var action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", String.valueOf(FAVORITE_ID));
            form.put("favoriteName", "Edited");
            form.put("repeat", java.util.Objects.toString(newRepeat, ""));
            form.put("quantity", "30 cap");
            form.put("customName", "");
            form.put("special", original);
            assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(stored.getSpecial()).isEqualTo(directions);
        assertThat(stored.getRecordedRepeat()).isEqualTo(newRepeat);
        assertThat(stored.getCustomName()).isNull();
        var data = new RxPrescriptionData();
        var card = data.newPrescription(PROVIDER_NO, 42, data.getFavorite(FAVORITE_ID));
        card.requireSafeImportedRenewal();
        assertThat(card.getRecordedQuantity()).isEqualTo("30");
        assertThat(card.getRecordedRepeat()).isEqualTo(newRepeat);
        assertThat(card.getRecordedUnitName()).isEqualTo("cap");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseUnreconciledFavoriteDirections_withoutChangingStoredData(boolean ajax) throws Exception {
        stored.setSpecial("Take once");
        stored.setQuantity("21");
        stored.setUnitName("cap");
        String conflictingDirections = "Take once\nQty:99 cap Repeats:8";
        if (ajax) {
            editParameters(String.valueOf(FAVORITE_ID), "2");
            request.setParameter("quantity", "30 cap");
            request.setParameter("special", conflictingDirections);
            ajaxEdit();
        } else {
            var action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", String.valueOf(FAVORITE_ID));
            form.put("favoriteName", "Reviewed favourite");
            form.put("repeat", "2");
            form.put("quantity", "30");
            form.put("special", conflictingDirections);
            assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);
        }
        verify(favoriteDao, never()).merge(any());
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dispensing");
        assertThat(stored.getQuantity()).isEqualTo("21");
        assertThat(stored.getSpecial()).isEqualTo("Take once");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"Rename,204", "NuLl,400"})
    void shouldClearIngredientsOnlyOnAValidProductRename_whenEditingACustomFavorite(String name, int status)
            throws Exception {
        stored.setName("Custom favorite");
        stored.setCustomName("Original");
        stored.setMedicationComponents("recorded ingredients");
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("customName", name);
        ajaxEdit();
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(stored.getCustomName()).isEqualTo(status == 204 ? name : "Original");
        assertThat(stored.getMedicationComponents()).isEqualTo(status == 204 ? null : "recorded ingredients");
    }

    @ParameterizedTest
    @CsvSource({"true,2 bottles,false,120 mL", "false,2 bottles,false,120 mL",
            "true,2 vials,false,ABSENT", "true,2 bottles,true,ABSENT"})
    void shouldUpdateTheMeasuredFooter_whenEditingTheFavoriteQuantityOrRepeats(
            boolean ajax, String quantity, boolean differentProduct, String expectedSize) throws Exception {
        stored.setQuantity("1");
        stored.setUnitName("bottle");
        stored.setRepeat(1);
        String old = "Take as directed\nQty:1 bottle (120 mL) Repeats:1";
        stored.setSpecial(old);
        if (ajax) {
            editParameters(String.valueOf(FAVORITE_ID), "3");
            request.setParameter("special", old);
            if (differentProduct) request.setParameter("customName", "Another product");
            request.setParameter("quantity", quantity);
            request.setParameter("quantityIncludesUnit", "true");
            ajaxEdit();
            assertThat(response.getStatus()).isEqualTo(204);
        } else {
            var edit = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", String.valueOf(FAVORITE_ID));
            form.put("favoriteName", "Edited");
            form.put("repeat", "3");
            form.put("quantity", quantity);
            form.put("special", old);
            assertThat(edit.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.SUCCESS);
        }
        assertThat(stored.getRecordedRepeat()).isEqualTo(3);
        assertThat(stored.getSpecial()).contains("Take as directed").doesNotContain("Repeats:1");
        if ("ABSENT".equals(expectedSize)) assertThat(stored.getSpecial()).doesNotContain("120 mL");
        else assertThat(stored.getSpecial()).contains(expectedSize, "Repeats:3");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldKeepTheOnlyWrittenRefillCount_whenRenamingAFavourite(boolean ajax) throws Exception {
        String directions = "Take daily\nQty:21 cap Repeats:3";
        stored.setQuantity("21");
        stored.setUnitName("cap");
        stored.setRecordedRepeat(null);
        stored.setSpecial(directions);
        if (ajax) {
            editParameters(String.valueOf(FAVORITE_ID), "");
            request.setParameter("special", directions);
            ajaxEdit();
        } else {
            var action = newController(RxUpdateFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("favoriteId", String.valueOf(FAVORITE_ID));
            form.put("favoriteName", "Renamed");
            form.put("repeat", "");
            form.put("special", directions);
            assertThat(action.execute(request, response, Forms.of(RxUpdateFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);
        }
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dispensing");
        verify(favoriteDao, never()).merge(any());
        assertThat(stored.getSpecial()).isEqualTo(directions);
    }

    @Test
    void shouldRejectAnEmptyRepeat_whenTheFavoriteAlreadyHasACount() throws Exception {
        stored.setRepeat(1);
        editParameters(String.valueOf(FAVORITE_ID), "");
        ajaxEdit();
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(stored.getRecordedRepeat()).isEqualTo(1);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"Y", "D"})
    void shouldPreserveTheDurationUnit_whenOnlyTheFavoriteNameChanges(String unit) throws Exception {
        stored.setDuration("7");
        stored.setDurationUnit(unit);
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("favoriteName", "Name only");
        request.setParameter("duration", "7");
        request.setParameter("durationUnit", unit == null ? "" : unit);
        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(stored.getDuration()).isEqualTo("7");
        assertThat(stored.getDurationUnit()).isEqualTo(unit);
    }

    @Test
    void shouldShowAndEditCompleteSupply_whenFavoriteIsReopened() throws Exception {
        when(favoriteDao.findByProviderNo(PROVIDER_NO)).thenReturn(java.util.List.of(stored));
        RxPrescriptionData data = new RxPrescriptionData();
        stored.setQuantity("1");
        stored.setUnitName("bottle");
        editParameters(String.valueOf(FAVORITE_ID), "0");
        request.setParameter("quantityIncludesUnit", "true");
        request.setParameter("quantity", "2 bottles");
        request.setParameter("duration", "");
        request.setParameter("durationUnit", "D");

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(204);
        var reopened = data.getFavorites(PROVIDER_NO)[0];
        assertThat(reopened.getQuantity()).isEqualTo("2");
        assertThat(reopened.getQuantityWithUnit()).isEqualTo("2 bottles");
        assertThat(reopened.getDuration()).isNull();
        assertThat(reopened.getDurationUnit()).isNull();

        request.setParameter("quantity", reopened.getQuantityWithUnit());
        request.setParameter("favoriteName", "name-only edit");
        ajaxEdit();
        assertThat(data.getFavorites(PROVIDER_NO)[0].getQuantityWithUnit()).isEqualTo("2 bottles");

        request.setParameter("quantity", "2");
        request.setParameter("duration", "1");
        request.setParameter("durationUnit", "W");
        ajaxEdit();
        assertThat(stored.getUnitName()).isNull();
        assertThat(stored.getDuration()).isEqualTo("1");
        assertThat(stored.getDurationUnit()).isEqualTo("W");
    }

    @Test
    @DisplayName("should answer 404 without an NPE when the favourite does not exist")
    void shouldReturnNotFound_whenFavoriteMissing() throws Exception {
        editParameters("99", "2");

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        verify(favoriteDao, never()).merge(any());
    }

    @Test
    @DisplayName("should refuse to edit another provider's favourite")
    void shouldReturnForbidden_whenFavoriteBelongsToAnotherProvider() throws Exception {
        stored.setProviderNo("123456");
        editParameters(String.valueOf(FAVORITE_ID), "2");

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(stored.getName()).isNull();
        verify(favoriteDao, never()).merge(any());
    }

    @ParameterizedTest(name = "favoriteId=\"{0}\"")
    @ValueSource(strings = {"", "abc", "1.5", "12345678901"})
    @DisplayName("should answer 400 for a malformed favourite id")
    void shouldReturnBadRequest_whenFavoriteIdMalformed(String favoriteId) throws Exception {
        editParameters(favoriteId, "2");

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(favoriteDao);
    }

    @ParameterizedTest(name = "repeat=\"{0}\"")
    @ValueSource(strings = {"two", "-1"})
    @DisplayName("should answer 400 for a malformed repeat count")
    void shouldReturnBadRequest_whenRepeatMalformed(String repeat) throws Exception {
        editParameters(String.valueOf(FAVORITE_ID), repeat);

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(favoriteDao);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should refuse a non-POST favourite edit or delete before loading anything")
    void shouldRejectWrite_whenMethodIsNotPost(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        editParameters(String.valueOf(FAVORITE_ID), "2");

        assertThat(ajaxEdit()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        response = new MockHttpServletResponse();
        RxDeleteFavoriteController delete = newController(RxDeleteFavoriteController.class);
        assertThat(PageRequests.answer(delete, securityInfoManager, request, response, String.valueOf(FAVORITE_ID))).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);

        verifyNoInteractions(favoriteDao);
    }

    @Test
    @DisplayName("should delete only the caller's own favourite")
    void shouldDeleteOnlyOwnFavorite_whenDeleting() throws Exception {
        RxDeleteFavoriteController delete = newController(RxDeleteFavoriteController.class);
        assertThat(delete.execute(request, response, String.valueOf(FAVORITE_ID))).isEqualTo(PageSupport.SUCCESS);
        verify(favoriteDao).remove(FAVORITE_ID);

        stored.setProviderNo("123456");
        response = new MockHttpServletResponse();
        RxDeleteFavoriteController foreign = newController(RxDeleteFavoriteController.class);
        assertThat(foreign.execute(request, response, String.valueOf(FAVORITE_ID))).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(403);
        verify(favoriteDao).remove(FAVORITE_ID);
    }

    @ParameterizedTest
    @CsvSource({",,,true", "Recorded custom name,,,true", ",Brand,,false", ",,Generic,false",
            "Recorded custom name,Brand,Generic,true"})
    void shouldChooseTheCorrectNameEditor_whenOpeningASavedFavourite(
            String customName, String brand, String generic, boolean customEditor) {
        stored.setCustomName(customName);
        stored.setBn(brand);
        stored.setGn(generic);

        var favourite = new RxPrescriptionData().getFavorite(FAVORITE_ID);

        assertThat(favourite.usesCustomNameEditor()).isEqualTo(customEditor);
        assertThat(favourite.getCustomName()).isEqualTo(customName);
        assertThat(favourite.getBN()).isEqualTo(brand);
        assertThat(favourite.getGN()).isEqualTo(generic);
    }

    private enum DispenseUnitSource { NATIVE, CONFIRMED_IMPORT, HISTORICAL_DOSE_COPY, UNCONFIRMED_IMPORT, NON_AUTHORITATIVE_IMPORT, RENEWED_COPY, RENEWED_UNCONFIRMED }

    @ParameterizedTest(name = "saved prescription, {0}, AJAX={1}")
    @CsvSource({
            "NATIVE,false", "NATIVE,true",
            "CONFIRMED_IMPORT,false", "CONFIRMED_IMPORT,true",
            "HISTORICAL_DOSE_COPY,false", "HISTORICAL_DOSE_COPY,true",
            "UNCONFIRMED_IMPORT,false", "UNCONFIRMED_IMPORT,true",
            "NON_AUTHORITATIVE_IMPORT,false", "NON_AUTHORITATIVE_IMPORT,true",
            "RENEWED_COPY,false", "RENEWED_COPY,true", "RENEWED_UNCONFIRMED,false", "RENEWED_UNCONFIRMED,true"
    })
    void shouldCopyOnlyAConfirmedDispenseUnit_whenSavingAPrescriptionAsAFavourite(
            DispenseUnitSource source, boolean ajax) throws Exception {
        openRxForWrite(1001);
        var drugDao = mock(DrugDao.class);
        registerMock(DrugDao.class, drugDao);
        var receipts = mock(CdsImportPreparationDao.class);
        registerMock(CdsImportPreparationDao.class, receipts);
        var drug = new Drug();
        drug.setId(77);
        drug.setDemographicId(1001);
        drug.setCustomName("Synthetic inhaler");
        drug.setSpecial("Use as directed");
        drug.setQuantity("2");
        drug.setUnit("puff");
        String storedUnit = switch (source) {
            case CONFIRMED_IMPORT -> "canister";
            case NON_AUTHORITATIVE_IMPORT -> null;
            default -> "puff";
        };
        drug.setUnitName(storedUnit);
        drug.setRepeat(null);
        boolean renewed = source == DispenseUnitSource.RENEWED_COPY || source == DispenseUnitSource.RENEWED_UNCONFIRMED;
        Drug imported = drug;
        if (renewed) {
            imported = new Drug();
            imported.setId(76);
            imported.setDemographicId(1001);
            imported.setCustomName(drug.getCustomName());
            imported.setUnit("puff");
            imported.setUnitName(storedUnit);
            imported.setCdsCurrentness("CURRENT");
            imported.archive(Drug.REPRESCRIBED, drug.getCreateDate());
            when(drugDao.findByDemographicId(1001)).thenReturn(List.of(drug, imported));
        } else if (source != DispenseUnitSource.NATIVE) {
            drug.setCdsCurrentness("CURRENT");
            drug.setCdsDoseText("1");
            drug.setCdsProjectionIncomplete(false);
            drug.setNoSubs(false);
            drug.setNonAuthoritative(source == DispenseUnitSource.NON_AUTHORITATIVE_IMPORT);
            drug.setTakeMin(1f);
            drug.setTakeMax(1f);
        }
        var receiptTarget = java.util.Set.of("drugs/" + imported.getId());
        if (source == DispenseUnitSource.CONFIRMED_IMPORT || source == DispenseUnitSource.HISTORICAL_DOSE_COPY
                || source == DispenseUnitSource.RENEWED_COPY) {
            String importedQuantityUnit = source == DispenseUnitSource.CONFIRMED_IMPORT ? "canister" : null;
            var receipt = CdsMedicationReceiptFixture.receipt(imported, "puff", importedQuantityUnit, true, storedUnit);
            var configuration = mock(CdsImportConfigurationService.class);
            registerMock(CdsImportConfigurationService.class, configuration);
            when(configuration.nativeBaselineKeys()).thenReturn(CdsMedicationReceiptFixture.KEYS);
            doAnswer(call -> {
                Consumer<MedicationReceipt> accept = call.getArgument(2);
                accept.accept(receipt);
                return null;
            }).when(receipts).forEachMedicationReceipt(eq(1001), eq(receiptTarget), any());
        }
        when(drugDao.find(77)).thenReturn(drug);
        when(favoriteDao.createOrFind(any(Favorite.class))).thenAnswer(call -> {
            Favorite favorite = call.getArgument(0);
            favorite.setId(44);
            return favorite;
        });

        var action = newController(RxAddFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        if (ajax) {
            request.setParameter("parameterValue", "addFav2");
            request.setParameter("drugId", "77");
            request.setParameter("favoriteName", "My inhaler");
        } else {
            form.put("drugId", "77");
            form.put("favoriteName", "My inhaler");
        }
        action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form));

        if (source == DispenseUnitSource.NON_AUTHORITATIVE_IMPORT) {
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("cds-reconciliation");
            verifyNoInteractions(favoriteDao);
        } else if (source == DispenseUnitSource.UNCONFIRMED_IMPORT || source == DispenseUnitSource.RENEWED_UNCONFIRMED) {
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dispensing");
            verifyNoInteractions(favoriteDao);
        } else {
            assertThat(response.getStatus()).isEqualTo(200);
            var favorite = org.mockito.ArgumentCaptor.forClass(Favorite.class);
            verify(favoriteDao).createOrFind(favorite.capture());
            assertThat(favorite.getValue().getQuantity()).isEqualTo("2");
            assertThat(favorite.getValue().getUnitName())
                    .isEqualTo(source == DispenseUnitSource.HISTORICAL_DOSE_COPY || source == DispenseUnitSource.RENEWED_COPY
                            ? null : storedUnit);
            assertThat(favorite.getValue().getRecordedRepeat()).isNull();
            assertThat(favorite.getValue().getSpecial()).isEqualTo("Use as directed");
        }
        if (source == DispenseUnitSource.NATIVE || storedUnit == null) verifyNoInteractions(receipts);
        else verify(receipts).forEachMedicationReceipt(eq(1001), eq(receiptTarget), any());
        assertThat(drug.getUnit()).isEqualTo("puff");
        assertThat(drug.getUnitName()).isEqualTo(storedUnit);
        assertThat(drug.getSpecial()).isEqualTo("Use as directed");
    }

    @ParameterizedTest
    @CsvSource({"rx,", "rx,''", "rx,nope", "carlosrx,", "carlosrx,''", "carlosrx,nope"})
    void shouldRefuseUnknownFavoriteOperation_beforeSavingAStagedDrug(String page, String selector) throws Exception {
        var bean = openRxForWrite(1001);
        var card = reviewedFavoriteCard(page, bean);
        if (selector != null) request.setParameter("parameterValue", selector);

        String outcome = PageRequests.answer(newController(RxAddFavoriteController.class), "addFavorite2",
                securityInfoManager, request, response);

        assertThat(outcome).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
        verify(card, never()).AddToFavorites(anyString(), anyString());
        assertThat(bean.getStashList()).containsExactly(card);
    }

    @ParameterizedTest
    @CsvSource({"rx,77,404", "carlosrx,77,404", "rx,abc,400", "carlosrx,1.5,400"})
    void shouldRefuseUnsupportedFavoriteOperation_beforeLoadingASavedDrug(String page, String id, int status)
            throws Exception {
        var drugs = mock(DrugDao.class);
        var controller = newController(RxAddFavoriteController.class, drugs);
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(true);
        request.setRequestURI("/" + page + "/addFavorite2");
        request.setParameter("parameterValue", "1");
        request.setParameter("drugId", id);
        request.setParameter("favoriteName", "FAKE favourite");

        assertThat(PageRequests.answer(controller, "addFavorite2", securityInfoManager, request, response))
                .isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(status);
        verifyNoInteractions(drugs, favoriteDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldSaveTheReviewedFavorite_onTheAjaxAddress(String page) throws Exception {
        var bean = openRxForWrite(1001);
        var card = reviewedFavoriteCard(page, bean);
        request.setParameter("parameterValue", "addFav2");

        assertThat(PageRequests.answer(newController(RxAddFavoriteController.class), "addFavorite2",
                securityInfoManager, request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(card).AddToFavorites(PROVIDER_NO, "FAKE favourite");
        assertThat(bean.getStashList()).containsExactly(card);
    }

    private RxPrescriptionData.Prescription reviewedFavoriteCard(String page, RxSessionBean bean) {
        var card = mock(RxPrescriptionData.Prescription.class);
        when(card.getRandomId()).thenReturn(42L);
        when(card.getDraftRevision()).thenReturn("FAKE revision");
        when(card.AddToFavorites(PROVIDER_NO, "FAKE favourite")).thenReturn(true);
        bean.getStashList().add(card);
        request.setRequestURI("/" + page + "/addFavorite2");
        request.setParameter("randomId", "42");
        request.setParameter("favoriteName", "FAKE favourite");
        request.setParameter("draftRevision", "FAKE revision");
        request.setParameter("calculationAck", "0");
        return card;
    }

    @ParameterizedTest(name = "AJAX={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("a concurrent close cannot change which medication is added to favourites")
    void shouldFavoriteRequestedCard_whenAnotherWindowClosesPrecedingCard(boolean ajax) throws Exception {
        openRxForWrite(1001);
        try (ConcurrentRxStashClose bean = new ConcurrentRxStashClose(111)) {
            bean.setDemographicNo(1001);
            bean.setProviderNo(PROVIDER_NO);
            RxPrescriptionData.Prescription first = mock(RxPrescriptionData.Prescription.class);
            RxPrescriptionData.Prescription selected = mock(RxPrescriptionData.Prescription.class);
            RxPrescriptionData.Prescription third = mock(RxPrescriptionData.Prescription.class);
            when(first.getRandomId()).thenReturn(111L);
            when(selected.getRandomId()).thenReturn(222L);
            when(selected.getDraftRevision()).thenReturn("selected-revision");
            when(selected.AddToFavorites(PROVIDER_NO, "chosen")).thenReturn(true);
            request.setParameter("draftRevision", "selected-revision");
            request.setParameter("calculationAck", "0");
            when(third.getRandomId()).thenReturn(333L);
            bean.getStashList().addAll(List.of(first, selected, third));
            RxSessionBeanResolver.register(request.getSession(), bean);
            RxAddFavoriteController add = newController(RxAddFavoriteController.class);
            Map<String, Object> form = new HashMap<>();
            if (ajax) {
                request.setParameter("randomId", "222");
                request.setParameter("favoriteName", "chosen");
                assertThat(add.addFav2(request, response)).isEqualTo(PageSupport.NONE);
            } else {
                request.setParameter("randomId", "222");
                form.put("favoriteName", "chosen");
                assertThat(add.execute(request, response, Forms.of(RxAddFavoriteForm.class, form))).isEqualTo(PageSupport.SUCCESS);
            }
            bean.awaitCompletion();

            verify(selected).AddToFavorites(PROVIDER_NO, "chosen");
            verify(first, never()).AddToFavorites(anyString(), anyString());
            verify(third, never()).AddToFavorites(anyString(), anyString());
            assertThat(bean.getStashList()).containsExactly(selected, third);
        }
    }

    @ParameterizedTest
    @CsvSource({"capsule, 200", "tablet, 200", "vial, 400", "duplicate, 400", "blank, 400", "missing, 400"})
    void shouldAcceptOnlyOfferedForms_whenUpdatingTheReviewedCard(String choice, int status) throws Exception {
        var bean = openRxForWrite(1001);
        var data = new RxPrescriptionData();
        var card = data.newPrescription(PROVIDER_NO, 1001, data.getFavorite(FAVORITE_ID));
        card.setRandomId(42L);
        card.setCustomName("Synthetic medication");
        card.setDrugForm("tablet");
        card.setDrugFormList("missing".equals(choice) ? null : "tablet, capsule");
        bean.getStashList().add(card);
        request.setParameter("randomId", "42");
        request.setParameter("favoriteName", "Reviewed medication");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", "0");
        if ("duplicate".equals(choice)) {
            request.setParameter("favoriteDrugForm", new String[] {"tablet", "capsule"});
        } else {
            request.setParameter("favoriteDrugForm", "blank".equals(choice) ? " " : " " + choice);
        }
        when(favoriteDao.createOrFind(any(Favorite.class))).thenAnswer(call -> {
            Favorite favorite = call.getArgument(0);
            favorite.setId(44);
            return favorite;
        });

        newController(RxAddFavoriteController.class).addFav2(request, response);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(card.getDrugForm()).isEqualTo("tablet");
        if (status == 200) {
            var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
            verify(favoriteDao).createOrFind(saved.capture());
            assertThat(saved.getValue().getDrugForm()).isEqualTo(choice);
        } else {
            verify(favoriteDao, never()).createOrFind(any());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRecheckDirections_whenFavoriteFormMakesOdAmbiguous(boolean parsed) throws Exception {
        var bean = openRxForWrite(1001);
        var card = new RxPrescriptionData.Prescription(0, PROVIDER_NO, 1001);
        card.setRandomId(42L);
        card.setBrandName("Synthetic medication");
        card.setDrugForm("SOLUTION");
        card.setDrugFormList("SOLUTION, OPHTHALMIC SOLUTION");
        card.setSpecial("1 OD x 7 days");
        if (parsed) {
            StagedSigCalculator.applyStagedInstructions(card, card.getSpecial());
            card.advanceCalculationSequence();
        }
        assertThat(StagedSigNoticeFormatter.localizedPolicyViolations(card, request)).isEmpty();
        bean.getStashList().add(card);
        request.setParameter("randomId", "42");
        request.setParameter("favoriteName", "Reviewed medication");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        request.setParameter("favoriteDrugForm", "OPHTHALMIC SOLUTION");
        when(favoriteDao.createOrFind(any(Favorite.class))).thenReturn(stored);

        newController(RxAddFavoriteController.class).addFav2(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("policy");
        assertThat(card.getDrugForm()).isEqualTo("SOLUTION");
        assertThat(card.getSpecial()).isEqualTo("1 OD x 7 days");
        verify(favoriteDao, never()).createOrFind(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"enteredInError", Drug.ARCHIVED_REASON_LT_ENABLED})
    void shouldRefuseFavoritesFromVoidedOrSupersededOrders(String reason) throws Exception {
        openRxForWrite(1001);
        var drug = new Drug();
        drug.setId(77);
        drug.setDemographicId(1001);
        drug.setArchived(true);
        drug.setArchivedReason(reason);
        var drugs = mock(DrugDao.class);
        registerMock(DrugDao.class, drugs);
        when(drugs.find(77)).thenReturn(drug);
        request.setParameter("drugId", "77");
        request.setParameter("favoriteName", "Prior medication");

        newController(RxAddFavoriteController.class).addFav2(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("voided-order");
        verifyNoInteractions(favoriteDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRejectPrescriptionNotes_whenAddingAMedicationFavorite(boolean saved) throws Exception {
        var bean = openRxForWrite(1001);
        if (saved) {
            var drug = new Drug();
            drug.setId(77);
            drug.setDemographicId(1001);
            drug.setCustomNote(true);
            var drugs = mock(DrugDao.class);
            registerMock(DrugDao.class, drugs);
            when(drugs.find(77)).thenReturn(drug);
            request.setParameter("drugId", "77");
        } else {
            var note = new RxPrescriptionData().newPrescription(PROVIDER_NO, 1001);
            note.setCustomNote(true);
            note.setCustomName("Follow-up");
            note.setSpecial("Bring your medication list to your next visit");
            note.setRandomId(42L);
            bean.getStashList().add(note);
            request.setParameter("randomId", "42");
            request.setParameter("draftRevision", note.getDraftRevision());
            request.setParameter("calculationAck", "0");
        }
        request.setParameter("favoriteName", "Follow-up");

        newController(RxAddFavoriteController.class).addFav2(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        verifyNoInteractions(favoriteDao);
    }

    @ParameterizedTest
    @CsvSource({"true, true", "false, true", "true, false", "false, false"})
    void shouldFavoriteOnlyTheReviewedDirections_whenRenamingAnIssuedCard(
            boolean supplyOverrides, boolean hasSeparateInstruction) throws Exception {
        var bean = openRxForWrite(1001);
        var data = new RxPrescriptionData();
        var card = data.newPrescription(PROVIDER_NO, 1001, data.getFavorite(FAVORITE_ID));
        card.setRandomId(42L);
        String directions = "Take one tablet daily";
        String issued = "Previous product\n" + directions + "\nOld pharmacy note\nQty:30 Repeats:0";
        card.setQuantity("30");
        card.setRepeat(0);
        card.useIssuedText(issued, directions);
        if (hasSeparateInstruction) card.setSpecialInstruction("Dispense in weekly blister packs");
        card.setCustomName("Replacement product");
        bean.getStashList().add(card);
        request.setParameter("randomId", "42");
        request.setParameter("favoriteName", "Reviewed medication");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", "0");
        if (supplyOverrides) request.setParameter("favoriteNoSubstitutions", "true");
        when(favoriteDao.createOrFind(any(Favorite.class))).thenAnswer(call -> {
            Favorite favorite = call.getArgument(0);
            favorite.setId(44);
            return favorite;
        });

        newController(RxAddFavoriteController.class).addFav2(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
        verify(favoriteDao).createOrFind(saved.capture());
        String expected = hasSeparateInstruction ? directions + "\nDispense in weekly blister packs" : directions;
        assertThat(saved.getValue().getSpecial()).isEqualTo(expected);
        assertThat(saved.getValue().getCustomName()).isEqualTo("Replacement product");
        assertThat(card.getSpecial()).isEqualTo(issued);
    }

    @ParameterizedTest
    @CsvSource({"true, false, 200", "false, true, 200", "omitted, true, 200", "invalid, true, 400",
            "duplicate, true, 400", "false, true, 409"})
    void shouldCopySubstitutionChoiceWithoutEditingTheDraft_whenAddingFavorite(
            String choice, boolean original, int expectedStatus) throws Exception {
        var bean = openRxForWrite(1001);
        var data = new RxPrescriptionData();
        var card = data.newPrescription(PROVIDER_NO, 1001, data.getFavorite(FAVORITE_ID));
        card.setRandomId(42L);
        card.setCustomName("Synthetic medication");
        card.setNosubs(original);
        bean.getStashList().add(card);
        request.setParameter("randomId", "42");
        request.setParameter("favoriteName", "Reviewed medication");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", "0");
        if ("duplicate".equals(choice)) {
            request.setParameter("favoriteNoSubstitutions", new String[] {"true", "false"});
        } else if (!"omitted".equals(choice)) {
            request.setParameter("favoriteNoSubstitutions", choice);
        }
        when(favoriteDao.createOrFind(any(Favorite.class))).thenAnswer(call -> {
            if (expectedStatus == 409) throw new Drug.InvalidDoseRangeException();
            Favorite favorite = call.getArgument(0);
            favorite.setId(44);
            return favorite;
        });

        newController(RxAddFavoriteController.class).addFav2(request, response);

        assertThat(response.getStatus()).isEqualTo(expectedStatus);
        assertThat(card.getNosubs()).isEqualTo(original);
        if (expectedStatus == 400) {
            verify(favoriteDao, never()).createOrFind(any());
        } else {
            if (expectedStatus == 409) assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dose-range");
            var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
            verify(favoriteDao).createOrFind(saved.capture());
            assertThat(saved.getValue().isNosubs()).isEqualTo("omitted".equals(choice) ? original : Boolean.parseBoolean(choice));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"current", "staleRevision", "staleSequence", "missing", "duplicate", "policyAjax", "policyForm", "writtenRefill"})
    void shouldCopyOnlyTheAcknowledgedMinimumDoseIntoTheFavorite(String submission) throws Exception {
        var bean = openRxForWrite(1001);
        var data = new RxPrescriptionData();
        stored.setRecordedRepeat(null);
        var card = data.newPrescription(PROVIDER_NO, 1001, data.getFavorite(FAVORITE_ID));
        if ("writtenRefill".equals(submission)) {
            card.setQuantity("30");
            card.setUnitName("tablets");
            card.setSpecial("Take daily\nQty:30 tablets Repeats:3");
        }
        card.setRandomId(42L);
        card.setCustomName("Synthetic medication");
        card.setTakeMin(1);
        card.setTakeMax(2);
        var edited = card.copyForCalculation();
        edited.setTakeMin(2);
        card.applyCalculation(edited, 3);
        bean.getStashList().add(card);
        request.setParameter("randomId", "42");
        request.setParameter("favoriteName", "Reviewed dose");
        if (!"missing".equals(submission)) {
            request.setParameter("draftRevision", "staleRevision".equals(submission) ? "old" : card.getDraftRevision());
            request.setParameter("calculationAck", "staleSequence".equals(submission) ? "2" : "3");
        }
        if ("duplicate".equals(submission)) request.addParameter("calculationAck", "2");
        when(favoriteDao.createOrFind(any(Favorite.class))).thenAnswer(call -> {
            Favorite favorite = call.getArgument(0);
            favorite.setId(44);
            return favorite;
        });
        var action = newController(RxAddFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        if (submission.startsWith("policy")) card.setPolicyViolations(List.of("Medication requires review"));
        if ("policyForm".equals(submission)) {
            form.put("favoriteName", "Reviewed dose");
            form.put("stashId", "0");
            action.execute(request, response, Forms.of(RxAddFavoriteForm.class, form));
        } else {
            action.addFav2(request, response);
        }
        if (submission.startsWith("policy")) assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("policy");
        if ("writtenRefill".equals(submission)) assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dispensing");
        if ("current".equals(submission)) {
            var saved = org.mockito.ArgumentCaptor.forClass(Favorite.class);
            verify(favoriteDao).createOrFind(saved.capture());
            assertThat(saved.getValue().getTakeMin()).isEqualTo(2f);
        } else {
            assertThat(response.getStatus()).isEqualTo(409);
            verify(favoriteDao, never()).createOrFind(any());
        }
    }

    @Test
    @DisplayName("should refuse favoriting an unparsed card whose directions trigger a clinical clarification")
    void shouldRefuseUnparsedFavorite_whenDirectionsRequireClarification() throws Exception {
        var bean = openRxForWrite(1001);
        var card = new RxPrescriptionData.Prescription(0, PROVIDER_NO, 1001);
        card.setRandomId(43L);
        card.setBrandName("TIMOLOL");
        card.setDrugForm("OPHTHALMIC SOLUTION");
        card.setCatalogRoute("ophthalmic");
        card.setSpecial("1 drop OD");
        card.setQuantity("1");
        card.markFavoriteTemplate();
        bean.getStashList().add(card);
        request.setParameter("randomId", "43");
        request.setParameter("favoriteName", "Ambiguous eye drop");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));

        assertThat(newController(RxAddFavoriteController.class).addFav2(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("policy");
        verify(favoriteDao, never()).createOrFind(any());
    }

    @Test
    @DisplayName("should allow favoriting an unchanged issued renewal when policy violations were not staged")
    void shouldAllowUnchangedIssuedRenewal_whenFavoritedWithoutEdits() throws Exception {
        var bean = openRxForWrite(1001);
        var card = new RxPrescriptionData.Prescription(0, PROVIDER_NO, 1001);
        card.setRandomId(44L);
        card.setBrandName("TIMOLOL");
        card.setDrugForm("OPHTHALMIC SOLUTION");
        card.setCatalogRoute("ophthalmic");
        card.setSpecial("1 drop OD");
        card.setQuantity("1");
        card.markIssuedRenewal();
        bean.getStashList().add(card);
        request.setParameter("randomId", "44");
        request.setParameter("favoriteName", "Legacy renewal");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", String.valueOf(card.getCalculationSequence()));
        when(favoriteDao.createOrFind(any(Favorite.class))).thenAnswer(call -> {
            Favorite favorite = call.getArgument(0);
            favorite.setId(45);
            return favorite;
        });

        assertThat(newController(RxAddFavoriteController.class).addFav2(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(favoriteDao).createOrFind(any(Favorite.class));
    }

    @Test
    @DisplayName("a legacy favorite form keeps its target after an earlier card was already closed")
    void shouldFavoriteByStableKey_whenEarlierCardWasClosedBeforeRequest() throws Exception {
        RxSessionBean bean = openRxForWrite(1001);
        RxPrescriptionData.Prescription first = mock(RxPrescriptionData.Prescription.class);
        RxPrescriptionData.Prescription selected = mock(RxPrescriptionData.Prescription.class);
        RxPrescriptionData.Prescription third = mock(RxPrescriptionData.Prescription.class);
        when(selected.getRandomId()).thenReturn(222L);
        when(selected.getDraftRevision()).thenReturn("selected-revision");
        when(selected.AddToFavorites(PROVIDER_NO, "chosen")).thenReturn(true);
        request.setParameter("draftRevision", "selected-revision");
        request.setParameter("calculationAck", "0");
        when(third.getRandomId()).thenReturn(333L);
        bean.getStashList().addAll(List.of(first, selected, third));
        bean.removeStashItem(0);
        RxAddFavoriteController add = newController(RxAddFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("stashId", "1"); // The former position now belongs to a different medication.
        form.put("favoriteName", "chosen");
        request.setParameter("randomId", "222");

        assertThat(add.execute(request, response, Forms.of(RxAddFavoriteForm.class, form))).isEqualTo(PageSupport.SUCCESS);

        verify(selected).AddToFavorites(PROVIDER_NO, "chosen");
        verify(third, never()).AddToFavorites(anyString(), anyString());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @ValueSource(strings = {"invalid", "999999"})
    @DisplayName("legacy positional-only or stale favorite requests cannot save another card")
    void shouldRejectLegacyFavorite_whenStableKeyIsMissingOrInvalid(String key) throws Exception {
        RxSessionBean bean = openRxForWrite(1001);
        RxPrescriptionData.Prescription card = mock(RxPrescriptionData.Prescription.class);
        when(card.getRandomId()).thenReturn(222L);
        bean.getStashList().add(card);
        RxAddFavoriteController add = newController(RxAddFavoriteController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("stashId", "0");
        form.put("favoriteName", "chosen");
        if (key != null) request.setParameter("randomId", key);

        assertThat(add.execute(request, response, Forms.of(RxAddFavoriteForm.class, form))).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verify(card, never()).AddToFavorites(anyString(), anyString());
        assertThat(bean.getStashList()).containsExactly(card);
    }

    @ParameterizedTest(name = "AJAX={0}, patient={1}")
    @CsvSource({"true, missing", "false, missing", "true, malformed", "false, malformed",
            "true, unopened", "false, unopened"})
    @DisplayName("favorite staging refuses an unresolved patient without a successful redirect")
    void shouldRejectStaging_whenWorkspaceCannotBeResolved(boolean ajax, String patient) throws Exception {
        RxSessionBean bean = openRxForWrite(1001);
        if ("missing".equals(patient)) request.removeParameter("demographicNo");
        else request.setParameter("demographicNo", "unopened".equals(patient) ? "9999" : "invalid");

        assertThat(stageFavorite(ajax)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(bean.getStashSize()).isZero();
        verifyNoInteractions(favoriteDao);
    }

    @ParameterizedTest(name = "AJAX={0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("favorite staging reports a failure when creating the draft fails")
    void shouldReturnServerError_whenFavoriteStagingThrows(boolean ajax) throws Exception {
        RxSessionBean bean = openRxForWrite(1001);
        RxPrescriptionData.Favorite favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getProviderNo()).thenReturn(PROVIDER_NO);
        try (var _ = mockConstruction(RxPrescriptionData.class, (data, context) -> {
            when(data.getFavorite(FAVORITE_ID)).thenReturn(favorite);
            when(data.newPrescription(anyString(), anyInt(), any(RxPrescriptionData.Favorite.class)))
                    .thenThrow(new IllegalStateException("draft creation failed"));
        })) {
            assertThat(stageFavorite(ajax)).isEqualTo(PageSupport.NONE);
        }

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(bean.getStashSize()).isZero();
        assertThat(request.getAttribute("listRxDrugs")).isNull();
    }

    @Test
    @DisplayName("concurrent favorite staging cannot render a copy that was discarded as a duplicate")
    void shouldRenderOnlyStoredCard_whenAnotherWindowStagesSameFavorite() throws Exception {
        openRxForWrite(1001);
        stored.setBn("AMOXICILLIN");
        stored.setGcnSeqno("12345");
        try (ConcurrentFavoriteStaging bean = new ConcurrentFavoriteStaging()) {
            bean.setDemographicNo(1001);
            bean.setProviderNo(PROVIDER_NO);
            RxSessionBeanResolver.register(request.getSession(), bean);

            assertThat(useFav2(String.valueOf(FAVORITE_ID))).isEqualTo("useFav2");
            bean.awaitCompletion();

            assertThat(bean.competingStateDuringInsert).isEqualTo(Thread.State.BLOCKED);
            assertThat(bean.getStashSize()).isEqualTo(1);
            List<?> renderedCards = (List<?>) request.getAttribute("listRxDrugs");
            assertThat(renderedCards).hasSize(1);
            assertThat(renderedCards.getFirst()).isSameAs(bean.getStashItem(0));
            assertThat(bean.getStashItem(0).getRandomId()).isEqualTo(123L);
            assertThat(bean.getCurrentStashItem()).isSameAs(bean.getStashItem(0));
        }
    }

    private String stageFavorite(boolean ajax) throws Exception {
        request.setParameter("favoriteId", String.valueOf(FAVORITE_ID));
        request.setParameter("randomId", "123");
        RxUseFavoriteController use = newController(RxUseFavoriteController.class);
        return ajax ? use.useFav2(request, response) : use.execute(request, response, String.valueOf(FAVORITE_ID));
    }

    /** Places another window's identical staging just before insertion. */
    private static final class ConcurrentFavoriteStaging extends RxSessionBean implements AutoCloseable {
        private Thread competing;
        private Thread.State competingStateDuringInsert;

        @Override
        public int addStashItem(LoggedInInfo loggedInInfo, RxPrescriptionData.Prescription item) {
            RxPrescriptionData.Prescription other = new RxPrescriptionData.Prescription(0, PROVIDER_NO, 1001);
            other.setRandomId(456);
            other.setBrandName(item.getBrandName());
            other.setGCN_SEQNO(item.getGCN_SEQNO());
            competing = new Thread(() -> {
                synchronized (this) {
                    if (getStashSize() == 0) getStashList().add(other);
                }
            }, "concurrent-favorite-stage");
            competing.start();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (competing.isAlive() && competing.getState() != Thread.State.BLOCKED
                    && System.nanoTime() < deadline) {
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
            }
            competingStateDuringInsert = competing.getState();
            return super.addStashItem(loggedInInfo, item);
        }

        void awaitCompletion() throws InterruptedException {
            if (competing != null) {
                competing.join(TimeUnit.SECONDS.toMillis(5));
                assertThat(competing.isAlive()).isFalse();
            }
        }

        @Override
        public void close() throws InterruptedException {
            awaitCompletion();
        }
    }

    /** Names the patient, grants patient-level Rx write, and opens that patient's bean. */
    private RxSessionBean openRxForWrite(int demographicNo) {
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), eq(demographicNo))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(demographicNo))).thenReturn(true);
        registerMock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class,
                mock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class,
                mock(io.github.carlos_emr.carlos.commn.dao.PartialDateDao.class));
        // Real stash insertion also loads current drugs and starts clinical-warning preloads.
        // Supply those collaborators so the test observes a completed insertion, not a draft
        // added just before a missing-bean exception that the old action silently swallowed.
        registerMock(DrugDao.class, mock(DrugDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(AllergyDao.class, mock(AllergyDao.class));
        RxPatientData.Patient patient = mock(RxPatientData.Patient.class);
        when(patient.getActiveAllergies()).thenReturn(new Allergy[0]);
        patientDataMock = mockStatic(RxPatientData.class);
        patientDataMock.when(() -> RxPatientData.getPatient(any(LoggedInInfo.class), anyInt()))
                .thenReturn(patient);
        interactionDataMock = mockStatic(RxInteractionData.class);
        RxInteractionData interactions = mock(RxInteractionData.class);
        interactionDataMock.when(RxInteractionData::getInstance).thenReturn(interactions);
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.setProviderNo(PROVIDER_NO);
        RxSessionBeanResolver.register(request.getSession(), bean);
        request.setParameter("demographicNo", String.valueOf(demographicNo));
        return bean;
    }

    private String useFav2(String favoriteId) throws Exception {
        request.setParameter("favoriteId", favoriteId);
        request.setParameter("randomId", "123");
        return newController(RxUseFavoriteController.class).useFav2(request, response);
    }

    @Test
    @DisplayName("should stage the caller's own favourite for the named patient")
    void shouldStageFavorite_whenFavoriteIsOwn() throws Exception {
        RxSessionBean bean = openRxForWrite(1001);
        stored.setBn("AMOXICILLIN");
        stored.setGcnSeqno("12345");

        assertThat(useFav2(String.valueOf(FAVORITE_ID))).isEqualTo("useFav2");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(bean.getStashSize()).isEqualTo(1);
        assertThat(bean.getStashItem(0).getRandomId()).isEqualTo(123L);
        List<?> renderedCards = (List<?>) request.getAttribute("listRxDrugs");
        assertThat(renderedCards).hasSize(1);
        assertThat(renderedCards.getFirst()).isSameAs(bean.getStashItem(0));
    }

    @Test
    @DisplayName("should say that the prescription is already staged when a favourite names a staged product")
    void shouldLeaveAlreadyStagedNotice_whenFavoriteNamesStagedProduct() throws Exception {
        RxSessionBean bean = openRxForWrite(1001);
        stored.setBn("AMOXICILLIN");
        stored.setGcnSeqno("12345");
        useFav2(String.valueOf(FAVORITE_ID));
        assertThat(request.getAttribute("rxStageErrorKey")).isNull();

        assertThat(useFav2(String.valueOf(FAVORITE_ID))).isEqualTo("useFav2");

        assertThat(bean.getStashSize()).isEqualTo(1);
        assertThat((List<?>) request.getAttribute("listRxDrugs")).isEmpty();
        assertThat(request.getAttribute("rxStageErrorKey")).isEqualTo("SearchDrug.msgStageAlreadyStaged");
    }

    @Test
    @DisplayName("should stage a favourite when only a renewal of the same product is staged")
    void shouldStageFavorite_whenOnlyARenewalOfSameProductIsStaged() throws Exception {
        RxSessionBean bean = openRxForWrite(1001);
        stored.setBn("AMOXICILLIN");
        stored.setGcnSeqno("12345");
        RxPrescriptionData.Prescription renewal = new RxPrescriptionData.Prescription(0, PROVIDER_NO, 1001);
        renewal.setRandomId(11);
        renewal.setDrugReferenceId(77);
        renewal.setBrandName("AMOXICILLIN");
        renewal.setGCN_SEQNO("12345");
        bean.getStashList().add(renewal);

        assertThat(useFav2(String.valueOf(FAVORITE_ID))).isEqualTo("useFav2");

        assertThat(bean.getStashSize()).isEqualTo(2);
        List<?> renderedCards = (List<?>) request.getAttribute("listRxDrugs");
        assertThat(renderedCards).hasSize(1);
        assertThat(renderedCards.getFirst()).isSameAs(bean.getStashItem(1));
        assertThat(request.getAttribute("rxStageErrorKey")).isNull();
    }

    @Test
    @DisplayName("should refuse to stage another provider's favourite")
    void shouldReturnForbidden_whenStagingAnotherProvidersFavorite() throws Exception {
        RxSessionBean bean = openRxForWrite(1001);
        stored.setProviderNo("someone-else");

        assertThat(useFav2(String.valueOf(FAVORITE_ID))).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(bean.getStashSize()).isZero();
    }

    @Test
    @DisplayName("should answer 404 and stage nothing when the favourite to use does not exist")
    void shouldReturnNotFound_whenStagingMissingFavorite() throws Exception {
        RxSessionBean bean = openRxForWrite(1001);

        assertThat(useFav2("99")).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(bean.getStashSize()).isZero();
    }

    @ParameterizedTest(name = "favoriteId={0}")
    @ValueSource(strings = {"", "abc", "-1", "12345678901"})
    @DisplayName("should answer 400 and stage nothing when the favourite id is malformed")
    void shouldReturnBadRequest_whenStagingMalformedFavoriteId(String favoriteId) throws Exception {
        RxSessionBean bean = openRxForWrite(1001);

        assertThat(useFav2(favoriteId)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(bean.getStashSize()).isZero();
        verify(favoriteDao, never()).find(any());
    }
}
