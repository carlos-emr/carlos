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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The page of the Rourke 2009 export says why nothing was exported.
 *
 * @since 2026-12-22
 */
@Tag("integration")
@Tag("demographic")
class RourkeExportPageJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/demographic/rourkeExport.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        var sets = mock(DemographicSetsDao.class);
        when(sets.findSetNames()).thenReturn(List.of("FAKE set"));
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("admin", "x").bean(DemographicSetsDao.class, sets).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    /** @param missing patients whose visits were continued with an installed form, or null for a page that was only opened */
    private static Document open(Integer missing) throws Exception {
        return server.request(PAGE).render(request -> {
            request.getSession().setAttribute("userrole", "admin");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("dataExportList", List.of());
            if (missing != null) request.setAttribute("visitsMissing", missing);
        }).assertOk().document();
    }

    @Test
    void shouldSayThatNothingWasExported_whenVisitsWouldBeMissing() throws Exception {
        assertThat(open(3).select("[role=alert]").text()).startsWith("Nothing was exported. Visits of 3 patient(s) of this set");
        assertThat(open(null).select("[role=alert]")).isEmpty();
        assertThat(open(null).select("#patientSet option").eachText()).contains("FAKE set");
    }
}
