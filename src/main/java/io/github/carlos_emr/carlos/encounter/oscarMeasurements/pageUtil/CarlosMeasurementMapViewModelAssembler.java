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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementMapAddForLoincViewModel.MeasurementOption;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementMapOverviewViewModel.LoincRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementMapOverviewViewModel.UnmappedColumn;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementMapOverviewViewModel.UnmappedEntry;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementMapRemoveViewModel.MappingRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;

/**
 * Assembles immutable view models for the measurement mapping administration pages without
 * performing static bean lookups.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosMeasurementMapViewModelAssembler {

    private static final String FLOWSHEET_TYPE = "FLOWSHEET";

    private final MeasurementMapDao measurementMapDao;
    private final MeasurementsExtDao measurementsExtDao;
    private final MeasurementTypeLoader measurementTypeLoader;

    public CarlosMeasurementMapViewModelAssembler(MeasurementMapDao measurementMapDao,
                                                  MeasurementsExtDao measurementsExtDao,
                                                  MeasurementTypeLoader measurementTypeLoader) {
        this.measurementMapDao = measurementMapDao;
        this.measurementsExtDao = measurementsExtDao;
        this.measurementTypeLoader = measurementTypeLoader;
    }

    /**
     * Assembles the form model for mapping an unmapped lab code to a LOINC code.
     *
     * @param identifier String currently selected unmapped identifier value
     * @param searchString String search filter for LOINC code names
     * @param outcome String write outcome attribute, or {@code null}
     * @return CarlosMeasurementMapAddViewModel prepared add-mapping view model
     */
    public CarlosMeasurementMapAddViewModel addForm(String identifier, String searchString, String outcome) {
        String selected = identifier != null ? identifier : "";
        String query = searchString != null ? searchString : "";
        List<CarlosMeasurementMapAddViewModel.OptionItem> unmappedOptions = loadUnmappedCodes().stream()
                .map(code -> {
                    String value = code.identifier() + "," + code.type() + "," + code.name();
                    String label = "(" + code.type() + ") " + code.identifier() + " - " + code.name();
                    return new CarlosMeasurementMapAddViewModel.OptionItem(value, label, value.equals(selected));
                })
                .toList();
        List<CarlosMeasurementMapAddViewModel.OptionItem> loincOptions = searchLoincCodes(query).stream()
                .map(code -> new CarlosMeasurementMapAddViewModel.OptionItem(
                        code.getLoincCode(),
                        code.getLoincCode() + " - " + (code.getName() != null ? code.getName().trim() : ""),
                        false))
                .toList();
        return new CarlosMeasurementMapAddViewModel(selected, query, unmappedOptions, loincOptions, outcome);
    }

    /**
     * Assembles the form model for mapping a flowsheet measurement type to a chosen LOINC code.
     *
     * @param loinc String target LOINC code
     * @return CarlosMeasurementMapAddForLoincViewModel prepared flowsheet-mapping view model
     */
    public CarlosMeasurementMapAddForLoincViewModel addForLoinc(String loinc) {
        List<MeasurementOption> options = new ArrayList<>();
        for (EctMeasurementTypesBean type : measurementTypeLoader.all()) {
            String value = type.getType() + "," + FLOWSHEET_TYPE + "," + type.getTypeDisplayName();
            options.add(new MeasurementOption(value, type.getTypeDisplayName(), type.getType()));
        }
        return new CarlosMeasurementMapAddForLoincViewModel(loinc, options);
    }

    /**
     * Assembles the form model for remapping an existing mapping row to another LOINC code.
     *
     * @param id String existing mapping row identifier
     * @param identifier String observation or measurement identifier
     * @param name String observation or measurement name
     * @param type String source laboratory feed type
     * @param searchString String search filter for LOINC code names
     * @param outcome String write outcome attribute, or {@code null}
     * @return CarlosMeasurementMapRemapViewModel prepared remap view model
     */
    public CarlosMeasurementMapRemapViewModel remapForm(String id, String identifier, String name, String type,
                                                        String searchString, String outcome) {
        String query = searchString != null ? searchString : "";
        List<CarlosMeasurementMapRemapViewModel.OptionItem> loincOptions = searchLoincCodes(query).stream()
                .map(code -> new CarlosMeasurementMapRemapViewModel.OptionItem(
                        code.getLoincCode(),
                        code.getLoincCode() + " - " + code.getName()))
                .toList();
        return new CarlosMeasurementMapRemapViewModel(
                id,
                identifier != null ? identifier : "",
                name != null ? name : "",
                type != null ? type : "",
                query,
                loincOptions,
                outcome);
    }

    /**
     * Assembles the table model for searching, deleting, and launching remaps of mappings.
     *
     * @param searchString String search filter for mapping names
     * @param outcome String write outcome attribute, or {@code null}
     * @return CarlosMeasurementMapRemoveViewModel prepared mapping table view model
     */
    public CarlosMeasurementMapRemoveViewModel removeTable(String searchString, String outcome) {
        String query = searchString != null ? searchString : "";
        List<MappingRow> rows = measurementMapDao.findMeasurementsByName(likePattern(query)).stream()
                .map(mapping -> new MappingRow(
                        mapping.getId(),
                        mapping.getIdentCode(),
                        mapping.getLoincCode(),
                        mapping.getName(),
                        mapping.getLabType(),
                        LocalAddress.of("/encounter/oscarMeasurements/ViewRemapMeasurementMap")
                                .with("id", mapping.getId())
                                .with("identifier", mapping.getIdentCode())
                                .with("name", mapping.getName())
                                .with("type", mapping.getLabType())
                                .toString()))
                .toList();
        return new CarlosMeasurementMapRemoveViewModel(query, rows, outcome);
    }

    /**
     * Assembles the full LOINC mapping overview table and unmapped code columns.
     *
     * @return CarlosMeasurementMapOverviewViewModel prepared overview view model
     */
    public CarlosMeasurementMapOverviewViewModel overview() {
        List<UnmappedCode> unmapped = loadUnmappedCodes();
        Set<String> labTypeSet = new TreeSet<>();
        for (String source : measurementMapDao.findDistinctLabTypes()) {
            if (source != null && !source.isBlank()) {
                labTypeSet.add(source);
            }
        }
        for (UnmappedCode code : unmapped) {
            if (code.type() != null) {
                labTypeSet.add(code.type());
            }
        }
        labTypeSet.remove(FLOWSHEET_TYPE);
        List<String> labTypes = List.copyOf(labTypeSet);

        List<String> loincCodes = new ArrayList<>(measurementMapDao.findDistinctLoincCodes());
        Collections.sort(loincCodes);

        List<LoincRow> rows = new ArrayList<>(loincCodes.size());
        boolean odd = true;
        for (String loincCode : loincCodes) {
            List<MeasurementMap> mapped = measurementMapDao.findByLoincCode(loincCode);
            String description = mapped.isEmpty() ? "" : mapped.get(0).getName();
            Map<String, MeasurementMap> byLabType = new HashMap<>();
            for (MeasurementMap map : mapped) {
                byLabType.put(map.getLabType(), map);
            }
            String flowsheetDisplay = formatDisplay(byLabType.get(FLOWSHEET_TYPE));
            String addMapUrl = LocalAddress.of("/encounter/oscarMeasurements/ViewAddMeasurementMap")
                    .with("loinc", loincCode)
                    .toString();
            List<String> labDisplays = new ArrayList<>(labTypes.size());
            for (String labType : labTypes) {
                labDisplays.add(formatDisplay(byLabType.get(labType)));
            }
            rows.add(new LoincRow(odd, flowsheetDisplay, addMapUrl, loincCode, description, labDisplays));
            odd = !odd;
        }

        List<UnmappedColumn> unmappedColumns = new ArrayList<>(labTypes.size());
        for (String labType : labTypes) {
            List<UnmappedEntry> entries = unmapped.stream()
                    .filter(code -> labType.equals(code.type()))
                    .map(code -> new UnmappedEntry(code.identifier(), code.name()))
                    .toList();
            unmappedColumns.add(new UnmappedColumn(labType, entries));
        }

        return new CarlosMeasurementMapOverviewViewModel(labTypes, 4 + labTypes.size(), rows, unmappedColumns);
    }

    private List<MeasurementMap> searchLoincCodes(String query) {
        return measurementMapDao.searchMeasurementsByName(likePattern(query));
    }

    private List<UnmappedCode> loadUnmappedCodes() {
        boolean matchName = Boolean.parseBoolean(
                CarlosProperties.getInstance().getProperty("MAP_BY_IDENTIFIER_AND_NAME", "false"));
        return measurementsExtDao.findUnmappedLabCodes(matchName).stream()
                .map(row -> new UnmappedCode(row[0], row[1], row[2]))
                .toList();
    }

    private static String likePattern(String searchString) {
        return "%" + searchString.replaceAll("\\s", "%") + "%";
    }

    private static String formatDisplay(MeasurementMap mapping) {
        if (mapping == null) {
            return "";
        }
        return mapping.getName() + ": " + mapping.getIdentCode();
    }

    private record UnmappedCode(String type, String identifier, String name) {
    }
}
