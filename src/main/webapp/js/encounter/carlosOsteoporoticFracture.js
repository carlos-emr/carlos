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
 * encounter/calculators/OsteoporoticFracture.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    var osteFactorMale = new Array();
    osteFactorMale[1] = new Array();
    osteFactorMale[2] = new Array();
    osteFactorMale[3] = new Array();
    osteFactorMale[4] = new Array();
    osteFactorMale[5] = new Array();
    osteFactorMale[6] = new Array();
    osteFactorMale[7] = new Array();
    osteFactorMale[8] = new Array();

    var osteFactorFemale = new Array();
    osteFactorFemale[1] = new Array();
    osteFactorFemale[2] = new Array();
    osteFactorFemale[3] = new Array();
    osteFactorFemale[4] = new Array();
    osteFactorFemale[5] = new Array();
    osteFactorFemale[6] = new Array();
    osteFactorFemale[7] = new Array();
    osteFactorFemale[8] = new Array();

    // MALE AGE
    // 50
    osteFactorMale[1][0] = 3.3; // over all
    osteFactorMale[1][1] = 1.8; // 1
    osteFactorMale[1][2] = 2.7; // 0
    osteFactorMale[1][3] = 4.2; // -1
    osteFactorMale[1][4] = 6.3; // -2
    osteFactorMale[1][5] = 9.2; // < -2

    // 55
    osteFactorMale[2][0] = 3.9; // over all
    osteFactorMale[2][1] = 1.9; // 1
    osteFactorMale[2][2] = "3.0"; // 0
    osteFactorMale[2][3] = 4.6; // -1
    osteFactorMale[2][4] = "7.0"; // -2
    osteFactorMale[2][5] = 10.4; // < -2

    // 60
    osteFactorMale[3][0] = 4.9; // over all
    osteFactorMale[3][1] = 2.5; // 1
    osteFactorMale[3][2] = 3.6; // 0
    osteFactorMale[3][3] = 5.4; // -1
    osteFactorMale[3][4] = 7.9; // -2
    osteFactorMale[3][5] = 11.6; // < -2

    // 65
    osteFactorMale[4][0] = 5.9; // over all
    osteFactorMale[4][1] = "3.0"; // 1
    osteFactorMale[4][2] = 4.3; // 0
    osteFactorMale[4][3] = 6.2; // -1
    osteFactorMale[4][4] = 8.8; // -2
    osteFactorMale[4][5] = "13.0"; // < -2

    // 70
    osteFactorMale[5][0] = 7.6; // over all
    osteFactorMale[5][1] = 3.4; // 1
    osteFactorMale[5][2] = 5.1; // 0
    osteFactorMale[5][3] = 7.4; // -1
    osteFactorMale[5][4] = 10.9; // -2
    osteFactorMale[5][5] = 16.2; // < -2

    // 75
    osteFactorMale[6][0] = 10.4; // over all
    osteFactorMale[6][1] = 4.1; // 1
    osteFactorMale[6][2] = 6.3; // 0
    osteFactorMale[6][3] = 9.6; // -1
    osteFactorMale[6][4] = 14.4; // -2
    osteFactorMale[6][5] = 21.5; // < -2

    // 80
    osteFactorMale[7][0] = 13.1; // over all
    osteFactorMale[7][1] = 5.3; // 1
    osteFactorMale[7][2] = 7.7; // 0
    osteFactorMale[7][3] = 11.1; // -1
    osteFactorMale[7][4] = 15.8; // -2
    osteFactorMale[7][5] = 23.2; // < -2

    // 85
    osteFactorMale[8][0] = 13.1; // over all
    osteFactorMale[8][1] = 5.3; // 1
    osteFactorMale[8][2] = 7.5; // 0
    osteFactorMale[8][3] = 10.4; // -1
    osteFactorMale[8][4] = 14.3; // -2
    osteFactorMale[8][5] = 21.4; // < -2

    // FEMALE AGE
    // 50
    osteFactorFemale[1][0] = "6.0"; // over all
    osteFactorFemale[1][1] = 2.4; // 1
    osteFactorFemale[1][2] = 3.8; // 0
    osteFactorFemale[1][3] = 5.9; // -1
    osteFactorFemale[1][4] = 9.2; // -2
    osteFactorFemale[1][5] = 13.9; // < -2

    // 55
    osteFactorFemale[2][0] = 7.8; // over all
    osteFactorFemale[2][1] = 2.6; // 1
    osteFactorFemale[2][2] = 4.1; // 0
    osteFactorFemale[2][3] = 6.7; // -1
    osteFactorFemale[2][4] = 10.7; // -2
    osteFactorFemale[2][5] = 16.8; // < -2

    // 60
    osteFactorFemale[3][0] = 10.6; // over all
    osteFactorFemale[3][1] = 3.2; // 1
    osteFactorFemale[3][2] = 5.1; // 0
    osteFactorFemale[3][3] = 8.2; // -1
    osteFactorFemale[3][4] = "13.0"; // -2
    osteFactorFemale[3][5] = 20.5; // < -2

    // 65
    osteFactorFemale[4][0] = 14.3; // over all
    osteFactorFemale[4][1] = "4.0"; // 1
    osteFactorFemale[4][2] = 6.3; // 0
    osteFactorFemale[4][3] = "10.0"; // -1
    osteFactorFemale[4][4] = 15.6; // -2
    osteFactorFemale[4][5] = 24.9; // < -2

    // 70
    osteFactorFemale[5][0] = 18.9; // over all
    osteFactorFemale[5][1] = 4.3; // 1
    osteFactorFemale[5][2] = 7.1; // 0
    osteFactorFemale[5][3] = 11.5; // -1
    osteFactorFemale[5][4] = 18.3; // -2
    osteFactorFemale[5][5] = 29.8; // < -2

    // 75
    osteFactorFemale[6][0] = 22.9; // over all
    osteFactorFemale[6][1] = 4.2; // 1
    osteFactorFemale[6][2] = "7.0"; // 0
    osteFactorFemale[6][3] = 11.8; // -1
    osteFactorFemale[6][4] = 19.4; // -2
    osteFactorFemale[6][5] = 32.6; // < -2

    // 80
    osteFactorFemale[7][0] = 26.5; // over all
    osteFactorFemale[7][1] = 4.6; // 1
    osteFactorFemale[7][2] = 7.7; // 0
    osteFactorFemale[7][3] = 12.7; // -1
    osteFactorFemale[7][4] = 20.5; // -2
    osteFactorFemale[7][5] = 34.4; // < -2

    // 85
    osteFactorFemale[8][0] = "27.0"; // over all
    osteFactorFemale[8][1] = 4.5; // 1
    osteFactorFemale[8][2] = 7.4; // 0
    osteFactorFemale[8][3] = "12.0"; // -1
    osteFactorFemale[8][4] = 19.1; // -2
    osteFactorFemale[8][5] = 33.1; // < -2

    // The ages this page's table answers for: its first row is 50, and 120 is
    // the plausible ceiling. Anything else is refused by calculate() below.
    var AGE_MIN = 50;
    var AGE_MAX = 120;

    function messages() {
        var root = document.querySelector('[data-start="encounter.osteoporoticFracture"]');
        return root ? root.dataset : {};
    }

    function calculate() {
        resetAverageChart();
        var msg = messages();
        var ageGroup = 0;
        var retval = "";
        var total = "";
        // Issue #3665, findings 8 and 9: the age box is free text. Read as a
        // string, "" coerced to 0 and chose the youngest band, and a typo
        // compared false at every rung and fell through to the OLDEST band --
        // both printed a confident probability. Refuse instead of computing.
        var age = CarlosCalculatorAge.parseAge(document.calCorArDi.age.value, AGE_MIN, AGE_MAX);
        if (age === null) {
            document.second.prediction.value = msg.msgInvalidAge || "";
            document.calCorArDi.age.focus();
            return;
        }
        if (age <= 54) {
            ageGroup = 1;
        } else if (age <= 59) {
            ageGroup = 2;
        } else if (age <= 64) {
            ageGroup = 3;
        } else if (age <= 69) {
            ageGroup = 4;
        } else if (age <= 74) {
            ageGroup = 5;
        } else if (age <= 79) {
            ageGroup = 6;
        } else if (age <= 84) {
            ageGroup = 7;
        } else {
            ageGroup = 8;
        }

        if (document.calCorArDi.sex[0].checked) {
            retval = osteFactorFemale[ageGroup][document.calCorArDi.tScore.value];
            total = osteFactorFemale[ageGroup][0];
        } else {
            retval = osteFactorMale[ageGroup][document.calCorArDi.tScore.value];
            total = osteFactorMale[ageGroup][0];
        }

        for (var col = 0; col < 7; col++) {
            document.getElementById("cell[" + ageGroup + "][" + col + "]").style.background = "#ccccff";
        }
        document.getElementById("cell[" + ageGroup + "][" + document.calCorArDi.tScore.value + "]").style.color = "#ff0000";

        document.second.prediction.value =
            "*****************************************\n"
            + "*" + (msg.msgAverage || "") + "      \n"
            + "*" + (msg.msgFracture || "") + "                  \n"
            + "*****************************************\n"
            + "* " + (msg.msgTenYearProb || "") + ":         " + retval + " %  \n"
            + "* " + (msg.msgOverall || "") + ": " + total + " %  \n"
            + "*****************************************\n";
    }

    function resetAverageChart() {
        for (var j = 1; j < 9; j++) {
            for (var i = 0; i < 7; i++) {
                var cell = document.getElementById("cell[" + j + "][" + i + "]");
                cell.style.background = "#ffffff";
                cell.style.color = "#000000";
            }
        }
    }

    function switchData() {
        for (var j = 1; j < 9; j++) {
            for (var i = 0; i < 6; i++) {
                if (document.calCorArDi.sex[0].checked) {
                    document.getElementById("cell[" + j + "][" + i + "]").textContent = osteFactorFemale[j][i];
                } else {
                    document.getElementById("cell[" + j + "][" + i + "]").textContent = osteFactorMale[j][i];
                }
            }
        }
    }

    var pastewin;

    function write2Parent() {
        var text = document.second.prediction.value;
        if (window.opener != null) {
            pastewin = window.opener;
        } else if (pastewin == null && window.pastewin != null) {
            pastewin = window.pastewin;
        }

        if (pastewin.document.forms["caseManagementEntryForm"] == undefined) {
            pastewin.document.encForm.enTextarea.value = pastewin.document.encForm.enTextarea.value + "\n\n" + text;
            // setTimeout allows the browser to realize that the text field has been updated.
            pastewin.setTimeout(function () {
                pastewin.document.encForm.enTextarea.scrollTop = pastewin.document.encForm.enTextarea.scrollHeight;
            }, 0);
            pastewin.document.encForm.enTextarea.focus();
        } else {
            return pastewin.pasteToEncounterNote(text, null, function () { window.close(); }, window);
        }

        window.close();
    }

    function setValues() {
        var params = new URLSearchParams(window.location.search);
        var theSex = params.get('sex');
        var theAge = params.get('age');
        if (theSex !== null) {
            if (theSex === 'M') {
                document.calCorArDi.sex[1].checked = true;
            } else if (theSex === 'F') {
                document.calCorArDi.sex[0].checked = true;
            }
        }
        if (theAge !== null) {
            document.calCorArDi.age.value = theAge;
        }
        switchData();
        window.focus();
    }

    carlosPage.start('encounter.osteoporoticFracture', setValues);
    carlosPage.on('click', {
        'encounter.osteoporoticFracture.switchData': switchData,
        'encounter.osteoporoticFracture.calculate': calculate,
        'encounter.osteoporoticFracture.paste': write2Parent
    });
}());
