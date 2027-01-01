/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.merge.MergedDemographicTemplate;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.EDocUtil.EDocSort;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import org.springframework.beans.factory.annotation.Autowired;

public class DocumentMergeDemographicDAOImpl extends DocumentDaoImpl implements DocumentMergeDemographicDAO {

    private DemographicDao demographicDao;

    /**
     * Injects the demographic DAO used to resolve merged patient records.
     *
     * @param demographicDao DemographicDao used for merge lookups
     */
    @Autowired
    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    @Override
    public List<Object[]> findDocuments(final String module, String moduleid, final String docType,
                                        final boolean includePublic, final boolean includeDeleted, final boolean includeActive, final EDocSort sort,
                                        final Date since) {
        List<Object[]> result = super.findDocuments(module, moduleid, docType, includePublic, includeDeleted,
                includeActive, sort, since);
        // Public documents are already module-wide. A provider or other module ID
        // is in a different namespace and must never be expanded as a patient.
        if (includePublic || !Module.DEMOGRAPHIC.getName().equals(module)) return result;
        MergedDemographicTemplate<Object[]> template = new MergedDemographicTemplate<Object[]>(demographicDao) {
            @Override
            protected List<Object[]> findById(Integer demographic_no) {
                return DocumentMergeDemographicDAOImpl.super.findDocuments(module, demographic_no.toString(), docType,
                        includePublic, includeDeleted, includeActive, sort, since);
            }
        };
        return template.findMerged(ConversionUtils.fromIntString(moduleid), result);
    }

    @Override
    public List<Document> findByDemographicId(String demoNo) {
        List<Document> result = super.findByDemographicId(demoNo);
        MergedDemographicTemplate<Document> template = new MergedDemographicTemplate<Document>(demographicDao) {
            @Override
            protected List<Document> findById(Integer demographic_no) {
                return DocumentMergeDemographicDAOImpl.super.findByDemographicId(demographic_no.toString());
            }
        };
        return template.findMerged(ConversionUtils.fromIntString(demoNo), result);
    }

}
