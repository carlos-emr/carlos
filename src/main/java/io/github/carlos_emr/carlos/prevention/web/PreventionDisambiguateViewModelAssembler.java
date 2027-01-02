/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.web.PreventionDisambiguateViewModel.Choice;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds the {@link PreventionDisambiguateViewModel} for choosing among multiple CVC vaccines
 * mapped to a prevention type.
 */
@Service
public class PreventionDisambiguateViewModelAssembler {

    private static final String DATE_FORMAT = "yyyy-MM-dd HH:mm";
    private static final String ADD_PREVENTION_PATH = "/prevention/ViewAddPreventionData";

    private final CVCMappingDao cvcMappingDao;
    private final CVCImmunizationDao cvcImmunizationDao;

    /**
     * Creates the assembler with the required CVC DAOs.
     *
     * @param cvcMappingDao      CVCMappingDao mapping lookup DAO
     * @param cvcImmunizationDao CVCImmunizationDao vaccine lookup DAO
     */
    public PreventionDisambiguateViewModelAssembler(CVCMappingDao cvcMappingDao,
            CVCImmunizationDao cvcImmunizationDao) {
        this.cvcMappingDao = cvcMappingDao;
        this.cvcImmunizationDao = cvcImmunizationDao;
    }

    /**
     * Assembles the disambiguation popup model for the given prevention type and patient.
     *
     * @param user           LoggedInInfo current authenticated user
     * @param prevention     String prevention type name
     * @param demographicNo  String patient demographic identifier
     * @param prevResultDesc String optional result description carried forward
     * @return PreventionDisambiguateViewModel ready for rendering
     * @throws NumberFormatException if {@code demographicNo} is not a valid integer
     * @throws IllegalStateException if today's formatted date cannot be parsed
     */
    public PreventionDisambiguateViewModel assemble(LoggedInInfo user, String prevention, String demographicNo,
            String prevResultDesc) {
        List<CVCMapping> mappings = cvcMappingDao.findMultipleByOscarName(prevention);
        Map<String, String> choiceMap = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        Set<String> repeatedNames = new HashSet<>();
        boolean unavailable = mappings.isEmpty();

        for (CVCMapping mapping : mappings) {
            String code = mapping.getCvcSnomedId();
            if (code == null || code.isBlank()) {
                unavailable = true;
                continue;
            }
            if (choiceMap.containsKey(code)) {
                continue;
            }
            CVCImmunization vaccine = cvcImmunizationDao.findBySnomedConceptId(code);
            if (vaccine == null || !code.equals(vaccine.getSnomedConceptId())
                    || vaccine.getPicklistName() == null || vaccine.getPicklistName().isBlank()) {
                unavailable = true;
                continue;
            }
            String name = vaccine.getPicklistName().strip();
            choiceMap.put(code, name);
            if (!names.add(name)) {
                repeatedNames.add(name);
            }
        }

        String safeResultDesc = StringUtils.defaultString(prevResultDesc);
        List<Choice> choices = new ArrayList<>(choiceMap.size());
        for (Map.Entry<String, String> entry : choiceMap.entrySet()) {
            String code = entry.getKey();
            String label = entry.getValue();
            String url = LocalAddress.of(ADD_PREVENTION_PATH)
                    .with("snomedId", code)
                    .with("prevention", prevention)
                    .with("demographic_no", demographicNo)
                    .with("prevResultDesc", safeResultDesc)
                    .toString();
            choices.add(new Choice(url, label, repeatedNames.contains(label) ? code : null));
        }

        String fallbackUrl = LocalAddress.of(ADD_PREVENTION_PATH)
                .with("prevention", prevention)
                .with("demographic_no", demographicNo)
                .with("prevResultDesc", safeResultDesc)
                .toString();

        Integer demographicId = Integer.valueOf(demographicNo);
        Date dob = PreventionData.getDemographicDateOfBirth(user, demographicId);
        Date dateOfPrev = parseNow();
        String age = UtilDateUtilities.calcAgeAtDate(dob, dateOfPrev);
        DemographicData demoData = new DemographicData();
        String[] demoInfo = demoData.getNameAgeSexArray(user, demographicId);
        String nameAge = demoInfo[0] + ", " + demoInfo[1] + " " + demoInfo[2] + " " + age;

        return new PreventionDisambiguateViewModel(nameAge, unavailable, choices, fallbackUrl);
    }

    private static Date parseNow() {
        String prevDate = UtilDateUtilities.getToday(DATE_FORMAT);
        try {
            return new SimpleDateFormat(DATE_FORMAT).parse(prevDate);
        } catch (ParseException e) {
            throw new IllegalStateException("Unable to parse current date", e);
        }
    }
}
