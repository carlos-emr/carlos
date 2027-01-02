/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;

import io.github.carlos_emr.carlos.lab.ca.all.parsers.AlphaHandler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Clean-room unit test for the Batch 8b1 {@code r2.2} delta method
 * {@link AlphaHandler#getOBXFinalResultCount()}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b1 AlphaHandler final result count tests")
class Batch8b1AlphaHandlerCleanRoomUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldCountFinalAndCorrectedObservationsWithOrderStatusOffset_inAlphaHandler() throws Exception {
        String finalOrderHl7 = String.join("\r",
                "MSH|^~\\&|ALPHA|CARLOSTEST|HTTPCLIENT|carlos|20261015103000||ORU^R01|FAKE1|P|2.3",
                "PID|1||FAKE-1||FAKE-DOE^FAKE-JANE||19850412|F",
                "OBR|1|PL1|ACC-1|CHEM^Chemistry||20261015090000|20261015093000|||||||||||||||||CHEM|F",
                "OBX|1|NM|GLU^Glucose||5.4|mmol/L|3.6-6.0|N|||F",
                "OBX|2|NM|K^Potassium||4.1|mmol/L|3.5-5.0|N|||c",
                "OBX|3|NM|NA^Sodium||140|mmol/L|135-145|N|||P") + "\r";

        AlphaHandler finalHandler = new AlphaHandler();
        finalHandler.init(finalOrderHl7);
        assertThat(finalHandler.getOrderStatus()).isEqualTo("F");
        assertThat(finalHandler.getOBXFinalResultCount()).isEqualTo(102);

        String partialOrderHl7 = String.join("\r",
                "MSH|^~\\&|ALPHA|CARLOSTEST|HTTPCLIENT|carlos|20261015103000||ORU^R01|FAKE2|P|2.3",
                "PID|1||FAKE-2||FAKE-DOE^FAKE-JANE||19850412|F",
                "OBR|1|PL2|ACC-2|CHEM^Chemistry||20261015090000|20261015093000|||||||||||||||||CHEM|P",
                "OBX|1|NM|GLU^Glucose||5.4|mmol/L|3.6-6.0|N|||F",
                "OBX|2|NM|NA^Sodium||140|mmol/L|135-145|N|||P") + "\r";

        AlphaHandler partialHandler = new AlphaHandler();
        partialHandler.init(partialOrderHl7);
        assertThat(partialHandler.getOrderStatus()).isEqualTo("P");
        assertThat(partialHandler.getOBXFinalResultCount()).isEqualTo(1);
    }
}
