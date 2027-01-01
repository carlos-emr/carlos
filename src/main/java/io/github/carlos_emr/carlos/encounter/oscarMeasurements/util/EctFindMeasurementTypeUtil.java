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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import java.io.InputStream;
import java.util.Vector;

import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.Unmarshaller;
import javax.xml.transform.sax.SAXSource;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.prop.EctFormProp;

//import com.ibatis.commons.resources.Resources;
/*
 * Author: Ivy Chan
 * Company: iConcept Technologes Inc.
 * Created on: October 31, 2004
 */

public class EctFindMeasurementTypeUtil {

    public EctFindMeasurementTypeUtil() {
    }

    static public EctFormProp getEctMeasurementsType(InputStream is) {
        EctFormProp ret = null;
        try {
            JAXBContext ctx = JAXBContext.newInstance(EctFormProp.class);
            Unmarshaller unmarshaller = ctx.createUnmarshaller();
            SAXSource source = XmlUtils.createSecureJaxbSource(is);
            ret = (EctFormProp) unmarshaller.unmarshal(source);
        } catch (Exception exc) {
            MiscUtils.getLogger().error("Error ({})", exc.getClass().getSimpleName());
        }
        return ret;
    }


    /**
     * The measurement types a form definition declares, read from the {@link EctFormProp} JAXB
     * bound for THIS stream. The static {@link EctFormProp#getMeasurementTypes()} accumulator is
     * reset and refilled by every unmarshal in the JVM, so two forms opened at the same time could
     * see each other's definitions through it; callers must not fall back to it.
     *
     * @return the declared measurement types (a valid definition may declare none)
     * @throws IllegalStateException when the stream does not unmarshal as a form definition;
     *                               an empty rule set must not stand in for a broken file, since
     *                               a save validated against it would check nothing
     */
    public static Vector<EctMeasurementTypesBean> loadMeasurementTypes(InputStream is) {
        EctFormProp formProp = getEctMeasurementsType(is);
        if (formProp == null) {
            throw new IllegalStateException("form definition could not be read");
        }
        return formProp.getMeasurements() == null ? new Vector<>() : formProp.getMeasurements();
    }

}
