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
package io.github.carlos_emr.carlos.webserv.rest.conversion.summary;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.managers.AllergyManager;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SummaryItemTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SummaryTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Component
public class AllergiesSummary implements Summary {

    //private static Logger logger = MiscUtils.getLogger();

    @Autowired
    private AllergyManager allergyManager = null;


    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public SummaryTo1 getSummary(LoggedInInfo loggedInInfo, Integer demographicNo, String summaryCode) {

        SummaryTo1 summary = new SummaryTo1("Allergies", 0, SummaryTo1.ALLERGIES);

        List<SummaryItemTo1> list = summary.getSummaryItem();

        List<Allergy> allergies = allergyManager.getActiveAllergies(loggedInInfo, demographicNo);
        String entryUrl = ".." + RxPageResolver.allergies(loggedInInfo) + "?demographicNo=" + demographicNo;
        for (Allergy allergy : allergies) {

            SummaryItemTo1 summaryItem = new SummaryItemTo1(allergy.getId(), allergy.getDescription(), entryUrl, "allergy");

            if ("1".equalsIgnoreCase(allergy.getSeverityOfReaction())) {
                //summaryItem.setIndicatorClass("mild");
            } else if ("2".equalsIgnoreCase(allergy.getSeverityOfReaction())) {
                summaryItem.setIndicatorClass("moderate");
            } else if ("3".equalsIgnoreCase(allergy.getSeverityOfReaction())) {
                summaryItem.setIndicatorClass("severe");
            }

            summaryItem.setWarning(allergy.getSeverityOfReactionDesc());
            list.add(summaryItem);
        }

        return summary;
    }
}
