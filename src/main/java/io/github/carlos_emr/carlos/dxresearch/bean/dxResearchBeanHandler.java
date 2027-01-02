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

package io.github.carlos_emr.carlos.dxresearch.bean;

import java.util.Vector;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;

public class dxResearchBeanHandler {

    Vector<dxResearchBean> dxResearchBeanVector = new Vector<dxResearchBean>();

    private final boolean loaded;

    public dxResearchBeanHandler(String demographicNo) {
        loaded = init(demographicNo);
    }

    /**
     * Whether the constructor's read finished. A read that failed part way leaves the list holding
     * only what was read before the failure, so a caller that reports the patient's registry must
     * not take it for the whole of it.
     *
     * @return {@code false} when the read failed
     */
    public boolean isLoaded() {
        return loaded;
    }

    public boolean init(String demographicNo) {

        boolean verdict = true;
        try {

            dxResearchCodingSystem codingSys = new dxResearchCodingSystem();
            String[] codingSystems = codingSys.getCodingSystems();

            DxresearchDAO dao = SpringUtils.getBean(DxresearchDAO.class);
            PartialDateDao partialDateDao = SpringUtils.getBean(PartialDateDao.class);
            for (int idx = 0; idx < codingSystems.length; ++idx) {
                String codingSystem = codingSystems[idx];

                for (Object[] o : dao.findResearchAndCodingSystemByDemographicAndCondingSystem(codingSystem, demographicNo)) {
                    String start_date = String.valueOf(o[0]);
                    String update_date = String.valueOf(o[1]);
                    String description = String.valueOf(o[2]);
                    String cds = String.valueOf(o[3]);
                    String dxresearch_no = String.valueOf(o[4]);
                    String status = String.valueOf(o[5]);
                    String providerNo = String.valueOf(o[6]);
                    if (partialDateDao != null) {
                        start_date = partialDateDao.getDatePartial(
                                start_date, PartialDate.DXRESEARCH, Integer.valueOf(dxresearch_no), PartialDate.DXRESEARCH_STARTDATE);
                    }
                    dxResearchBean bean = new dxResearchBean(description, dxresearch_no, cds, update_date, start_date, status, codingSystem, providerNo);
                    dxResearchBeanVector.add(bean);

                }
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            verdict = false;
        }
        return verdict;
    }

    public Vector<dxResearchBean> getDxResearchBeanVector() {
        return dxResearchBeanVector;
    }

    public Vector<String> getActiveCodeList() { //TODO: NEED TO CHECK STATUS
        Vector<String> v = new Vector<String>();
        for (int i = 0; i < dxResearchBeanVector.size(); i++) {
            dxResearchBean dx = dxResearchBeanVector.get(i);
            if (!v.contains(dx.getDxSearchCode())) {
                v.add(dx.getDxSearchCode());
            }
        }
        return v;
    }

    public Vector<String> getActiveCodeListWithCodingSystem() { //TODO: NEED TO CHECK STATUS
        Vector<String> v = new Vector<String>();
        for (int i = 0; i < dxResearchBeanVector.size(); i++) {
            dxResearchBean dx = dxResearchBeanVector.get(i);
            if (!v.contains(dx.getDxSearchCode())) {
                v.add(dx.getType() + ":" + dx.getDxSearchCode());
            }
        }
        return v;
    }

}
