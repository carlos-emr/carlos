/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * Keeps the API and message keys of The DHTML Calendar (jscalendar) by Mihai Bazon
 * and its translators, which was published under the GNU Lesser General Public License.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
/**
 * jscalendar English language → Flatpickr shim.
 *
 * Maintains backward-compatible Calendar._DN, _MN, _TT, _FD properties
 * for any code that reads them directly, while setting the flatpickr locale
 * to English (flatpickr default — no separate locale file needed).
 *
 * @see https://github.com/carlos-emr/carlos/issues/1355
 * @since 2026-04-08
 */

Calendar._DN = ["Sunday","Monday","Tuesday","Wednesday","Thursday","Friday","Saturday","Sunday"];
Calendar._SDN = ["Sun","Mon","Tue","Wed","Thu","Fri","Sat","Sun"];
Calendar._FD = 0;
Calendar._MN = ["January","February","March","April","May","June","July","August","September","October","November","December"];
Calendar._SMN = ["Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec"];

Calendar._TT = {};
Calendar._TT["DEF_DATE_FORMAT"] = "%Y-%m-%d";
Calendar._TT["TT_DATE_FORMAT"] = "%a, %b %e";
Calendar._TT["WK"] = "wk";
Calendar._TT["TIME"] = "Time:";
Calendar._TT["CLOSE"] = "Close";
Calendar._TT["TODAY"] = "Today";
Calendar._TT["CHOOSE_DATE"] = "Choose a date";
Calendar._TT["INVALID_DATE"] = "This date cannot be read. Write it like {0}, or pick it from the calendar.";

/* English is the flatpickr default — no locale file to load */
Calendar._flatpickrLocale = null;
