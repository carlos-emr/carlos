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
package io.github.carlos_emr.carlos.chartspace;

import java.util.List;

/**
 * Immutable presentation data for chartSpace.jsp. Only a live chart has patient routes,
 * a program context and issued keys. A template has a sample selector instead.
 * Clinical rows are loaded separately, after the page opens.
 */
public record ChartSpaceViewModel(String patientName, String patientAge, String headerValuesJson,
                                  String assetVersion, Layout layout, Ocean ocean, Chart chart, Sample sample) {

    public static final String ATTRIBUTE = "csPage";

    /** Settings and editor capabilities shared by both views. */
    public record Layout(String json, String catalogueJson, String labelKey, String presetId, String source, boolean customised,
                         boolean canEdit, boolean canSaveClinic, boolean expandOnHover, boolean unavailable,
                         String version, String clinicVersion) {
        public List<ChartSpacePreset> presets() {
            return List.of(ChartSpacePreset.values());
        }
    }

    /** The clinic can offer the widget without loading its toolbar on this page. */
    public record Ocean(boolean configured, boolean shown, boolean script, String host) { }

    /** Data belonging exclusively to this chart window. */
    public record Chart(int demographicNo, String context, String legacyUrl, String notesUrl,
                        String widgetKeysJson, String legacyBoxesJson, boolean canAddPhoto) { }

    /** Editor choices for an invented patient. */
    public record Sample(String id, String from) {
        public List<ChartSpaceSamplePatient.Sample> choices() {
            return List.of(ChartSpaceSamplePatient.Sample.values());
        }
    }
}
