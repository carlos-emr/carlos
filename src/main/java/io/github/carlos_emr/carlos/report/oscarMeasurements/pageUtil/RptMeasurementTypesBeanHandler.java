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

package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import java.util.List;
import java.util.Vector;

/** The rows of a chronic disease report form: the measurement types of a group and their instructions. */
public class RptMeasurementTypesBeanHandler implements java.io.Serializable {

    @java.io.Serial private static final long serialVersionUID = 1L;

    Vector<RptMeasurementTypesBean> measurementTypeVector = new Vector<RptMeasurementTypesBean>();
    Vector<RptMeasuringInstructionBeanHandler> measuringInstrcBeanVector = new Vector<RptMeasuringInstructionBeanHandler>();

    private RptMeasurementTypesBeanHandler() { }

    static RptMeasurementTypesBeanHandler snapshot(RptMeasurementTypesBeanHandler source) {
        var result = new RptMeasurementTypesBeanHandler();
        for (var type : source.getMeasurementTypeVector()) {
            result.measurementTypeVector.add(new RptMeasurementTypesBean(type.getId(), type.getType(),
                    type.getTypeDisplayName(), type.getTypeDesc(), type.getMeasuringInstrc(), type.getValidation()));
        }
        for (var instructions : source.getMeasuringInstrcBeanVector()) {
            result.measuringInstrcBeanVector.add(RptMeasuringInstructionBeanHandler.snapshot(instructions));
        }
        return result;
    }

    /**
     * @param types        the measurement types of a group, one for each row of a report form
     * @param instructions the measuring instructions of the row at the same place
     */
    public RptMeasurementTypesBeanHandler(List<RptMeasurementTypesBean> types,
                                          List<RptMeasuringInstructionBeanHandler> instructions) {
        measurementTypeVector.addAll(types);
        measuringInstrcBeanVector.addAll(instructions);
    }

    public Vector<RptMeasurementTypesBean> getMeasurementTypeVector() {
        return measurementTypeVector;
    }

    public Vector<RptMeasuringInstructionBeanHandler> getMeasuringInstrcBeanVector() {
        return measuringInstrcBeanVector;
    }
}
