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
 * jscalendar Portuguese language → Flatpickr shim.
 *
 * @see https://github.com/carlos-emr/carlos/issues/1355
 * @since 2026-04-08
 */

Calendar._DN = ["Domingo","Segunda","Terça","Quarta","Quinta","Sexta","Sábado","Domingo"];
Calendar._SDN = ["Dom","Seg","Ter","Qua","Qui","Sex","Sáb","Dom"];
Calendar._FD = 1;
Calendar._MN = ["Janeiro","Fevereiro","Março","Abril","Maio","Junho","Julho","Agosto","Setembro","Outubro","Novembro","Dezembro"];
Calendar._SMN = ["Jan","Fev","Mar","Abr","Mai","Jun","Jul","Ago","Set","Out","Nov","Dez"];

Calendar._TT = {};
Calendar._TT["DEF_DATE_FORMAT"] = "%d/%m/%Y";
Calendar._TT["TT_DATE_FORMAT"] = "%a, %b %e";
Calendar._TT["WK"] = "sem.";
Calendar._TT["TIME"] = "Hora:";
Calendar._TT["CLOSE"] = "Fechar";
Calendar._TT["TODAY"] = "Hoje";
Calendar._TT["CHOOSE_DATE"] = "Escolher uma data";
Calendar._TT["INVALID_DATE"] = "Não é possível ler esta data. Digite-a como {0} ou escolha-a no calendário.";

Calendar._flatpickrLocale = "pt";

/* Defer flatpickr Portuguese locale loading until flatpickr is ready.
 * Always use _pendingLocaleUrl so that _ensureFlatpickr / _flushPending
 * load the locale before any Calendar.setup() calls execute, even when
 * flatpickr is already cached. */
(function () {
    var scripts = document.getElementsByTagName("script");
    for (var i = 0; i < scripts.length; i++) {
        var src = scripts[i].src || "";
        var idx = src.indexOf("share/calendar/");
        if (idx !== -1) {
            Calendar._pendingLocaleUrl = src.substring(0, idx) + "library/flatpickr/l10n/pt.js";
            return;
        }
    }
})();
