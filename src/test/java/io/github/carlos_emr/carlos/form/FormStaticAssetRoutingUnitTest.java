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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.app.mvc.PageDispatcherServlet;
import io.github.carlos_emr.carlos.app.mvc.ShippedServlets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the files the form pages load out of the webapp against the servlet mappings of
 * {@code web.xml}.
 *
 * <p>A file extension missing there is a 404: the page servlet gets the request and knows no page
 * of that name, even though the file is packaged and deployed. {@code bmp} was absent once, so the
 * only bmp of the forms had never loaded — a failure indistinguishable from the broken relative
 * paths #3727 is about, and one that only shows up against a running server. The pictures of the
 * forms now travel with their packages; the rule is about the extensions, so the names here are
 * examples.
 */
@DisplayName("Form static asset routing Tests")
@Tag("unit")
@Tag("form")
class FormStaticAssetRoutingUnitTest {

    @TempDir
    private static Path directory;
    private static ShippedServlets servlets;

    @BeforeAll
    static void start() throws Exception {
        servlets = ShippedServlets.start(directory);
    }

    @AfterAll
    static void stop() throws Exception {
        servlets.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/form/pictures/example.bmp",
            "/form/pictures/example.gif",
            "/form/pictures/nested/example.png",
            "/form/pictures/nested/example.jpg",
            // bmp and jpeg were the two missing extensions; without a case each, dropping one
            // again would leave the suite green.
            "/form/pictures/nested/example.jpeg",
            "/form/print.css",
            "/form/form-completion.js",
    })
    @DisplayName("should let the file servlet answer for a form asset")
    void shouldServeFile_forFormAssetRequest(String path) throws Exception {
        assertThat(servlets.answering(path))
                .as("%s must be served as a static resource, not resolved as a page", path)
                .isEqualTo(ShippedServlets.FILES);
    }

    @Test
    @DisplayName("should still let the page servlet answer for an extensionless form address")
    void shouldAnswerWithPage_forExtensionlessFormAddress() throws Exception {
        // The guard on the guard: more file mappings must not take over the addresses the forms
        // are actually reached by.
        assertThat(servlets.answering("/form/formmmse")).isEqualTo(PageDispatcherServlet.NAME);
        assertThat(servlets.answering("/form/formlabreq07")).isEqualTo(PageDispatcherServlet.NAME);
    }

    /** The notes of the Rourke editions travel with their packages, so no PDF beside the forms is served as a file. */
    @ParameterizedTest
    @ValueSource(strings = {
            "/form/Rourke2006_Notes.pdf",
            "/form/Rourke2006_Notes.pdf;jsessionid=FAKE",
            "/form/Rourke2006_Notes%2Epdf",
            "/form/Rourke2020_Ontario_English_Notes.pdf",
            "/form/Rourke2006_Notes",
            "/form/Rourke2006_NotesXpdf",
            "/form/Rourke2006_Notes.pdf/",
            "/form/Rourke2006_Notes.pdf.bak",
            "/form/Rourke2014_Notes.pdf",
            "/form/createpdf.pdf",
            "/form/other.pdf",
            "/form/formrourke2006p1",
            "/form/pharmaForms/Rourke2006_Notes.pdf",
            "/Rourke2006_Notes.pdf",
            "/documentManager/x.pdf",
            "/documentManager/Rourke2006_Notes.pdf",
            "/documentManager/form/Rourke2006_Notes.pdf",
            "/form/other.pdf/../x",
            "/form/Rourke2006_Notes.pdf/../formrourke2006p1",
    })
    @DisplayName("should let the page servlet answer for every PDF address")
    void shouldNotServeFile_forAnyPdfAddress(String path) throws Exception {
        assertThat(servlets.answering(path))
                .as("%s must stay with the pages", path)
                .isEqualTo(PageDispatcherServlet.NAME);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/WEB-INF/Rourke2006_Notes.pdf",
            "/form/..;/WEB-INF/Rourke2006_Notes.pdf",
            "/form/%2e%2e/WEB-INF/Rourke2006_Notes.pdf",
    })
    @DisplayName("should let the container refuse an address that leads into WEB-INF")
    void shouldRefuseAddress_whenItLeadsIntoWebInf(String address) throws Exception {
        assertThat(servlets.answering(address)).isEqualTo("404");
    }
}
