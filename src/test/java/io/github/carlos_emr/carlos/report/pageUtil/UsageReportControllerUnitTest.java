/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link UsageReportController}.
 */
@Tag("unit")
@Tag("admin")
@Tag("report")
@Tag("security")
@DisplayName("UsageReportController")
class UsageReportControllerUnitTest {

    @Test
    void shouldRequireAdminOrReportingRead_forUsageReport() {
        UsageReportController controller = new UsageReportController(mock(UsageReportViewModelAssembler.class));
        DeclaredRights.assertNeeds(controller, "show", "r", "_admin", "_admin.reporting");
    }

    @Test
    void shouldPopulatePageModel_whenShowingUsageReport() {
        UsageReportViewModelAssembler assembler = mock(UsageReportViewModelAssembler.class);
        UsageReportViewModel expected = new UsageReportViewModel(
                List.of(), "101", "2026-01-01", "2026-01-31", false, 0, List.of(),
                0, null, 0, 0, 0, 0, 0, 0L);
        LoggedInInfo user = new LoggedInInfo();
        when(assembler.assemble(user, "101", "2026-01-01", "2026-01-31")).thenReturn(expected);
        UsageReportController controller = new UsageReportController(assembler);
        Model model = new ExtendedModelMap();

        String view = controller.show("101", "2026-01-01", "2026-01-31", user, model);

        assertThat(view).isEqualTo("admin/UsageReport");
        assertThat(model.getAttribute("page")).isSameAs(expected);
    }
}
