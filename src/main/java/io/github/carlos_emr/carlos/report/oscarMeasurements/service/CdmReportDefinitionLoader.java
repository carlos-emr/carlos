/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.oscarMeasurements.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptMeasurementTypesBean;
import io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptMeasurementTypesBeanHandler;
import io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil.RptMeasuringInstructionBeanHandler;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/** Reads which measurements a chronic disease report can be made for, and the rules of their values. */
@Service
public class CdmReportDefinitionLoader {
    private final MeasurementGroupDao groups;
    private final MeasurementTypeDao types;
    private final MeasurementDao measurements;
    private final ValidationsDao validations;

    public CdmReportDefinitionLoader(MeasurementGroupDao groups, MeasurementTypeDao types,
                                     MeasurementDao measurements, ValidationsDao validations) {
        this.groups = groups;
        this.types = types;
        this.measurements = measurements;
        this.validations = validations;
    }

    /** The names of the groups, each one once. */
    public Collection<String> groupNames() {
        return groups.findAll().stream().map(MeasurementGroup::getName)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * The measurement types of a group and, for each, the instructions that a report offers.
     *
     * <p>The instructions stored on existing readings are read for all of the group's types in
     * a single query, not one query per type, because the lookup scans {@code measurements}.</p>
     */
    public RptMeasurementTypesBeanHandler load(String group) {
        List<List<MeasurementType>> typesOfGroup = groups.findByName(group).stream()
                .map(MeasurementGroup::getTypeDisplayName).filter(Objects::nonNull).sorted()
                .map(name -> types.findByTypeDisplayName(name).stream()
                        .sorted(Comparator.comparing(MeasurementType::getTypeDescription)).toList())
                .toList();
        Set<String> codes = typesOfGroup.stream().flatMap(List::stream).map(MeasurementType::getType)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, List<String>> stored = measurements.findDistinctMeasuringInstructionsByTypes(codes);

        List<RptMeasurementTypesBean> rows = new ArrayList<>();
        List<RptMeasuringInstructionBeanHandler> instructions = new ArrayList<>();
        for (List<MeasurementType> sameName : typesOfGroup) {
            for (MeasurementType type : sameName) {
                rows.add(new RptMeasurementTypesBean(type.getId(), type.getType(), type.getTypeDisplayName(),
                        type.getTypeDescription(), type.getMeasuringInstruction(), type.getValidation()));
                // Row N of the report forms reads the Nth list, so one for each row.
                instructions.add(new RptMeasuringInstructionBeanHandler(sameName, stored));
            }
        }
        return new RptMeasurementTypesBeanHandler(rows, instructions);
    }

    /** Whether the values of a type are numbers. The first definition of the type decides. */
    public boolean isNumeric(String type) {
        return types.findByType(type).stream().findFirst().flatMap(this::ruleOf)
                // The flag is NULL on rules without numbers (Yes/No/NA, Provided/Revised/Reviewed).
                .filter(rule -> Boolean.TRUE.equals(rule.isNumeric())).isPresent();
    }

    /** The rule for the values of a type that are taken in this way. */
    public Optional<Validations> rule(String type, String instruction) {
        return types.findByTypeAndMeasuringInstruction(type, instruction).stream()
                .flatMap(definition -> ruleOf(definition).stream()).findFirst();
    }

    private Optional<Validations> ruleOf(MeasurementType type) {
        return Optional.ofNullable(validations.find(ConversionUtils.fromIntString(type.getValidation())));
    }
}
