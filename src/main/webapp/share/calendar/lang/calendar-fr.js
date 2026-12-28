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
 * jscalendar French language → Flatpickr shim.
 *
 * @see https://github.com/carlos-emr/carlos/issues/1355
 * @since 2026-04-08
 */

Calendar._DN = ["Dimanche","Lundi","Mardi","Mercredi","Jeudi","Vendredi","Samedi","Dimanche"];
Calendar._SDN = ["Dim","Lun","Mar","Mer","Jeu","Ven","Sam","Dim"];
Calendar._FD = 1;
Calendar._MN = ["Janvier","Février","Mars","Avril","Mai","Juin","Juillet","Août","Septembre","Octobre","Novembre","Décembre"];
Calendar._SMN = ["janv.","févr.","mars","avr.","mai","juin","juil.","août","sept.","oct.","nov.","déc."];

Calendar._TT = {};
Calendar._TT["DEF_DATE_FORMAT"] = "%d.%m.%Y";
Calendar._TT["TT_DATE_FORMAT"] = "%A, %e %B";
Calendar._TT["WK"] = "sem.";
Calendar._TT["TIME"] = "Heure:";
Calendar._TT["CLOSE"] = "Fermer";
Calendar._TT["TODAY"] = "Aujourd'hui";
Calendar._TT["CHOOSE_DATE"] = "Choisir une date";
Calendar._TT["INVALID_DATE"] = "Cette date est illisible. Écrivez-la comme {0} ou choisissez-la dans le calendrier.";

Calendar._flatpickrLocale = "fr";

/* Defer flatpickr French locale loading until flatpickr is ready.
 * Always use _pendingLocaleUrl so that _ensureFlatpickr / _flushPending
 * load the locale before any Calendar.setup() calls execute, even when
 * flatpickr is already cached. */
(function () {
    var scripts = document.getElementsByTagName("script");
    for (var i = 0; i < scripts.length; i++) {
        var src = scripts[i].src || "";
        var idx = src.indexOf("share/calendar/");
        if (idx !== -1) {
            Calendar._pendingLocaleUrl = src.substring(0, idx) + "library/flatpickr/l10n/fr.js";
            return;
        }
    }
})();
