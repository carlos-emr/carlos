/**
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementCustomizationViewModel.PopupLink;

/**
 * Assembles the immutable popup menu shown on the measurement customization page.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosMeasurementCustomizationViewModelAssembler {

    /**
     * Builds the customization menu with its existing routes, labels, and popup dimensions.
     *
     * @return CarlosMeasurementCustomizationViewModel prepared menu links
     */
    public CarlosMeasurementCustomizationViewModel assemble() {
        return new CarlosMeasurementCustomizationViewModel(
                List.of(
                        new PopupLink("encounter/oscarMeasurements/SetupStyleSheetList",
                                "encounter.Index.measurements.addMeasurementGroup", null, 300, 1000),
                        new PopupLink("encounter/oscarMeasurements/SetupGroupList",
                                "encounter.Index.measurements.editMeasurementGroup", null, 300, 1000)),
                List.of(
                        new PopupLink("encounter/oscarMeasurements/SetupDisplayMeasurementTypes",
                                "encounter.Index.measurements.viewMeasurementType", null, 700, 1000),
                        new PopupLink("encounter/oscarMeasurements/SetupAddMeasurementType",
                                "encounter.Index.measurements.addMeasurementType", null, 300, 1000)),
                new PopupLink("encounter/oscarMeasurements/ViewViewMeasurementMap",
                        null, "View Mapping", 300, 1000),
                List.of(
                        new PopupLink("encounter/oscarMeasurements/AddMeasurementMap",
                                null, "Add Measurement Mapping", 700, 1000),
                        new PopupLink("encounter/oscarMeasurements/RemoveMeasurementMap",
                                null, "Remove/Remap Measurement Mapping", 600, 700)),
                List.of(
                        new PopupLink("encounter/oscarMeasurements/SetupAddMeasuringInstruction",
                                "encounter.Index.measurements.addMeasuringInstruction", null, 300, 1000)),
                List.of(
                        new PopupLink("encounter/oscarMeasurements/SetupDisplayMeasurementStyleSheet",
                                "encounter.Index.measurements.viewMeasurementStyleSheet", null, 300, 1000),
                        new PopupLink("encounter/oscarMeasurements/SetupAddMeasurementStyleSheet",
                                "encounter.Index.measurements.addMeasurementStyleSheet", null, 300, 1000)));
    }
}
