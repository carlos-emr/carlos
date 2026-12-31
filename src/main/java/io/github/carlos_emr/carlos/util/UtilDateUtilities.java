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


package io.github.carlos_emr.carlos.util;

import java.text.ParseException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.ResourceBundle;

import io.github.carlos_emr.carlos.utility.CachedDateFormats;

/**
 * @deprecated 2013-04-28 use io.github.carlos_emr.carlos.util.DateUtils instead
 */
@Deprecated
public class UtilDateUtilities {

    public static Date StringToDate(String s) {
        return StringToDate(s, defaultPattern, defaultLocale);
    }

    public static Date StringToDate(String s, Locale locale) {
        return StringToDate(s, defaultPattern, locale);
    }

    public static Date StringToDate(String s, String spattern) {
        return StringToDate(s, spattern, defaultLocale);
    }

    public static Date StringToDate(String s, String spattern, Locale locale) {
        try {
            return CachedDateFormats.parse(s, spattern, locale);
        } catch (Exception exception) {
            return null;
        }
    }

    public static String DateToString(Date date) {
        return DateToString(date, defaultPattern, defaultLocale);
    }

    public static String DateToString(Date date, Locale locale) {
        return DateToString(date, defaultPattern, locale);
    }

    public static String DateToString(Date date, String spattern) {
        return DateToString(date, spattern, defaultLocale);
    }

    public static String DateToString(Date date, String spattern, Locale locale) {
        if (date != null) {
            return CachedDateFormats.format(date, spattern, locale);
        } else {
            return "";
        }
    }

    //"yyyy-MM-dd";
    public static String justYear(Date date) {
        return CachedDateFormats.format(date, "yyyy");
    }

    public static String justMonth(Date date) {
        return CachedDateFormats.format(date, "MM");
    }

    public static String justDay(Date date) {
        return CachedDateFormats.format(date, "dd");
    }

    public static Date Tomorrow() {
        Calendar c = GregorianCalendar.getInstance();
        c.roll(Calendar.DATE, 1);
        return c.getTime();
    }

    public static Date calcDate(String s, String s1, String s2) {
        if (s == null || s1 == null || s2 == null || s.isEmpty() || s1.isEmpty() || s2.isEmpty()) return (null);

        int i = Integer.parseInt(s);
        int j = Integer.parseInt(s1) - 1;
        int k = Integer.parseInt(s2);
        GregorianCalendar gregoriancalendar = new GregorianCalendar(i, j, k);
        return gregoriancalendar.getTime();
    }

    public static String calcAge(Date DOB) {
        return calcAgeAtDate(DOB, new GregorianCalendar().getTime());
    }

    /**
     * Calculates a localized human-readable age string for a patient based on their date of birth.
     * This method delegates to {@link #calcAgeAtDate(Date, Date, Locale)} using the current date
     * as the point in time for the age calculation.
     *
     * @param DOB    Date the patient's date of birth. If null, returns null.
     * @param dlocal Locale the locale used for formatting and localized output of the age string.
     *               If null, the JVM's default locale will be used.
     * @return String localized human-readable age string (e.g., "2 months", "4 years", "3 weeks"),
     *         or "Not born" if the current date is before the birth date, or null if DOB is null
     * @since 2026-04-28
     */
    public static String calcAge(Date DOB, Locale dlocal) {
        return calcAgeAtDate(DOB, new GregorianCalendar().getTime(), dlocal);
    }
    
    /**
     * This returns the Patients Age string at a point in time.  IE. How old the patient will be right now or how old will they be on march.31 of this year.
     *
     * @param DOB         Demographics Date of birth
     * @param pointInTime The date you would like to calculate there age at.
     * @return age string ( ie 2 months, 4 years .etc )
     */
    public static String calcAgeAtDate(Date DOB, Date pointInTime) {
        Locale dlocal = Locale.getDefault(); // this is the Locale of the JVM not necessarily the browser
        return calcAgeAtDate(DOB, pointInTime, dlocal);
    }

    /**
     * This returns the Patients Age string at a point in time.  IE. How old the patient will be right now or how old will they be on march.31 of this year.
     *
     * @param DOB         Demographics Date of birth
     * @param pointInTime The date you would like to calculate there age at.
     * @param dlocal      The Locale to use for i18n output.
     * @return age string ( ie 2 months, 4 years .etc )
     * @throws IllegalArgumentException if pointInTime is null
     */
    public static String calcAgeAtDate(Date DOB, Date pointInTime, Locale dlocal) {
        if (pointInTime == null) {
            throw new IllegalArgumentException("pointInTime must not be null");
        }
        if (DOB == null) return (null);
        Locale resolvedLocale = dlocal != null ? dlocal : Locale.getDefault();
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", resolvedLocale);

        ZoneId zone = ZoneId.systemDefault();
        LocalDate birth = Instant.ofEpochMilli(DOB.getTime()).atZone(zone).toLocalDate();
        LocalDate event = Instant.ofEpochMilli(pointInTime.getTime()).atZone(zone).toLocalDate();
        if (event.isBefore(birth)) {
            return bundle.getString("global.notBorn");
        }
        long days = ChronoUnit.DAYS.between(birth, event);
        if (days < 14) {
            return days + " " + bundle.getString("global.days");
        }
        if (days < 70) {
            return days / 7 + " " + bundle.getString("global.weeks");
        }
        long months = ChronoUnit.MONTHS.between(YearMonth.from(birth), YearMonth.from(event));
        if (birth.plusMonths(months).isAfter(event)) {
            months--;
        }
        return months < 24 ? months + " " + bundle.getString("global.months")
                : months / 12 + " " + bundle.getString("global.years");
    }

    /** Inclusive upper bound for a date-only filter, including short and long DST days. */
    public static Date endOfDay(Date date) {
        if (date == null) return null;
        ZoneId zone = ZoneId.systemDefault();
        LocalDate day = Instant.ofEpochMilli(date.getTime()).atZone(zone).toLocalDate();
        return Date.from(day.plusDays(1).atStartOfDay(zone).toInstant().minusMillis(1));
    }


    /**
     * Calculates age on the current date in the system time zone, incrementing on the birthday.
     * Components are parsed only as needed by the month/day comparison; this legacy method
     * does not validate that they form a real calendar date.
     *
     * @param year_of_birth birth year as a decimal integer
     * @param month_of_birth birth month as a decimal integer, normally 1 through 12
     * @param date_of_birth day of birth as a decimal integer, normally 1 through 31
     * @return completed years
     * @throws NumberFormatException if a component that is parsed is not an integer
     */
    public static int calcAge(String year_of_birth, String month_of_birth, String date_of_birth) {
        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        int curMonth = (now.get(Calendar.MONTH) + 1);
        int curDay = now.get(Calendar.DAY_OF_MONTH);
        int age = 0;

        if (curMonth > Integer.parseInt(month_of_birth)) {
            age = curYear - Integer.parseInt(year_of_birth);
        } else {
            // >= : a patient is a year older ON the birthday, not the day after it.
            if (curMonth == Integer.parseInt(month_of_birth) && curDay >= Integer.parseInt(date_of_birth)) {
                age = curYear - Integer.parseInt(year_of_birth);
            } else {
                age = curYear - Integer.parseInt(year_of_birth) - 1;
            }
        }
        return age;
    }

    private static String defaultPattern = "yyyy-MM-dd";
    //    private static String dateTimePattern = "yyyy-MM-dd HH:mm:ss"; timeStampPattern = "yyyyMMddHHmmss";
    private static Locale defaultLocale = Locale.CANADA;

    public static String getToday(String datePattern) {
        return CachedDateFormats.format(new Date(), datePattern);
    }

    /**
     * For Parsing Dates.
     *
     * @param dateStr     The date string to be parsed
     * @param datePattern The date pattern to use to parse the date string
     * @return Date object. If date was unable to be parsed the object will be null
     */
    public static Date getDateFromString(String dateStr, String datePattern) {
        try {
            return CachedDateFormats.parse(dateStr, datePattern);
        } catch (ParseException e) {
            //no point logging this..returns null
            return null;
        }
    }


    //This if probably not the most effiecent way to calcu

    /**
     * Gets the number of months between two date objects
     *
     * @param dStart Start Date
     * @param dEnd   End Date
     * @return the number of months
     */
    public static int getNumMonths(Date dStart, Date dEnd) {
        if (dStart == null || dEnd == null || dEnd.before(dStart)) return 0;

        ZoneId zone = ZoneId.systemDefault();
        ZonedDateTime start = Instant.ofEpochMilli(dStart.getTime()).atZone(zone);
        ZonedDateTime end = Instant.ofEpochMilli(dEnd.getTime()).atZone(zone);
        long months = ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(end));
        // Clamp a missing anniversary to month end only for that month. Retain the time for lab intervals.
        return Math.toIntExact(start.plusMonths(months).isAfter(end) ? months - 1 : months);
    }


    //This if probably not the most effiecent way to calcu

    /**
     * Gets the number of months between two date objects
     *
     * @param dStart Start Date
     * @param dEnd   End Date
     * @return the number of months
     */
    public static long getNumDays(Date dStart, Date dEnd) {
        if (dStart == null || dEnd == null) return (0);

        long msDifference = dEnd.getTime() - dStart.getTime();
        long daysDifference = msDifference / (1000 * 60 * 60 * 24);
        return daysDifference;
    }

    /**
     * Gets the number of years between two date objects
     *
     * @param dStart Start Date
     * @param dEnd   End Date
     * @return Number of year between
     */
    public static int getNumYears(Date dStart, Date dEnd) {
        if (dStart == null || dEnd == null) return (0);

        GregorianCalendar now = new GregorianCalendar();
        now.setTime(dEnd);
        int curYear = now.get(Calendar.YEAR);
        int curMonth = now.get(Calendar.MONTH) + 1;
        int curDay = now.get(Calendar.DAY_OF_MONTH);

        GregorianCalendar birthDate = new GregorianCalendar();
        birthDate.setTime(dStart);
        int birthYear = birthDate.get(Calendar.YEAR);
        int birthMonth = birthDate.get(Calendar.MONTH) + 1;
        int birthDay = birthDate.get(5);

        int ageInYears = curYear - birthYear;

        if (curMonth > birthMonth || curMonth == birthMonth && curDay >= birthDay) {
            ageInYears = curYear - birthYear;
        } else {
            ageInYears = curYear - birthYear - 1;
        }
        return ageInYears;
    }


    /**
     * Gets the number of months between two Calendar objects
     *
     * @param dStart start date
     * @param dEnd   end date
     * @return number of months between
     */
    public static int getNumMonths(Calendar dStart, Calendar dEnd) {
        return getNumMonths(dStart.getTime(), dEnd.getTime());
    }


    public static int calculateGestationAge(Date today, Date edd) {
        int i = 40;
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(edd);
        //Is Today before edd
        if (today.before(edd)) {

            while (today.before(calendar.getTime()) || today.equals(calendar.getTime())) {
                i--;
                calendar.add(Calendar.DAY_OF_YEAR, -7);
                if (i < 0) {
                    break;
                }
            }
            i++;
        } else if (today.after(edd)) {
            // Weeks past 40 weeks?
            while (today.after(calendar.getTime())) {
                i++;
                calendar.add(Calendar.DAY_OF_YEAR, 7);
            }
        }

        if (i < 0) {
            i = 0;
        }
        return i;
    }


    public static int nullSafeCompare(Date d1, Date d2) {
        if (d1 == null && d2 == null) return 0;
        if (d1 == null) return 1;
        if (d2 == null) return -1;

        if (d1.equals(d2)) return 0;
        if (d1.before(d2)) {
            return 1;
        } else {
            return -1;
        }

    }
}
