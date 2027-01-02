/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingEditWithApptNoViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnReviewDiagPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReviewedBillService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnReviewViewModel;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Everybody who may bill sees the review of a bill; the boxes of the disease registry need the right to the registry. */
@DisplayName("Page of the review of an Ontario bill")
@Tag("integration")
@Tag("billing")
class BillingOnReviewJspIntegrationTest {

    private static final String REGISTRY_BOXES = "DX_QUICK_LIST_BILLING_REVIEW";

    @TempDir
    Path directory;
    private String configured;

    @BeforeEach
    void turnTheBoxesOn() {
        configured = CarlosProperties.getInstance().getProperty(REGISTRY_BOXES);
        CarlosProperties.getInstance().setProperty(REGISTRY_BOXES, "yes");
    }

    @AfterEach
    void restoreTheSetting() {
        if (configured == null) {
            CarlosProperties.getInstance().remove(REGISTRY_BOXES);
        } else {
            CarlosProperties.getInstance().setProperty(REGISTRY_BOXES, configured);
        }
    }

    @Test
    void shouldShowTheWholeReview_whenTheRoleHasNoRightToTheDiseaseRegistry() throws Exception {
        Document page = review("receptionist", false, true);

        assertThat(page.selectFirst("form[name=titlesearch]")).isNotNull();
        assertThat(page.select(".dxBox")).isEmpty();
        assertThat(page.html()).endsWith("</html>");
    }

    @Test
    void shouldShowTheDiseaseRegistry_whenTheRoleMayReadIt() throws Exception {
        Document page = review("doctor", true, true);

        assertThat(page.selectFirst("form[name=titlesearch]")).isNotNull();
        assertThat(page.select(".dxBox")).hasSize(2);
        assertThat(page.selectFirst("#dxFullListing").text()).isEqualTo("Registry of patient 42");
        assertThat(page.selectFirst("#dxListing").text()).isEqualTo("Quick pick of patient 42");
    }

    @Test
    void shouldHideTheDiseaseRegistry_whenSettingIsDisabled() throws Exception {
        Document page = review("doctor", true, false);

        assertThat(page.selectFirst("form[name=titlesearch]")).isNotNull();
        assertThat(page.select(".dxBox")).isEmpty();
        assertThat(page.html()).endsWith("</html>");
    }

    private Document review(String role, boolean registry, boolean quickListEnabled) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_dxresearch"), any(), any())).thenReturn(registry);
        BillingOnReviewViewModelAssembler reviews = mock(BillingOnReviewViewModelAssembler.class);
        when(reviews.assemble(any(), any())).thenReturn(
                BillingOnReviewViewModel.builder()
                        .requestParamEchoes(Map.of("demographic_no", "42"))
                        .dxQuickListEnabled(quickListEnabled)
                        .build());
        var controller = new BillingEntryController(mock(BillingOnFormViewModelAssembler.class),
                mock(BillingEditWithApptNoViewModelAssembler.class), mock(BillingOnReviewDiagPersister.class), reviews,
                mock(ReviewedBillService.class), mock(UserPropertyDAO.class), rights);
        JspRenderServer.Builder builder = JspRenderServer.builder(directory)
                .controller(BillingEntryController.class, () -> controller)
                .bean(QuickListDao.class, mock(QuickListDao.class))
                .servlet("/oscarResearch/oscarDxResearch/ViewCurrentCodeList", new RegistryOfPatient("Registry"))
                .servlet("/oscarResearch/oscarDxResearch/ViewQuickCodeList", new RegistryOfPatient("Quick pick"));
        if (registry) {
            builder.grantRole(role, "x", rights);
        } else {
            builder.bean(SecurityInfoManager.class, rights).bean(SecObjPrivilegeDao.class, mock(SecObjPrivilegeDao.class));
        }
        try (JspRenderServer server = builder.start()) {
            return server.open("/billing/CA/ON/ViewBillingONReview").post().parameter("demographic_no", "42")
                    .render(request -> {
                        request.getSession().setAttribute("userrole", role);
                        request.getSession().setAttribute("user", "999998");
                    }).assertOk().document();
        }
    }

    /** Stands in for the pages that list the diagnoses and quick-pick codes of the patient. */
    private static final class RegistryOfPatient extends HttpServlet {
        private final String label;

        private RegistryOfPatient(String label) {
            this.label = label;
        }

        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.getWriter().print(label + " of patient " + Integer.parseInt(request.getParameter("demographicNo")));
        }
    }
}
