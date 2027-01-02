/**
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 *
 * This software is part of the CARLOS EMR project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Removing a measurement group's decision support against the database. {@code property.name} is not unique,
 * and two overlapping first saves of a group's decision support can leave two rows for its key; Remove used to
 * delete only the oldest, so the group still showed decision support (CodeRabbit on #7019).
 *
 * @since 2026-12-08
 */
@DisplayName("Measurement group decision support removal")
@Tag("integration")
@Tag("manager")
@Tag("delete")
@Transactional
class MeasurementGroupDecisionSupportRemovalIntegrationTest extends CarlosTestBase {

    @Autowired
    private PropertyDao propertyDao;

    @jakarta.persistence.PersistenceContext(unitName = "entityManagerFactory")
    private jakarta.persistence.EntityManager entityManager;

    @Test
    @DisplayName("should leave no row of the group's key, and keep other groups' rows")
    void shouldRemoveEveryDuplicateRow_ofTheGroupsKey() {
        persist("mgroup.ds.html.14", "<p>first save</p>");
        persist("mgroup.ds.html.14", "<p>overlapping save</p>");
        persist("mgroup.ds.html.15", "<p>another group</p>");

        MeasurementManagerImpl manager = new MeasurementManagerImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(manager, "propertyDao", propertyDao);
        manager.removeMeasurementGroupDS("mgroup.ds.html.14");
        entityManager.flush();
        entityManager.clear();

        assertThat(propertyDao.findByName("mgroup.ds.html.14")).isEmpty();
        assertThat(propertyDao.checkByName("mgroup.ds.html.14")).isNull();
        assertThat(propertyDao.findByName("mgroup.ds.html.15")).singleElement()
                .extracting(Property::getValue).isEqualTo("<p>another group</p>");
    }

    @Test
    @DisplayName("should do nothing, without an error, when the group has no decision support")
    void shouldDoNothing_whenTheKeyHasNoRows() {
        persist("mgroup.ds.html.15", "<p>another group</p>");

        MeasurementManagerImpl manager = new MeasurementManagerImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(manager, "propertyDao", propertyDao);
        manager.removeMeasurementGroupDS("mgroup.ds.html.14");
        entityManager.flush();

        assertThat(propertyDao.findByName("mgroup.ds.html.15")).hasSize(1);
    }

    private void persist(String name, String value) {
        Property property = new Property();
        property.setName(name);
        property.setValue(value);
        propertyDao.persist(property);
    }
}
