/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: externalized from
 * encounter/calculators/SimpleCalculator.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var x = 0;
    var y = 0;
    var z = 0;
    var clearflag = true;
    var lastop = "";
    var op = "";
    var dirty = false;
    var lastDigitEntered = "";

    function equationView() {
        return document.getElementById('blah');
    }

    function addEquationView(str) {
        var view = equationView();
        view.textContent = view.textContent + str;
    }

    function findLastInstanceAndSwitch(strFrom, strTo) {
        var whatsInside = String(equationView().textContent);
        var indy = whatsInside.lastIndexOf(strFrom);
        return whatsInside.substring(0, indy) + strTo;
    }

    function replaceEquationView(str) {
        equationView().textContent = str;
    }

    function clearEquationView() {
        equationView().textContent = "";
    }

    function addDigit(form, digit) {
        if (lastop !== "") {
            clearEquationView();
        }
        if (dirty) {
            clearEquationView();
        }
        if (clearflag) {
            form.display.value = "";
        }
        form.display.value += digit;
        addEquationView(digit);
        lastop = "";
        clearflag = false;
        lastDigitEntered = digit;
    }

    function clear(form) {
        x = 0;
        y = 0;
        op = "";
        form.display.value = "0";
        lastop = "";
        clearflag = true;
        clearEquationView();
    }

    function clearEntry(form) {
        if (lastop !== "") {
            clearEquationView();
        } else {
            equationView().textContent = findLastInstanceAndSwitch(lastDigitEntered, "");
        }
        form.display.value = "0";
        lastop = "";
        clearflag = true;
    }

    function memory(form, func) {
        if (func === "+") {
            z += parseFloat(form.display.value);
            dirty = true;
        }
        if (func === "-") {
            z -= parseFloat(form.display.value);
            dirty = true;
        }
        if (func === "S") {
            z = parseFloat(form.display.value);
            dirty = true;
        }
        if (func === "C") {
            z = 0;
        }
        if (func === "R") {
            if (op === "") {
                replaceEquationView(z);
            } else {
                addEquationView(z);
            }
            lastDigitEntered = z;
            form.display.value = z;
        }
        lastop = "";
        clearflag = true;
    }

    function applyOp(form, func) {
        if (op !== "") {
            equals(form);
        }
        addEquationView(func);

        x = parseFloat(form.display.value);

        if (func === "+") {
            op = "+";
        }
        if (func === "-") {
            op = "-";
        }
        if (func === "*") {
            op = "*";
        }
        if (func === "/") {
            op = "/";
        }
        if (func === "^") {
            op = "^";
        }
        lastop = "";
        clearflag = true;
        dirty = false;
    }

    function reverseSign(form) {
        var strFrom = form.display.value;
        form.display.value = -parseFloat(form.display.value);
        var strTo = form.display.value;
        equationView().textContent = findLastInstanceAndSwitch(strFrom, strTo);
        lastop = "";
        clearflag = true;
        dirty = true;
    }

    function equals(form) {
        addEquationView(" = ");

        if (lastop === "") {
            y = parseFloat(form.display.value);
        } else {
            x = parseFloat(form.display.value);
            op = lastop;
        }

        if (op === "+") {
            form.display.value = x + y;
        }
        if (op === "-") {
            form.display.value = x - y;
        }
        if (op === "*") {
            form.display.value = x * y;
        }
        if (op === "/") {
            form.display.value = x / y;
        }
        if (op === "^") {
            form.display.value = Math.pow(x, y);
        }
        addEquationView(form.display.value);

        lastop = op;
        op = "";
        clearflag = true;
    }

    carlosPage.on('click', {
        'encounter.simpleCalculator.memory': function (control) {
            memory(control.form, control.dataset.op);
        },
        'encounter.simpleCalculator.reverseSign': function (control) {
            reverseSign(control.form);
        },
        'encounter.simpleCalculator.digit': function (control) {
            addDigit(control.form, control.dataset.digit);
        },
        'encounter.simpleCalculator.op': function (control) {
            applyOp(control.form, control.dataset.op);
        },
        'encounter.simpleCalculator.clear': function (control) {
            clear(control.form);
        },
        'encounter.simpleCalculator.clearEntry': function (control) {
            clearEntry(control.form);
        },
        'encounter.simpleCalculator.equals': function (control) {
            equals(control.form);
        }
    });
}());
