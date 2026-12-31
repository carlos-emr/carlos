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


package io.github.carlos_emr.carlos.report.data;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * @author Jay Gallagher
 * <p>
 * create table demographicSets (
 * demographic_no int(10),
 * set_name varchar(20),
 * eligibility char(1)
 * );
 */

public class DemographicSets {

    private DemographicSetsDao demographicSetsDao = SpringUtils.getBean(DemographicSetsDao.class);


    public DemographicSets() {
    }

    public void addDemographicSet(String setName, String demographic) {
        addDemographicSet(setName, List.of(demographic));
    }

    public void addDemographicSet(String setName, List<String> demoList) {
        demographicSetsDao.addActiveMembers(setName, demoList.stream().map(Integer::valueOf).toList());
    }

    public List<String> getDemographicSet(List<String> setNames) {
        List<String> retval = new ArrayList<String>();

        List<io.github.carlos_emr.carlos.commn.model.DemographicSets> dss = demographicSetsDao.findBySetNames(setNames);
        for (io.github.carlos_emr.carlos.commn.model.DemographicSets ds : dss) {
            retval.add(String.valueOf(ds.getDemographicNo()));
        }

        return retval;
    }

    public List<String> getDemographicSets() {
        return demographicSetsDao.findSetNames();
    }
}
