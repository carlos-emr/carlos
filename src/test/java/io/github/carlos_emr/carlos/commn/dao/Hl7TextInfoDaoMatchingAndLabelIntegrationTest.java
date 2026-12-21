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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo2;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Integration tests for the Batch 2 r2.2 {@link Hl7TextInfoDao} matching-lab and label-update methods.
 *
 * @since 2026-12-19
 */
@DisplayName("Hl7TextInfoDao Matching Labs & Label Update Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("lab")
@Transactional
class Hl7TextInfoDaoMatchingAndLabelIntegrationTest extends CarlosTestBase {

    @Autowired
    private Hl7TextInfoDao hl7TextInfoDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private int persistMessageAndInfo(String rawHl7, String feedType, String accession, String obrDate) {
        Hl7TextMessage message = new Hl7TextMessage();
        message.setBase64EncodedeMessage(
                Base64.getEncoder().encodeToString(rawHl7.getBytes(StandardCharsets.UTF_8)));
        message.setType(feedType);
        message.setServiceName("cleanroom-test");
        entityManager.persist(message);
        entityManager.flush();

        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(message.getId());
        info.setAccessionNumber(accession);
        info.setObrDate(obrDate);
        info.setReportStatus("F");
        info.setFinalResultCount(1);
        entityManager.persist(info);
        entityManager.flush();
        return message.getId();
    }

    @Nested
    @DisplayName("getMatchingLabs")
    class GetMatchingLabs {

        @Test
        @Tag("read")
        void shouldReturnEmptyList_whenHl7MessageIsNull() {
            assertThat(hl7TextInfoDao.getMatchingLabs(null)).isEmpty();
        }

        @Test
        @Tag("query")
        void shouldMatchSameAccessionSiblingsExcludingExcellerisONAndKeepingNullType_orderedByObrDateAndLabNo() {
            String anchorPayload = "MSH|^~\\&|LAB|FAC|CARLOS||20261219||ORU^R01|ANCHOR-1|P|2.3";
            String siblingNullPayload = "MSH|^~\\&|LAB|FAC|CARLOS||20261219||ORU^R01|NULL-2|P|2.3";
            String excellerisPayload = "MSH|^~\\&|LAB|FAC|CARLOS||20261219||ORU^R01|EXC-3|P|2.3";
            String unrelatedPayload = "MSH|^~\\&|LAB|FAC|CARLOS||20261219||ORU^R01|OTHER-4|P|2.3";

            int labLater = persistMessageAndInfo(anchorPayload, "CML", "ACC-R22-100", "2026-12-19 10:00:00");
            int labEarlier = persistMessageAndInfo(siblingNullPayload, null, "ACC-R22-100", "2026-12-18 08:00:00");
            persistMessageAndInfo(excellerisPayload, "ExcellerisON", "ACC-R22-100", "2026-12-17 09:00:00");
            persistMessageAndInfo(unrelatedPayload, "CML", "ACC-R22-999", "2026-12-18 07:00:00");

            List<Hl7TextMessageInfo> matches = hl7TextInfoDao.getMatchingLabs(anchorPayload);

            assertThat(matches).hasSize(2);
            assertThat(matches.get(0).lab_no_A).isEqualTo(labEarlier);
            assertThat(matches.get(0).labDate_A).isEqualTo("2026-12-18 08:00:00");
            assertThat(matches.get(0).lab_no_B).isEqualTo(labLater);
            assertThat(matches.get(0).labDate_B).isEqualTo("2026-12-19 10:00:00");
            assertThat(matches.get(0).message)
                    .isEqualTo(Base64.getEncoder().encodeToString(siblingNullPayload.getBytes(StandardCharsets.UTF_8)));

            assertThat(matches.get(1).lab_no_A).isEqualTo(labLater);
            assertThat(matches.get(1).labDate_A).isEqualTo("2026-12-19 10:00:00");
            assertThat(matches.get(1).lab_no_B).isEqualTo(labLater);
            assertThat(matches.get(1).labDate_B).isEqualTo("2026-12-19 10:00:00");
        }

        @Test
        @Tag("query")
        void shouldExcludeExcellerisONFromMatchedResultsAndSkipBlankAccessions() {
            String excellerisAnchor = "MSH|^~\\&|LAB|FAC|CARLOS||20261219||ORU^R01|EXC-ANCHOR|P|2.3";
            String blankAccAnchor = "MSH|^~\\&|LAB|FAC|CARLOS||20261219||ORU^R01|BLANK-ACC|P|2.3";

            persistMessageAndInfo(excellerisAnchor, "ExcellerisON", "ACC-R22-EXC", "2026-12-19 10:00:00");
            int nonExcellerisSibling = persistMessageAndInfo(
                    "MSH|OTHER-SIBLING", "CML", "ACC-R22-EXC", "2026-12-19 11:00:00");
            persistMessageAndInfo(blankAccAnchor, "CML", "", "2026-12-19 10:00:00");

            assertThat(hl7TextInfoDao.getMatchingLabs(excellerisAnchor))
                    .extracting(row -> row.lab_no_A)
                    .containsExactly(nonExcellerisSibling);
            assertThat(hl7TextInfoDao.getMatchingLabs(blankAccAnchor)).isEmpty();
        }
    }

    @Nested
    @DisplayName("getMatchingLabsByAccessionNo")
    class GetMatchingLabsByAccessionNo {

        @Test
        @Tag("read")
        void shouldReturnNull_whenAccessionIsNull() {
            assertThat(hl7TextInfoDao.getMatchingLabsByAccessionNo(null)).isNull();
        }

        @Test
        @Tag("query")
        void shouldReturnNonExcellerisRowsIncludingNullType_orderedByObrDateAndLabNo() {
            String secondPayload = "MSH|^~\\&|LAB|FAC|CARLOS||20261219||ORU^R01|BYACC-2|P|2.3";
            String firstPayload = "MSH|^~\\&|LAB|FAC|CARLOS||20261219||ORU^R01|BYACC-1|P|2.3";

            int secondLab = persistMessageAndInfo(secondPayload, "GDML", "ACC-R22-200", "2026-12-19 12:00:00");
            int firstLab = persistMessageAndInfo(firstPayload, null, "ACC-R22-200", "2026-12-19 06:00:00");
            persistMessageAndInfo("MSH|EXCLUDED", "ExcellerisON", "ACC-R22-200", "2026-12-19 01:00:00");

            List<Hl7TextMessageInfo2> matches = hl7TextInfoDao.getMatchingLabsByAccessionNo("ACC-R22-200");

            assertThat(matches).hasSize(2);
            assertThat(matches.get(0).getLab_no_A()).isEqualTo(firstLab);
            assertThat(matches.get(0).getLabDate_A()).isEqualTo("2026-12-19 06:00:00");
            assertThat(matches.get(0).getMessage())
                    .isEqualTo(Base64.getEncoder().encodeToString(firstPayload.getBytes(StandardCharsets.UTF_8)));

            assertThat(matches.get(1).getLab_no_A()).isEqualTo(secondLab);
            assertThat(matches.get(1).getLabDate_A()).isEqualTo("2026-12-19 12:00:00");
        }
    }

    @Nested
    @DisplayName("createUpdateLabelByLabNumber")
    class CreateUpdateLabelByLabNumber {

        @Test
        @Tag("update")
        void shouldUpdateTargetLabLabelWithoutModifyingUnrelatedLabs() {
            int targetLab = persistMessageAndInfo("MSH|LBL-TARGET", "CML", "ACC-R22-LBL1", "2026-12-19 08:00:00");
            int otherLab = persistMessageAndInfo("MSH|LBL-OTHER", "CML", "ACC-R22-LBL2", "2026-12-19 09:00:00");

            hl7TextInfoDao.createUpdateLabelByLabNumber("Lipid Panel Follow-Up", targetLab);
            entityManager.flush();
            entityManager.clear();

            Hl7TextInfo updated = hl7TextInfoDao.findLabId(targetLab);
            Hl7TextInfo untouched = hl7TextInfoDao.findLabId(otherLab);

            assertThat(updated).isNotNull();
            assertThat(updated.getLabel()).isEqualTo("Lipid Panel Follow-Up");
            assertThat(untouched).isNotNull();
            assertThat(untouched.getLabel()).isNull();
        }
    }
}
