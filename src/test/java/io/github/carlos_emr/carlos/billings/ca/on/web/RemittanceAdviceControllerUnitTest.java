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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.Properties;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaErrorViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService.ImportOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSettlementService.Mode;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSettlementService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaErrorViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaViewModel;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The remittance advice")
class RemittanceAdviceControllerUnitTest {

    private final OnRaViewModelAssembler advices = mock(OnRaViewModelAssembler.class);
    private final OnRaErrorViewModelAssembler errors = mock(OnRaErrorViewModelAssembler.class);
    private final OnRaSettlementService settlement = mock(OnRaSettlementService.class);
    private final OnRaImportService imports = mock(OnRaImportService.class);
    private final RemittanceAdviceController controller = new RemittanceAdviceController(advices, errors,
            settlement, imports);
    private final HttpServletRequest request = new MockHttpServletRequest();
    private final LoggedInInfo user = new LoggedInInfo();
    private final Model model = new ExtendedModelMap();

    @ParameterizedTest
    @CsvSource({"show,r", "importUploadedFile,w", "showErrors,r", "settle,w", "settleWithErrorCode35,w"})
    void shouldNeedTheRightForBills_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_billing");
    }

    @ParameterizedTest
    @EnumSource(ImportOutcome.class)
    void shouldShowTheListAndSayWhatFailed_afterAnUpload(ImportOutcome outcome) {
        when(imports.importDocumentBeanFileOutcome(request)).thenReturn(outcome);
        OnRaViewModel list = OnRaViewModel.builder().build();
        when(advices.assemble(request, user)).thenReturn(list);

        assertThat(controller.importUploadedFile(request, user, model)).isEqualTo("billing/CA/ON/onGenRA");

        assertThat(model.getAttribute("onGenRAModel")).isSameAs(list);
        assertThat(model.getAttribute("raImportFailed")).isEqualTo(outcome.ok() ? null : true);
        assertThat(model.getAttribute("raImportOutcome")).isEqualTo(outcome.ok() ? null : outcome.name());
    }

    @Test
    void shouldAnswerTheMenuAndTheUpload_atTheAddressOfTheInstalledSetting() throws Exception {
        Properties shipped = new Properties();
        try (var settings = getClass().getResourceAsStream("/carlos.properties")) {
            shipped.load(settings);
        }
        String address = shipped.getProperty("RA_FORWORD");

        assertThat(address).isEqualTo("/billing/CA/ON/ViewGenRA");
        assertThat(DeclaredMethods.of(RemittanceAdviceController.class, "importUploadedFile")).containsExactly("POST");
        assertThat(RemittanceAdviceController.class
                .getMethod("importUploadedFile", HttpServletRequest.class, LoggedInInfo.class, Model.class)
                .getAnnotation(PostMapping.class).value()).containsExactly(address);
        assertThat(RemittanceAdviceController.class
                .getMethod("show", HttpServletRequest.class, LoggedInInfo.class, Model.class)
                .getAnnotation(GetMapping.class).value()).contains(address);
    }

    @Test
    void shouldShowTheAdvices_withTheirModel() {
        OnRaViewModel shown = mock(OnRaViewModel.class);
        when(advices.assemble(request, user)).thenReturn(shown);

        assertThat(controller.show(request, user, model)).isEqualTo("billing/CA/ON/onGenRA");

        assertThat(model.getAttribute("onGenRAModel")).isSameAs(shown);
    }

    @Test
    void shouldShowTheErrors_ofOneAdviceAndProvider() {
        OnRaErrorViewModel shown = mock(OnRaErrorViewModel.class);
        when(errors.assemble("17", "123456")).thenReturn(shown);

        assertThat(controller.showErrors("17", "123456", model)).isEqualTo("billing/CA/ON/onGenRAError");

        assertThat(model.getAttribute("onGenRAErrorModel")).isSameAs(shown);
    }

    @Test
    void shouldSettleTheBills_withOrWithoutThoseOfErrorCode35() {
        assertThat(controller.settle("17")).isEqualTo("billing/CA/ON/onGenRAsettle");
        assertThat(controller.settleWithErrorCode35("18")).isEqualTo("billing/CA/ON/onGenRAsettle35");

        verify(settlement).settle("17", Mode.STANDARD);
        verify(settlement).settle("18", Mode.I2_35_WITH_QCODES);
    }
}
