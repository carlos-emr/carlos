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
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBean;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The types of measurements of the clinic, and the rules that a value of a type can be checked with. */
@Service
@Transactional(readOnly = true)
public class MeasurementTypeLoader {

    private final MeasurementTypeDao types;
    private final ValidationsDao rules;

    public MeasurementTypeLoader(MeasurementTypeDao types, ValidationsDao rules) {
        this.types = types;
        this.rules = rules;
    }

    /**
     * All types, each measuring instruction of a type on its own, by name or in the order in which they were added, as the
     * clinic has set it. A type whose rule does not exist is left out: no value could be entered for it.
     */
    public List<EctMeasurementTypesBean> all() {
        Map<Integer, Validations> known = rules.findAll().stream()
                .collect(Collectors.toMap(Validations::getId, Function.identity()));
        return sorted().stream().map(type -> shown(type, known)).filter(Objects::nonNull).toList();
    }

    /** The names of the types in alphabetical order, each once. */
    public List<String> names() {
        return types.findUniqueTypeDisplayNames().stream().map(String::valueOf).toList();
    }

    /** The rules by name. */
    public List<EctValidationsBean> rules() {
        return rules.findAll().stream().sorted(Validations.NameComparator)
                .map(rule -> new EctValidationsBean(rule.getName(), rule.getId())).toList();
    }

    private List<MeasurementType> sorted() {
        return "true".equals(CarlosProperties.getInstance().getProperty("oscarMeasurements.orderGroupById", "false"))
                ? types.findAllOrderById() : types.findAllOrderByName();
    }

    private static EctMeasurementTypesBean shown(MeasurementType type, Map<Integer, Validations> known) {
        Validations rule = StringUtils.isEmpty(type.getValidation()) ? null
                : known.get(ConversionUtils.fromIntString(type.getValidation()));
        return rule == null ? null : new EctMeasurementTypesBean(type.getId(), type.getType(), type.getTypeDisplayName(),
                type.getTypeDescription(), type.getMeasuringInstruction(), rule.getName());
    }
}
