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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.io.IOException;
import java.util.Date;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDeletedDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementTypeDeleted;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;



import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public class EctDeleteMeasurementTypesController extends PageSupport {
    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final MeasurementTypeDao measurementTypeDao;
    private final MeasurementGroupDao measurementGroupDao;
    private final MeasurementTypeDeletedDao measurementTypeDeletedDao;
    private final SecurityInfoManager securityInfoManager;

    public EctDeleteMeasurementTypesController(MeasurementTypeDao measurementTypeDao,
            MeasurementGroupDao measurementGroupDao, MeasurementTypeDeletedDao measurementTypeDeletedDao,
            SecurityInfoManager securityInfoManager) {
        this.measurementTypeDao = measurementTypeDao;
        this.measurementGroupDao = measurementGroupDao;
        this.measurementTypeDeletedDao = measurementTypeDeletedDao;
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/DeleteMeasurementTypes",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(forward = "/encounter/oscarMeasurements/SetupDisplayMeasurementTypes")
    public String execute()
            throws ServletException, IOException {
        // Writes only from the form's POST: a link, image tag or prefetch must never change the
        // measurement configuration (issue #3335).
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null) || securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin.measurements", "w", null)) {
            if (deleteCheckbox != null) {
                for (int i = 0; i < deleteCheckbox.length; i++) {
                    MiscUtils.getLogger().debug(deleteCheckbox[i]);

                    MeasurementType mt = measurementTypeDao.find(Integer.parseInt(deleteCheckbox[i]));
                    if (mt != null) {

                        for (MeasurementGroup g : measurementGroupDao.findByTypeDisplayName(mt.getTypeDisplayName())) {
                            measurementGroupDao.remove(g.getId());
                        }

                        MeasurementTypeDeleted mtd = new MeasurementTypeDeleted();
                        mtd.setType(mt.getType());
                        mtd.setTypeDisplayName(mt.getTypeDisplayName());
                        mtd.setTypeDescription(mt.getTypeDescription());
                        mtd.setMeasuringInstruction(mt.getMeasuringInstruction());
                        mtd.setValidation(mt.getValidation());
                        mtd.setDateDeleted(new Date());
                        measurementTypeDeletedDao.persist(mtd);

                        measurementTypeDao.remove(mt.getId());


                    }


                }
            }


            MeasurementTypes mt = MeasurementTypes.getInstance();
            mt.reInit();
            return SUCCESS;

        } else {
            throw new SecurityException("missing required sec object (_admin.measurements)");
        }
    }
    @FormField
    private String[] deleteCheckbox;

    public String[] getDeleteCheckbox() {
        return deleteCheckbox;
    }

    public void setDeleteCheckbox(String[] deleteCheckbox) {
        this.deleteCheckbox = deleteCheckbox;
    }
}
