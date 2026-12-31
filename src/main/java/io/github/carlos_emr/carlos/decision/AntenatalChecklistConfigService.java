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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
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
 */
package io.github.carlos_emr.carlos.decision;

import java.io.IOException;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;

/**
 * Checks and stores the clinic's own version of the antenatal checklist.
 *
 * <p>{@link DesAntenatalPlannerChecklistHandler_99_12} draws the list on every antenatal planner. It leaves out what it
 * does not know, but a week whose number it cannot read stops the whole page.
 *
 * @since 2026-12-29
 */
@Service
public class AntenatalChecklistConfigService {

    private static final Pattern WEEK_NUMBER = Pattern.compile("\\d{1,3}");

    /**
     * Replaces the checklist of the clinic.
     *
     * @throws InvalidConfigurationException with a sentence for the user, if the planner cannot use this document
     * @throws IOException                   if it cannot be stored; the list in use stays as it is
     */
    public void save(String xml) throws InvalidConfigurationException, IOException {
        Document checklist = AntenatalRiskConfigService.parse(xml);
        if (!"checklist".equals(checklist.getDocumentElement().getTagName())) {
            throw new InvalidConfigurationException("The root element must be <checklist>.");
        }
        NodeList weeks = checklist.getElementsByTagName("week");
        for (int i = 0; i < weeks.getLength(); i++) {
            if (!WEEK_NUMBER.matcher(((Element) weeks.item(i)).getAttribute("number")).matches()) {
                throw new InvalidConfigurationException("Every <week> needs a whole number in its attribute \"number\".");
            }
        }
        // Items mix text and formatting elements. Indentation would become part of the text.
        new AntenatalRiskConfigService(
                AntenatalConfigLocation.configuredPath(AntenatalConfigLocation.CHECKLIST_FILE_NAME))
                .store(checklist, false);
    }
}
