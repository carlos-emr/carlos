/*
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved. *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version. *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details. * * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA. *
 *
 * <OSCAR TEAM>
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 */

/**
 * Returns true if the given URL must always open in a popup window, regardless of the
 * "Open Encounters in Tab" provider preference.
 *
 * <p>Certain helper pages require access to {@code window.opener} (to read context or
 * post updates back to the calling page) and cannot function correctly as standalone
 * browser tabs. These pages are:
 * <ul>
 *   <li>{@code addappointment} — appointment booking; needs schedule page context</li>
 *   <li>{@code editappointment} — appointment editing; needs schedule page context</li>
 *   <li>{@code appointmentsearch} — appointment search popup; uses {@code window.opener} to refresh the caller before closing</li>
 *   <li>{@code Scratch} — system clipboard; benefits from opener context for copy/paste</li>
 *   <li>{@code CalendarPopup.jsp} / {@code CalendarPopup} — date picker; must update {@code window.opener} with selected date</li>
 *   <li>{@code ViewAddTickler} / {@code ForwardDemographicTickler} — tickler add flows refresh the caller and close themselves after save</li>
 *   <li>{@code ViewProviderPreference} — Preferences; Save All reloads the schedule through {@code window.opener} so start/end
 *       hour, slot length and group changes show at once (issue #4891)</li>
 * </ul>
 *
 * @param {string} url - URL to test
 * @returns {boolean} true if the URL must always open as a popup window
 */
window.forceWindowPaths = window.forceWindowPaths || [
    'addappointment',
    'editappointment',
    'appointmentsearch',
    'Scratch',
    'CalendarPopup.jsp',
    'CalendarPopup',
    'ViewAddTickler',
    'ForwardDemographicTickler',
    'ViewProviderPreference'
];

function isForceWindowUrl(url) {
    if (!url) return false;
    const normalizedUrl = String(url).split('#')[0].split('?')[0];
    return window.forceWindowPaths.some(function(path) {
        const index = normalizedUrl.lastIndexOf(path);
        return index !== -1 && index === (normalizedUrl.length - path.length);
    });
}

/**
 * Opens a URL in a named popup window or delegates to popupTab() if tab mode is active.
 * URLs in the force-window list (see {@link isForceWindowUrl}) always open as popup
 * windows regardless of the tab preference.
 * @param {number} height - Popup window height in pixels
 * @param {number} width - Popup window width in pixels
 * @param {string} url - URL to open
 * @param {string} windowName - Named window target; reused across calls with the same name
 * @returns {Window|null} The opened Window object, or null if tab mode is active
 */
function popup(height, width, url, windowName) {
    if (typeof openEncounterInTab !== 'undefined' && openEncounterInTab && !isForceWindowUrl(url)) {
        return popupTab(url);
    }
    return popup2(height, width, 0, 0, url, windowName);
}

/**
 * Opens a URL in a new browser tab with opener isolation.
 *
 * <p>Opens the tab without windowFeatures (so the browser returns a real Window reference),
 * then immediately severs the opener relationship by setting {@code win.opener = null}.
 * This achieves the same tabnabbing protection as passing {@code noopener} in windowFeatures,
 * without the side-effect of {@code window.open()} returning {@code null}.
 *
 * <p><strong>Why not pass {@code noopener} as a window feature?</strong> Per the HTML spec,
 * passing {@code noopener} or {@code noreferrer} in the third argument to {@code window.open()}
 * causes all modern browsers to return {@code null}, making it impossible to detect
 * whether the browser's popup blocker prevented the tab from opening, or to call {@code focus()}.
 * See: https://html.spec.whatwg.org/multipage/nav-history-apis.html (window.open, noopener token)
 *
 * @param {string} url - URL to open in a new tab
 * @returns {Window|null} The opened Window object, or null if the browser blocked the tab
 */
function popupTab(url) {
    const win = window.open(url, '_blank');
    if (win) {
        // Manually sever the opener relationship to prevent reverse-tabnabbing.
        // All URLs opened via this helper are same-origin CARLOS pages, so the
        // brief window between open() and this assignment is not exploitable.
        win.opener = null;
        win.focus();
    } else {
        alert('Your browser blocked the new tab. Please allow popups for this site, or disable "Open in Tabs" in your preferences.');
    }
    return win;
}

/**
 * Opens a URL in a full-viewport popup window sized to the current window, or
 * delegates to popupTab() when the provider preference "Open Encounters in Tab" is enabled.
 * URLs in the force-window list (see {@link isForceWindowUrl}) always open as popup
 * windows regardless of the tab preference.
 *
 * @param {string} url - URL to open
 * @param {string} windowName - Named window target; reused across calls with the same name
 * @returns {Window|null} The opened Window object, or null if tab mode is active
 */
function newWindow(url, windowName) {
    if (typeof openEncounterInTab !== 'undefined' && openEncounterInTab && !isForceWindowUrl(url)) {
        return popupTab(url);
    }
    //this way the w&d works with older browsers as well
    let w = document.getElementsByTagName('body')[0].clientWidth;//window.innerWidth;
    let h = document.getElementsByTagName('body')[0].clientHeight;//window.innerHeight;
    w = Math.max(w, window.innerWidth);
    h = Math.max(h, window.innerHeight);

    return popup2(h, w, 0, 0, url, windowName);
}


function popup2(height, width, top, left, url, windowName) {
   // Check if the document is inside an iframe or not
   // In the new inbox, we are showing previews in an iframe, so this check is necessary
   let context = window;

   // If the function is being called from within an iframe, try to access the parent window
   if (window.self !== window.top) {
         try {
            // If cross-origin access is allowed, use the parent context for the popup
            if (window.parent && window.parent !== window) {
               context = window.parent;
            }
         } catch (e) {
            // If cross-origin access is restricted, fallback to the current window
            console.warn("Unable to access parent frame due to cross-origin restrictions.");
         }
    }

   // Ensure the 'winRefs' object is initialized in the correct context (parent or current window)
   if (typeof context.popup2 === 'undefined') {
      context.popup2 = { winRefs: {} };
   } else if (typeof context.popup2.winRefs === 'undefined') {
      context.popup2.winRefs = {};
   }

   // Reference the 'winRefs' array from the proper context (parent or current window)
   const winRefs = context.popup2.winRefs;

   // Check if the popup window already exists or if it has been closed
   if (typeof winRefs[windowName] === 'undefined' || winRefs[windowName].closed) {
      // If the window does not exist or is closed, open a new popup with the specified properties
      const windowprops = "height="+height+",width="+width+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=" + top + ",left=" + left;
      winRefs[windowName] = window.open(url, windowName, windowprops);
   } else {
      // If the popup already exists, reuse it by updating its URL and size
      winRefs[windowName].location.href = url;
      winRefs[windowName].resizeTo(width, height);
      winRefs[windowName].focus();
    }

   return winRefs[windowName];
}

function confirmNGo(url, message) {
    if (confirm(message)) {
        location.href = url;
    }
    return false;
}


function showHideItem(id) {
    if (document.getElementById(id).style.display == 'none')
        showItem(id);
    else
        hideItem(id);
}

function showItem(id) {
    document.getElementById(id).style.display = '';
}

function hideItem(id) {
    document.getElementById(id).style.display = 'none';
}

/*
oElm - Mandatory. This is element in whose children you will look for the attribute.
strTagName - Mandatory. This is the name of the HTML elements you want to look in. Use wildcard (*) if you want to look in all elements.
strAttributeName - Mandatory. The name of the attribute you’re looking for.
strAttributeValue - Optional. If you want the attribute you’re looking for to have a certain value as well. (don't specify it if you don't know it)
*/
document.getElementsByAttribute = function (oElm, strTagName, strAttributeName, strAttributeValue) {
    var arrElements = (strTagName == "*" && oElm.all) ? oElm.all : oElm.getElementsByTagName(strTagName);
    var arrReturnElements = new Array();
    var oAttributeValue = (typeof strAttributeValue != "undefined") ? new RegExp("(^|\\s)" + strAttributeValue + "(\\s|$)") : null;
    var oCurrent;
    var oAttribute;
    for (var i = 0; i < arrElements.length; i++) {
        oCurrent = arrElements[i];
        oAttribute = oCurrent.getAttribute && oCurrent.getAttribute(strAttributeName);
        if (typeof oAttribute == "string" && oAttribute.length > 0) {
            if (typeof strAttributeValue == "undefined" || (oAttributeValue && oAttributeValue.test(oAttribute))) {
                arrReturnElements.push(oCurrent);
            }
        }
    }
    return arrReturnElements;
}

function validDate(id) {
    //checks if the <input type="text"> has a valid date format yyyy/mm/dd
    var completeRawDate = document.getElementById(id).value;
    return validDateText(completeRawDate);
}

function validDateText(completeRawDate) {
//Just another method that validates date in a string, useful if you want to make your own
//date checking script.
    var delimiter = '/';
    if (completeRawDate.indexOf('/') == -1)
        delimiter = '-';
    var dateArray = completeRawDate.split(delimiter);
    if (dateArray.length != 3) return false;
    year = (dateArray[0] - 0);
    month = (dateArray[1] - 1);
    day = (dateArray[2] - 0);
    dateObject = new Date(year, month, day);
    return ((day == dateObject.getDate()) && (month == dateObject.getMonth()) && (year == dateObject.getFullYear()));
}

function validDateFieldsByClass(className, parentEle) {
//Checks if the dates are valid, identifies date fields by class name; datefield preferrably type="text"
// parentEle is any object that encloses the fields, usually the form element
    var datefields = document.getElementsByClassName(className, parentEle)
    for (var i = 0; i < datefields.length; i++) {
        if (!validDateText(datefields[i].value)) {
            datefields[i].focus();
            return false;
        }
    }
    return true;
}

//returns mouse coordinates
function getMouseCoords(e) {
    var array = new Array(2);
    var posx = 0;
    var posy = 0;
    if (!e) var e = window.event;
    if (e.pageX || e.pageY) {
        posx = e.pageX;
        posy = e.pageY;
    } else if (e.clientX || e.clientY) {
        posx = e.clientX + document.body.scrollLeft
            + document.documentElement.scrollLeft;
        posy = e.clientY + document.body.scrollTop
            + document.documentElement.scrollTop;
    }
    array[0] = posx;
    array[1] = posy;
    return array;
}

//example  <input type="checkbox" onclick="checkAll(this, 'parentEle', 'checkclass')">
function checkAll(master, parentEle, className) {
    var val = master.checked;
    var chkList = document.getElementsByClassName(className, parentEle);
    for (i = 0; i < chkList.length; i++) {
        chkList[i].checked = val;
    }
}

//Calls firebugs console log if it's available.  A safer way to use the console because if firebug is not enabled the javascript will error on the console.log line.
function oscarLog(str) {
    if (window.console) {
        console.log(str);
    }

}


//Can be use the enter key in a text box and call javascript function
//example:  <input type="text" onkeypress="return grabEnter(event, ReferralScriptAttach1)"/>
var GRAB_ENTER_ALLOWLIST = {
    'ReferralScriptAttach1': true,
    'ReferralScriptAttach2': true,
    'OtherScriptAttach': true
};
function grabEnter(event, callb) {
    if ((window.event && window.event.keyCode == 13) || (event && event.which == 13)) {
        if (typeof callb === 'function') {
            callb();
        } else if (typeof callb === 'string') {
            var fnName = callb.replace(/\s*\(\s*\)\s*;?\s*$/, '');
            if (Object.prototype.hasOwnProperty.call(GRAB_ENTER_ALLOWLIST, fnName)
                    && typeof window[fnName] === 'function') {
                window[fnName]();
            }
        }
        return false;
    }
}


//Checks to see if a String is numeric integer ie. No decimal aloud
function isNumericInt(sText) {
    var validNumChars = "0123456789";
    var isNumber = true;
    var chara;
    for (i = 0; i < sText.length && isNumber == true; i++) {
        chara = sText.charAt(i);
        if (validNumChars.indexOf(chara) == -1) {
            isNumber = false;
        }
    }
    return isNumber;
}

//Checks to see if a String is numeric
function isNumeric(sText) {
    var validNumChars = "0123456789.";
    var isNumber = true;
    var chara;
    for (i = 0; i < sText.length && isNumber == true; i++) {
        chara = sText.charAt(i);
        if (validNumChars.indexOf(chara) == -1) {
            isNumber = false;
        }
    }
    return isNumber;
}

//remove leading and trailing white space
function trim(str) {
    str = str.replace(/^\s+/g, "");
    str = str.replace(/\s+$/g, "");//trim str
    return str;
}
