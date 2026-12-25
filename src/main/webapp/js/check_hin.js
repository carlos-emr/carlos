/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * SPDX-FileCopyrightText: 2001-2002 Department of Family Medicine, McMaster University
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 *
 * Ted Leung extracted the HIN validation functions from the demographic JSPs in 2009.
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
 */
function mod10CheckCalDig(dig) {
    var ret = dig * 2 + "";
    if (ret.length == 2) ret = Number(ret.charAt(0)) + Number(ret.charAt(1));

    return ret;
}

function mod10Check(hinNum) {
    var typeInOK = false;
    var hChar = new Array();
    var sum = 0;
    for (i = 0; i < hinNum.length; i++) {
        hChar[i] = hinNum.charAt(i);
    }

    for (i = 0; i < hinNum.length; i = i + 2) {
        hChar[i] = mod10CheckCalDig(hChar[i]);
    }

    for (i = 0; i < hinNum.length - 1; i++) {
        sum = Number(sum) + Number(hChar[i]);
    }

    var calDigit = 10 - ("" + sum).charAt(("" + sum).length - 1);
    if (hChar[hinNum.length - 1] == (("" + calDigit).charAt(("" + calDigit).length - 1))) typeInOK = true;

    return typeInOK;
}

function checkTypeNum(typeIn) {
    var typeInOK = true;
    var i = 0;
    var length = typeIn.length;
    var ch;
    // walk through a string and find a number
    if (length >= 1) {
        while (i < length) {
            ch = typeIn.substring(i, i + 1);
            if (ch == "-") {
                i++;
                continue;
            }
            if ((ch < "0") || (ch > "9")) {
                typeInOK = false;
                break;
            }
            i++;
        }
    } else typeInOK = false;
    return typeInOK;
}

function isValidHin(hin, province) {
    if (province != "ON") return (true);
    if (hin.length == 0) return (true);

    if (hin.length != 10) return (false);
    if (!checkTypeNum(hin)) return (false);

    return (mod10Check(hin));
}

/**
 * Remove spaces and punctuation, keeping only letters and numbers.
 **/
function sanitizeInput(element) {
	if (element && element.value) {
		element.value = element.value.replace(/[^A-Za-z0-9]/g, '');
	}
}
