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
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

/**
 * Integration test for {@link IndicatorTemplateDao#getSharedIndicatorTemplates()}
 * verifying that only active and shared indicator templates are returned (source #6820).
 *
 * @since 2026-12-06
 */
@Tag("integration")
@Tag("dao")
@Tag("security")
@Transactional
@DisplayName("IndicatorTemplateDao shared/active query filtering (#6820)")
class IndicatorTemplateDaoSharedIntegrationTest extends CarlosTestBase {

    @Autowired
    private IndicatorTemplateDao indicatorTemplateDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private IndicatorTemplate saveTemplate(String name, boolean active, boolean shared) {
        IndicatorTemplate template = new IndicatorTemplate();
        template.setName(name);
        template.setActive(active);
        template.setShared(shared);
        template.setTemplate("<indicatorTemplateXML/>");
        indicatorTemplateDao.persist(template);
        entityManager.flush();
        return template;
    }

    @Test
    @DisplayName("should return only active and shared indicator templates")
    void shouldReturnOnlyActiveAndSharedTemplates_whenQueryingSharedLibrary() {
        IndicatorTemplate activeShared = saveTemplate("ActiveShared", true, true);
        IndicatorTemplate activePrivate = saveTemplate("ActivePrivate", true, false);
        IndicatorTemplate inactiveShared = saveTemplate("InactiveShared", false, true);
        IndicatorTemplate inactivePrivate = saveTemplate("InactivePrivate", false, false);

        List<IndicatorTemplate> shared = indicatorTemplateDao.getSharedIndicatorTemplates();

        assertThat(shared).extracting(IndicatorTemplate::getId)
                .contains(activeShared.getId())
                .doesNotContain(activePrivate.getId(), inactiveShared.getId(), inactivePrivate.getId());
    }
}
