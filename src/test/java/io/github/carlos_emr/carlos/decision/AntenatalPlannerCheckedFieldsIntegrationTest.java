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
package io.github.carlos_emr.carlos.decision;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.dao.DesapriskDao;
import io.github.carlos_emr.carlos.commn.model.Desaprisk;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests verifying persisted {@link Desaprisk} records created via
 * {@link SxmlMisc#createXmlDataString} safely round-trip through
 * {@link AntenatalPlannerCheckedFields} without leaking quote or script payloads.
 *
 * @since 2026-12-04
 */
@DisplayName("AntenatalPlannerCheckedFields integration tests")
@Tag("integration")
@Tag("decision")
@Tag("security")
@Transactional
class AntenatalPlannerCheckedFieldsIntegrationTest extends CarlosTestBase {

    @Autowired
    private DesapriskDao desapriskDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    void shouldReturnSafeJsonFieldIds_whenReadingPersistedDesapriskContainingQuoteBreakoutPayload() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("risk_55", "\";window.__xss3056=1;//");
        request.addParameter("checklist_01d", "</script><img src=x onerror=alert(1)>");

        Desaprisk desaprisk = new Desaprisk();
        desaprisk.setDesapriskDate(new Date());
        desaprisk.setDesapriskTime(new Date());
        desaprisk.setProviderNo("990305");
        desaprisk.setDemographicNo(993056);
        desaprisk.setFormNo(12);
        desaprisk.setRiskContent(SxmlMisc.createXmlDataString(request, "risk_"));
        desaprisk.setChecklistContent(SxmlMisc.createXmlDataString(request, "checklist_"));
        desapriskDao.persist(desaprisk);

        entityManager.flush();
        entityManager.clear();

        Desaprisk loaded = desapriskDao.search(12, 993056);
        assertThat(loaded).isNotNull();

        String json = AntenatalPlannerCheckedFields.toJsonArray(
                loaded.getRiskContent(), loaded.getChecklistContent());
        assertThat(json)
                .isEqualTo("[\"risk_55\",\"checklist_01d\"]")
                .doesNotContain("__xss3056")
                .doesNotContain("onerror")
                .doesNotContain("script");
    }
}
