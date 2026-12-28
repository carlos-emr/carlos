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

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.apache.commons.validator.GenericValidator;
import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementCSSLocation;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.util.ConversionUtils;

public class EctValidation {

    public String regCharacterExp = "^[\\w\\s,.?]*$";

    public EctValidation() {
    }


    public String getRegCharacterExp() {
        return this.regCharacterExp;
    }

    public List<Validations> getValidationType(String inputType, String mInstrc) {
        MeasurementTypeDao dao = SpringUtils.getBean(MeasurementTypeDao.class);
        return rulesOf(dao.findByTypeAndMeasuringInstruction(inputType, mInstrc));
    }

    /**
     * The rules the given catalogue rows name, in the order of the rows.
     *
     * @param types rows of the measurement type catalogue
     * @return their rules; empty when no row names an existing one
     */
    public List<Validations> rulesOf(List<MeasurementType> types) {
        List<Validations> result = new ArrayList<Validations>();
        if (types.isEmpty()) {
            return result;
        }

        ValidationsDao vDao = SpringUtils.getBean(ValidationsDao.class);
        for (MeasurementType type : types) {
            Validations vs = vDao.find(ConversionUtils.fromIntString(type.getValidation()));
            if (vs != null) {
                result.add(vs);
            }
        }
        return result;
    }

    public boolean matchRegExp(String regExp, String inputValue) {

        boolean validation = true;

        MiscUtils.getLogger().debug("matchRegExp function is called.");

        if (!GenericValidator.isBlankOrNull(regExp) && !GenericValidator.isBlankOrNull(inputValue)) {
            MiscUtils.getLogger().debug("both the regExp and inputValue is not blank nor null.");
            if (!inputValue.matches(regExp)) {
                MiscUtils.getLogger().debug("Regexp not matched");
                validation = false;

            }

        }
        return validation;
    }


    public boolean isInRange(Double dMax, Double dMin, String inputValue) {

        boolean validation = true;

        if ((dMax != null && dMax != 0) || (dMin != null && dMin != 0)) {
            if (GenericValidator.isDouble(inputValue)) {
                double dValue = Double.parseDouble(inputValue);

                if (!GenericValidator.isInRange(dValue, dMin, dMax)) {
                    validation = false;
                }
            } else if (!GenericValidator.isBlankOrNull(inputValue)) {
                validation = false;
            }
        }
        return validation;
    }


    public boolean maxLength(Integer iMax, String inputValue) {

        boolean validation = true;

        if (iMax != null && iMax != 0) {
            if (!GenericValidator.maxLength(inputValue, iMax)) {
                validation = false;
            }
        }
        return validation;
    }

    public boolean minLength(Integer iMin, String inputValue) {

        boolean validation = true;

        if (iMin != null && iMin != 0) {
            if (!GenericValidator.minLength(inputValue, iMin)) {
                validation = false;
            }
        }
        return validation;
    }

    public boolean isInteger(String inputValue) {

        boolean validation = true;


        if (!GenericValidator.isInt(inputValue)) {
            validation = false;
        }


        return validation;
    }

    public boolean isDate(String inputValue) {

        boolean validation = true;
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        sdf.setLenient(false);

        try {
            Date d = sdf.parse(inputValue);
            Calendar c = Calendar.getInstance();
            c.setTime(d);
            if (c.get(Calendar.YEAR) > 9999) { // to prevent date parsing of more than 4-digit year
                validation = false;
            }
        } catch (ParseException e) {
            validation = false;
        }

        return validation;
    }

    /**
     * Whether an observation date has not come yet. Readers take the latest observation date as the patient's current
     * reading, so a reading dated ahead would stay "current" until that day. The calendar day after today still
     * counts as today: a browser east of the server can already have reached it.
     *
     * @param observed the date a reading was taken
     * @return {@code true} when a reading with this date must be refused
     */
    public boolean isFutureDate(Date observed) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate day = LocalDate.ofInstant(Instant.ofEpochMilli(observed.getTime()), zone);
        return day.isAfter(LocalDate.now(zone).plusDays(1));
    }

    public boolean isNumeric(Boolean numeric, String inputValue) {

        boolean validation = true;

        if (numeric != null && numeric.booleanValue() == true) {
            try {
                Double.valueOf(inputValue);
            } catch (NumberFormatException e) {
                validation = false;
            }
        }

        return validation;
    }

    public boolean isValidBloodPressure(String regExp, String inputValue) {

        boolean validation = true;

        if (inputValue.split("/").length > 1 && (regExp == null || regExp.isEmpty())) {
            // this field is not blood pressure, no need to validate
            return validation;
        }

        if (matchRegExp(regExp, inputValue)) {
            MiscUtils.getLogger().debug("/");
            int slashIndex = inputValue.indexOf("/");
            MiscUtils.getLogger().debug(slashIndex);
            if (slashIndex >= 0) {
                String systolic = inputValue.substring(0, slashIndex);
                String diastolic = inputValue.substring(slashIndex + 1);
                MiscUtils.getLogger().debug("The systolic value is " + systolic);
                MiscUtils.getLogger().debug("The diastolic value is " + diastolic);
                int iSystolic = 0;
                int iDiastolic = 0;
                try {
                    iSystolic = Integer.parseInt(systolic);
                    iDiastolic = Integer.parseInt(diastolic);
                } catch (NumberFormatException e) {
                    MiscUtils.getLogger().error("Wrong input for blood pressure");
                    validation = false;
                }
                if (iDiastolic > iSystolic) {
                    validation = false;
                } else if (iDiastolic > 300 || iSystolic > 300) {
                    validation = false;
                }
            }
        }
        return validation;
    }


    /*****************************************************************************************
     * find the css path from the database.
     * Use commented code to find css path from properties file
     *
     * @return String
     ******************************************************************************************/
    public String getCssPath(String inputGroupName) {
        String cssLocation = null;
        MeasurementGroupStyleDao dao = SpringUtils.getBean(MeasurementGroupStyleDao.class);
        MeasurementCSSLocationDao cssDao = SpringUtils.getBean(MeasurementCSSLocationDao.class);
        List<MeasurementGroupStyle> styles = dao.findByGroupName(inputGroupName);
        for (MeasurementGroupStyle style : styles) {
            MeasurementCSSLocation location = cssDao.find(style.getCssId());
            String place = "StreamStyleSheet?cssfilename="; // Streams by default

            // Use the following commented code in place of the above line to allow the
            // option of using the oscarMeasurement_css property to form the css path.
            // If using this code, also uncomment the line in oscar.login.Startup.java
            // that checks and sets that property.
            /*
             * String downloadMethod = CarlosProperties.getInstance().getProperty("oscarMeasurement_css_download_method");
             * String place = "";
             * if (downloadMethod == null || !(downloadMethod.equalsIgnoreCase("stream"))) {
             *    place = CarlosProperties.getInstance().getProperty("oscarMeasurement_css");
             *    if(!place.endsWith("/"))
             *       place = new StringBuilder(place).insert(place.length(),"/").toString();
             * } else {
             *    place = "StreamStyleSheet?cssfilename=";
             * }
             */
            if (location != null) {
                cssLocation = place + location.getLocation();
            }
        }
        return cssLocation;
    }

    /*****************************************************************************************
     * find the css name from the database
     *
     * @return String
     ******************************************************************************************/
    public String getCssName(String inputGroupName) {
        String cssName = null;

        MeasurementGroupStyleDao dao = SpringUtils.getBean(MeasurementGroupStyleDao.class);
        MeasurementCSSLocationDao cssDao = SpringUtils.getBean(MeasurementCSSLocationDao.class);
        List<MeasurementGroupStyle> styles = dao.findByGroupName(inputGroupName);
        for (MeasurementGroupStyle style : styles) {
            MeasurementCSSLocation location = cssDao.find(style.getCssId());

            if (location != null) {
                cssName = location.getLocation();
            }
        }
        return cssName;
    }
}
