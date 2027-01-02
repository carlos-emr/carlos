/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmCategoryService;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.CategoryRow;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmAdminCategoriesViewModel.SubClassRuleRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

/**
 * The page with the categories of hospital reports, and what an administrator can do on it.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRM categories")
class HrmCategoryControllerUnitTest {

    private static final String PAGE = "hospitalReportManager/adminHrmCategories";
    private static final String IMAGING = "Diagnostic Imaging Report";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final HrmCategoryService categories = mock(HrmCategoryService.class);
    private final HRMCategoryDao categoryDao = mock(HRMCategoryDao.class);
    private final HrmFacilitySubClassRuleRepository mappings = mock(HrmFacilitySubClassRuleRepository.class);
    private final HrmCategoryController controller = new HrmCategoryController(categories,
            new HrmAdminCategoriesViewModelAssembler(rights, categoryDao, mappings));
    private final PageServletFixture pages =
            PageServletFixture.with(rights, HrmCategoryController.class, () -> controller);
    private final LoggedInInfo user = new LoggedInInfo();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ExtendedModelMap model = new ExtendedModelMap();

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/admin/SaveHrmCategory", "/admin/SaveHrmSubClassMapping", "/admin/DeleteHrmSubClassMapping"})
    void shouldChangeNothing_forSomebodyWhoMayOnlyRead(String address) throws Exception {
        when(rights.hasPrivilege(any(), anyString(), eq("r"), isNull())).thenReturn(true);
        MockHttpServletRequest change = pages.signedIn("POST", address);
        change.addParameter("categoryName", "FAKE Imaging");
        change.addParameter("mappingId", "21");

        assertThat(pages.send(change).getStatus()).isEqualTo(403);

        verifyNoInteractions(categories);
    }

    @Test
    void shouldShowTheCategoriesAndTheReports_thatBelongToThem() {
        HRMCategory cardiology = new HRMCategory();
        cardiology.setId(11);
        cardiology.setCategoryName("FAKE Cardiology");
        cardiology.setSubClassNameMnemonic("CARD");
        when(categoryDao.listAllOrdered()).thenReturn(List.of(cardiology));
        when(mappings.findAllOrdered()).thenReturn(List.of(mapping(21, cardiology), mapping(22, null)));

        assertThat(controller.show(Outcome.MAPPING_SAVED, user, request, model)).isEqualTo(PAGE);

        assertThat(shown().outcome()).isEqualTo(Outcome.MAPPING_SAVED);
        assertThat(shown().categories()).containsExactly(new CategoryRow(11, "FAKE Cardiology", "CARD", null));
        assertThat(shown().subClassRules()).extracting(SubClassRuleRow::id, SubClassRuleRow::categoryName)
                .containsExactly(tuple(21, "FAKE Cardiology"), tuple(22, ""));
    }

    @Test
    void shouldSaveACategory_withoutTheBlanksAroundItsTexts() {
        when(categories.saveCategory(eq(user), isNull(), eq("FAKE Imaging"), eq("DI"), isNull(), any())).thenReturn(true);

        assertThat(controller.saveCategory(new HrmCategoryForm(null, " FAKE Imaging ", "DI", " "), null, user, request, response, model))
                .isEqualTo("redirect:/admin/ViewHrmCategories?outcome=CATEGORY_SAVED");
    }

    /** Both presses of a double click carry the token of the page, and the browser shows the answer to the second one. */
    @Test
    void shouldSaveACategoryOnce_whenItsFormIsSentTwice() {
        when(categories.saveCategory(any(), any(), any(), any(), any(), any())).thenReturn(true);
        String token = tokenOfThePage();

        assertThat(save("FAKE Imaging", token)).isEqualTo("redirect:/admin/ViewHrmCategories?outcome=CATEGORY_SAVED");
        assertThat(save("FAKE Imaging", token)).isEqualTo("redirect:/admin/ViewHrmCategories?outcome=CATEGORY_SAVED");

        verify(categories, times(1)).saveCategory(any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldTakeTheFormAgain_whenNothingWasSaved() {
        when(categories.saveCategory(any(), any(), any(), any(), any(), any())).thenReturn(true);
        String token = tokenOfThePage();

        assertThat(save(" ", token)).isEqualTo(PAGE);
        assertThat(save("FAKE Imaging", token)).isEqualTo("redirect:/admin/ViewHrmCategories?outcome=CATEGORY_SAVED");
    }

    @Test
    void shouldAskTheUserToLook_whenItIsUnknownWhetherTheCategoryIsStored() {
        when(categories.saveCategory(any(), any(), any(), any(), any(), any())).thenAnswer(call -> {
            call.<Runnable>getArgument(5).run();
            throw new IllegalStateException("FAKE lost connection");
        });
        String token = tokenOfThePage();
        assertThatThrownBy(() -> save("FAKE Imaging", token)).isInstanceOf(IllegalStateException.class);

        assertThat(save("FAKE Imaging", token)).isEqualTo("common/formSubmissionRefused");

        assertThat(response.getStatus()).isEqualTo(409);
        verify(categories, times(1)).saveCategory(any(), any(), any(), any(), any(), any());
    }

    private String tokenOfThePage() {
        controller.show(null, user, request, model);
        return (String) model.get("formSubmissionToken");
    }

    private String save(String name, String token) {
        return controller.saveCategory(new HrmCategoryForm(null, name, null, null), token, user, request, response, model);
    }

    @Test
    void shouldNameEveryMistake_inACategory() {
        assertThat(controller.saveCategory(new HrmCategoryForm(null, " ", "D".repeat(256), "F".repeat(51)), null, user, request, response, model))
                .isEqualTo(PAGE);

        assertThat(shown().errors()).containsExactly("Category name is required",
                "Subclass mnemonic exceeds maximum length of 255 characters",
                "Sending facility ID exceeds maximum length of 50 characters");
        verifyNoInteractions(categories);
    }

    @Test
    void shouldSayThatTheCategoryIsGone_insteadOfAddingIt() {
        assertThat(controller.saveCategory(new HrmCategoryForm(11, "FAKE Imaging", null, null), null, user, request, response, model))
                .isEqualTo(PAGE);

        assertThat(shown().errors()).containsExactly("Selected HRM category was not found");
    }

    @ParameterizedTest
    @CsvSource({"FAKE-HOSP, FAKE-HOSP", "' ', *"})
    void shouldMapTheReportsOfAllHospitals_whenNoneIsNamed(String sent, String stored) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.hrm"), eq("w"), isNull())).thenReturn(true);
        when(categories.saveMapping(any(), any(), eq(11))).thenReturn(true);
        MockHttpServletRequest form = pages.signedIn("POST", "/admin/SaveHrmSubClassMapping");
        form.addParameter("className", IMAGING);
        form.addParameter("subClassName", "CT");
        form.addParameter("subClassMnemonic", "");
        form.addParameter("subClassDescription", "FAKE description");
        form.addParameter("sendingFacilityId", sent);
        form.addParameter("hrmCategoryId", "11");

        assertThat(pages.send(form).getRedirectedUrl())
                .isEqualTo("/carlos/admin/ViewHrmCategories?outcome=MAPPING_SAVED");

        ArgumentCaptor<HrmFacilitySubClassRule> mapping = ArgumentCaptor.captor();
        verify(categories).saveMapping(any(), mapping.capture(), eq(11));
        assertThat(mapping.getValue()).extracting(HrmFacilitySubClassRule::getClassName,
                        HrmFacilitySubClassRule::getSubClassName, HrmFacilitySubClassRule::getSubClassMnemonic,
                        HrmFacilitySubClassRule::getSubClassDescription, HrmFacilitySubClassRule::getSendingFacilityId)
                .containsExactly(IMAGING, "CT", null, "FAKE description", stored);
    }

    @Test
    void shouldNameEveryMistake_inAMapping() {
        assertThat(controller.saveMapping(new HrmSubClassMappingForm(null, "", null, "D".repeat(256), null, null),
                user, request, model)).isEqualTo(PAGE);

        assertThat(shown().errors()).containsExactly("Report class is required", "Subclass name is required",
                "Subclass description exceeds maximum length of 255 characters", "Target HRM category is required");
        verifyNoInteractions(categories);
    }

    @Test
    void shouldSayThatTheCategoryIsGone_thatTheReportsAreToBelongTo() {
        assertThat(controller.saveMapping(new HrmSubClassMappingForm(IMAGING, "CT", null, null, null, 11), user, request, model))
                .isEqualTo(PAGE);

        assertThat(shown().errors()).containsExactly("Selected HRM category was not found");
    }

    @ParameterizedTest
    @CsvSource({"true, MAPPING_DELETED", "false, MAPPING_NOT_FOUND"})
    void shouldTellWhetherAMappingWasDeleted_afterTheDeletion(boolean deleted, String outcome) {
        when(categories.deleteMapping(user, 21)).thenReturn(deleted);

        assertThat(controller.deleteMapping(21, user))
                .isEqualTo("redirect:/admin/ViewHrmCategories?outcome=" + outcome);
    }

    private HrmAdminCategoriesViewModel shown() {
        return (HrmAdminCategoriesViewModel) model.get("hrmAdminCategories");
    }

    private static HrmFacilitySubClassRule mapping(int id, HRMCategory category) {
        HrmFacilitySubClassRule mapping = new HrmFacilitySubClassRule();
        mapping.setId(id);
        mapping.setHrmCategory(category);
        return mapping;
    }
}
