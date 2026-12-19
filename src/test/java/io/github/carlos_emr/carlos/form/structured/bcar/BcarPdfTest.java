/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.bcar;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("form")
@Tag("unit")
class BcarPdfTest {
    @Test void classpathResourcesProduceEveryPageIncludingLastVisitAndAttachments() throws Exception {
        byte[] bytes = BcarPdf.render(List.of(1, 2, 3, 4, 5, 6), page -> {
            var values = new Properties();
            values.setProperty("t_patientSurname", "Synthetic");
            if (page == 3) values.setProperty("t_prenatalVisitComments42", "LastRow");
            if (page == 6) {
                values.setProperty("c_attAdditionalInfo", "X");
                values.setProperty("mt_attAdditionalInfo", "Attached");
            }
            return values;
        });
        try (var document = Loader.loadPDF(bytes)) {
            assertThat(document.getNumberOfPages()).isEqualTo(6);
            assertThat(new PDFTextStripper().getText(document))
                    .contains("Synthetic", "LastRow", "Attached", "Privacy Statement");
        }
    }

    @Test void rejectsInvalidRequestsAndAbortsOnReadFailure() {
        for (var pages : List.of(List.<Integer>of(), List.of(0), List.of(7), List.of(1, 1))) {
            assertThatThrownBy(() -> BcarPdf.render(pages, page -> new Properties()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> BcarPdf.render(List.of(1), page -> { throw new SQLException(); }))
                .isInstanceOf(IllegalStateException.class).hasCauseInstanceOf(SQLException.class);
    }
}
