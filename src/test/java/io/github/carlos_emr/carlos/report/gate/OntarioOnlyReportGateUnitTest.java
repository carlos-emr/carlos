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
package io.github.carlos_emr.carlos.report.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** The administration menu shows these reports in Ontario only; elsewhere their addresses give a page not found. */
@DisplayName("Ontario-only report gates (#6912)")
@Tag("unit")
@Tag("report")
class OntarioOnlyReportGateUnitTest extends CarlosUnitTestBase {

    private Optional<String> previousRegion;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        previousRegion = Optional.ofNullable(CarlosProperties.getInstance().getProperty("billregion"));
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), any())).thenReturn(true);
        OntarioReportViewModelAssembler assembler = mock(OntarioReportViewModelAssembler.class);
        pages = PageServletFixture.with(security, OntarioReportController.class,
                () -> new OntarioReportController(assembler));
    }

    @AfterEach
    void tearDown() {
        pages.close();
        CarlosProperties.getInstance().remove("billregion");
        previousRegion.ifPresent(region -> CarlosProperties.getInstance().setProperty("billregion", region));
    }

    @ParameterizedTest
    @CsvSource({
            "/oscarReport/ViewOscarReportCatchment, /WEB-INF/jsp/oscarReport/oscarReportCatchment.jsp",
            "/oscarReport/ViewOscarReportVisitControl, /WEB-INF/jsp/oscarReport/oscarReportVisitControl.jsp",
            "/oscarReport/FluBilling, /WEB-INF/jsp/oscarReport/oscarReportFluBilling.jsp"
    })
    void shouldShowTheReport_onlyInOntario(String address, String page) throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", "BC");
        var elsewhere = pages.send(pages.signedIn("GET", address));
        assertThat(elsewhere.getStatus()).isEqualTo(404);
        assertThat(elsewhere.getForwardedUrl()).isNull();

        CarlosProperties.getInstance().setProperty("billregion", "ON");
        assertThat(pages.send(pages.signedIn("GET", address)).getForwardedUrl()).isEqualTo(page);
    }

    @Test
    void shouldHandTheBillingRunToThePage_whenOneIsAskedFor() throws Exception {
        CarlosProperties.getInstance().setProperty("billregion", "ON");
        var request = pages.signedIn("GET", "/oscarReport/FluBilling");
        request.setParameter("requestId", "7");

        pages.send(request);

        assertThat(request.getAttribute("reqId")).isEqualTo("7");
    }
}
