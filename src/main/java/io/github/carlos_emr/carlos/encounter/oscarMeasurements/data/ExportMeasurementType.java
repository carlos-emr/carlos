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


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.data;

import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBeanHandler;

/**
 * This class is used to export measurement types in the following format
 * <measurement
 * type="NOSK"
 * typeDesc="Smoking"
 * typeDisplayName="Number of Cigarettes per day"
 * measuringInstrc="Cigarettes per day">
 * <validationRule
 * name="Numeric Value: 0 to 300"
 * maxValue="300"
 * minValue="0"
 * isNumeric="1"/>
 * </measurement>
 *
 * @author jay
 */
public class ExportMeasurementType {

    private final ValidationsDao validationsDao;

    /**
     * Creates a new instance of ExportMeasurementType
     *
     * @param validationsDao ValidationsDao repository used to look up validation rules by name
     */
    public ExportMeasurementType(ValidationsDao validationsDao) {
        this.validationsDao = validationsDao;
    }

    private XmlElement createXMLMeasurement(String type, String typeDesc, String typeDisplayName, String measuringInstrc) {
        //Document doc = new Document();
        XmlElement me = new XmlElement("measurement");
        me.setAttribute("type", type);
        me.setAttribute("typeDesc", typeDesc);
        me.setAttribute("typeDisplayName", typeDisplayName);
        me.setAttribute("measuringInstrc", measuringInstrc);

        return me;
    }

    private XmlElement createXMLValidation(String name, String maxValue, String minValue, String isDate, String isNumeric, String regularExp, String maxLength, String minLength) {
        XmlElement va = new XmlElement("validationRule");

        addAttributeifValueNotNull(va, "name", name);
        addAttributeifValueNotNull(va, "maxValue", maxValue);
        addAttributeifValueNotNull(va, "minValue", minValue);
        addAttributeifValueNotNull(va, "isDate", isDate);
        addAttributeifValueNotNull(va, "isNumeric", isNumeric);
        addAttributeifValueNotNull(va, "regularExp", regularExp);
        addAttributeifValueNotNull(va, "maxLength", maxLength);
        addAttributeifValueNotNull(va, "minLength", minLength);

        return va;
    }

    private void addAttributeifValueNotNull(XmlElement element, String attr, String value) {
        if (value != null) {
            element.setAttribute(attr, value);
        }
    }


    public XmlElement exportElement(EctMeasurementTypesBean mtb) {
        XmlElement measurement = createXMLMeasurement(mtb.getType(), mtb.getTypeDesc(), mtb.getTypeDisplayName(), mtb.getMeasuringInstrc());

        EctValidationsBeanHandler valBeanHandler = new EctValidationsBeanHandler(validationsDao);
        EctValidationsBean v = valBeanHandler.getValidation(mtb.getValidationName()); //(EctValidationsBean) validationRules.get(i);
        measurement.addContent(createXMLValidation(v.getName(), v.getMaxValue(), v.getMinValue(), v.getIsDate(), v.getIsNumeric(), v.getRegularExp(), v.getMaxLength(), v.getMinLength()));

        return measurement;
    }

    public String export(EctMeasurementTypesBean mtb) {
        XmlElement measurement = createXMLMeasurement(mtb.getType(), mtb.getTypeDesc(), mtb.getTypeDisplayName(), mtb.getMeasuringInstrc());

        EctValidationsBeanHandler valBeanHandler = new EctValidationsBeanHandler(validationsDao);
        EctValidationsBean v = valBeanHandler.getValidation(mtb.getValidationName()); //(EctValidationsBean) validationRules.get(i);
        measurement.addContent(createXMLValidation(v.getName(), v.getMaxValue(), v.getMinValue(), v.getIsDate(), v.getIsNumeric(), v.getRegularExp(), v.getMaxLength(), v.getMinLength()));

        return measurement.toXml(XmlFormat.pretty());
    }

}
