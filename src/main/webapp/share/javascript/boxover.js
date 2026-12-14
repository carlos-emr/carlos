/* --- BoxOver ---
/* --- v 2.1 17th June 2006
By Oliver Bryant with help of Matthew Tagg
http://boxover.swazz.org */

window.addEventListener('load', init, false);
document.addEventListener('mousemove', moveMouse, false);
document.addEventListener('click', checkMove, false);

var oDv = document.createElement("div");
var dvHdr = document.createElement("div");
var dvBdy = document.createElement("div");
var windowlock, boxMove, fixposx, fixposy, lockX, lockY, fixx, fixy, ox, oy, boxLeft, boxRight, boxTop, boxBottom, evt,
    mouseX, mouseY, boxOpen, totalScrollTop, totalScrollLeft;
boxOpen = false;
ox = 10;
oy = 10;
lockX = 0;
lockY = 0;

function init() {
    oDv.appendChild(dvHdr);
    oDv.appendChild(dvBdy);
    oDv.style.position = "absolute";
    oDv.style.zIndex = "999";
    oDv.style.visibility = 'hidden';
    document.body.appendChild(oDv);
}

function defHdrStyle() {
    dvHdr.style.fontWeight = 'bold';
    dvHdr.style.width = '150px';
    dvHdr.style.fontFamily = 'arial';
    dvHdr.style.border = 'thin solid grey';
    dvHdr.style.padding = '3px';
    dvHdr.style.fontSize = '12px';
    dvHdr.style.color = '#000';
    dvHdr.style.background = '#1975D1';
}

function defBdyStyle() {
    dvBdy.style.borderTop = '0px';
    dvBdy.style.border = 'thin solid grey';
    dvBdy.style.width = '150px';
    dvBdy.style.fontFamily = 'arial';
    dvBdy.style.fontSize = '14px';
    dvBdy.style.padding = '3px';
    dvBdy.style.color = '#1B4966';
    dvBdy.style.background = '#FFFFFF';
}

function scanBO(curNode) {
    var spec = curNode.getAttribute && curNode.getAttribute('data-boxover');
    if (spec && spec.includes('header=[') && spec.includes('body=[')) {
        curNode.boHDR = getParam('header', spec);
        curNode.boBDY = getParam('body', spec);
        curNode.boCSSBDY = getParam('cssbody', spec);
        curNode.boCSSHDR = getParam('cssheader', spec);
        curNode.IEbugfix = (getParam('hideselects', spec) == 'on') ? true : false;
        curNode.fixX = parseInt(getParam('fixedrelx', spec));
        curNode.fixY = parseInt(getParam('fixedrely', spec));
        curNode.absX = parseInt(getParam('fixedabsx', spec));
        curNode.absY = parseInt(getParam('fixedabsy', spec));
        curNode.offY = (getParam('offsety', spec) != '') ? parseInt(getParam('offsety', spec)) : 10;
        curNode.offX = (getParam('offsetx', spec) != '') ? parseInt(getParam('offsetx', spec)) : 10;
        curNode.fade = (getParam('fade', spec) == 'on') ? true : false;
        var speed = Number(getParam('fadespeed', spec));
        curNode.fadespeed = Number.isFinite(speed) && speed > 0 && speed <= 1 ? Math.max(0.01, speed) : 0.04;
        var delay = Number(getParam('delay', spec));
        curNode.delay = Number.isFinite(delay) ? Math.min(10000, Math.max(0, delay)) : 0;
        if (getParam('requireclick', spec) == 'on') {
            curNode.requireclick = true;
            curNode.addEventListener('click', showHideBox, false);
            curNode.addEventListener('mouseover', hideBox, false);
        } else {// Note : if requireclick is on the stop clicks are ignored
            if (getParam('doubleclickstop', spec) != 'off') {
                curNode.addEventListener('dblclick', pauseBox, false);
            }
            if (getParam('singleclickstop', spec) == 'on') {
                curNode.addEventListener('click', pauseBox, false);
            }
        }
        curNode.windowLock = getParam('windowlock', spec).toLowerCase() == 'off' ? false : true;
        curNode.hasbox = 1;
    } else
        curNode.hasbox = 2;
}


function getParam(param, list) {
    var reg = new RegExp('([^a-zA-Z]' + param + '|^' + param + ')\\s*=\\s*\\[\\s*(((\\[\\[)|(\\]\\])|([^\\]\\[]))*)\\s*\\]');
    var res = reg.exec(list);
    var returnvar;
    if (res)
        return res[2].replaceAll('[[', '[').replaceAll(']]', ']');
    else
        return '';
}

function Left(elem) {
    var x = 0;
    if (elem.calcLeft)
        return elem.calcLeft;
    var oElem = elem;
    while (elem) {
        if ((elem.currentStyle) && (!isNaN(parseInt(elem.currentStyle.borderLeftWidth))) && (x != 0))
            x += parseInt(elem.currentStyle.borderLeftWidth);
        x += elem.offsetLeft;
        elem = elem.offsetParent;
    }
    oElem.calcLeft = x;
    return x;
}

function Top(elem) {
    var x = 0;
    if (elem.calcTop)
        return elem.calcTop;
    var oElem = elem;
    while (elem) {
        if ((elem.currentStyle) && (!isNaN(parseInt(elem.currentStyle.borderTopWidth))) && (x != 0))
            x += parseInt(elem.currentStyle.borderTopWidth);
        x += elem.offsetTop;
        elem = elem.offsetParent;
    }
    oElem.calcTop = x;
    return x;

}

var ah, ab;

// Decode only the entities emitted by SafeEncode.forTooltipText, in one pass.
// Only fixed server-supplied line breaks and warning spans affect presentation.
function renderBoxoverText(target, encoded) {
    var entities = { '&lt;': '<', '&gt;': '>', '&amp;': '&', '&#91;': '[', '&#93;': ']', '&#39;': "'", '&#34;': '"', '&quot;': '"', '&apos;': "'" };
    var current = target;
    encoded.split(/(<br\/>|<span style='color:red'>|<\/span>)/).forEach(function (part) {
        if (part === '<br/>') {
            target.appendChild(document.createElement('br'));
        } else if (part === "<span style='color:red'>") {
            current = document.createElement('span');
            current.style.color = 'red';
            target.appendChild(current);
        } else if (part === '</span>') {
            current = target;
        } else if (part) {
            var text = document.createElement('span');
            text.textContent = part.replace(/&(?:lt|gt|amp|#91|#93|#39|#34|quot|apos);/g, function (key) { return entities[key]; });
            current.appendChild(text);
        }
    });
}

function applyStyles() {
    if (ab)
        oDv.removeChild(dvBdy);
    if (ah)
        oDv.removeChild(dvHdr);
    dvHdr = document.createElement("div");
    dvBdy = document.createElement("div");
    CBE.boCSSBDY ? dvBdy.className = CBE.boCSSBDY : defBdyStyle();
    CBE.boCSSHDR ? dvHdr.className = CBE.boCSSHDR : defHdrStyle();
    renderBoxoverText(dvHdr, CBE.boHDR);
    renderBoxoverText(dvBdy, CBE.boBDY);
    ah = false;
    ab = false;
    if (CBE.boHDR != '') {
        oDv.appendChild(dvHdr);
        ah = true;
    }
    if (CBE.boBDY != '') {
        oDv.appendChild(dvBdy);
        ab = true;
    }
}

var CSE, iterElem, LSE, CBE, LBE, totalScrollLeft, totalScrollTop, width, height;
var ini = false;

// Customised function for inner window dimension
function SHW() {
    if (document.body && (document.body.clientWidth != 0)) {
        width = document.body.clientWidth;
        height = document.body.clientHeight;
    }
    if (document.documentElement && (document.documentElement.clientWidth != 0) && (document.body.clientWidth + 20 >= document.documentElement.clientWidth)) {
        width = document.documentElement.clientWidth;
        height = document.documentElement.clientHeight;
    }
    return [width, height];
}


var ID = null;

function moveMouse(e) {
    e ? evt = e : evt = event;

    CSE = evt.target ? evt.target : evt.srcElement;

    if (!CSE.hasbox) {
        // Note we need to scan up DOM here, some elements like TR don't get triggered as srcElement
        iElem = CSE;
        while ((iElem.parentNode) && (!iElem.hasbox)) {
            scanBO(iElem);
            iElem = iElem.parentNode;
        }
    }

    if ((CSE != LSE) && (!isChild(CSE, dvHdr)) && (!isChild(CSE, dvBdy))) {
        if (!CSE.boxItem) {
            iterElem = CSE;
            while ((iterElem.hasbox == 2) && (iterElem.parentNode))
                iterElem = iterElem.parentNode;
            CSE.boxItem = iterElem;
        }
        iterElem = CSE.boxItem;
        if (CSE.boxItem && (CSE.boxItem.hasbox == 1)) {
            LBE = CBE;
            CBE = iterElem;
            if (CBE != LBE) {
                applyStyles();
                if (!CBE.requireclick)
                    if (CBE.fade) {
                        if (ID != null)
                            clearTimeout(ID);
                        ID = setTimeout(fadeIn, CBE.delay, CBE.fadespeed);
                    } else {
                        if (ID != null)
                            clearTimeout(ID);
                        COL = 1;
                        ID = setTimeout(function () { oDv.style.visibility = 'visible'; ID = null; }, CBE.delay);
                    }
                if (CBE.IEbugfix) {
                    hideSelects();
                }
                fixposx = !isNaN(CBE.fixX) ? Left(CBE) + CBE.fixX : CBE.absX;
                fixposy = !isNaN(CBE.fixY) ? Top(CBE) + CBE.fixY : CBE.absY;
                lockX = 0;
                lockY = 0;
                boxMove = true;
                ox = CBE.offX ? CBE.offX : 10;
                oy = CBE.offY ? CBE.offY : 10;
            }
        } else if (!isChild(CSE, dvHdr) && !isChild(CSE, dvBdy) && (boxMove)) {
            // The conditional here fixes flickering between tables cells.
            if ((!isChild(CBE, CSE)) || (CSE.tagName != 'TABLE')) {
                CBE = null;
                if (ID != null)
                    clearTimeout(ID);
                fadeOut();
                showSelects();
            }
        }
        LSE = CSE;
    } else if (((isChild(CSE, dvHdr) || isChild(CSE, dvBdy)) && (boxMove))) {
        totalScrollLeft = 0;
        totalScrollTop = 0;

        iterElem = CSE;
        while (iterElem) {
            if (!isNaN(parseInt(iterElem.scrollTop)))
                totalScrollTop += parseInt(iterElem.scrollTop);
            if (!isNaN(parseInt(iterElem.scrollLeft)))
                totalScrollLeft += parseInt(iterElem.scrollLeft);
            iterElem = iterElem.parentNode;
        }
        if (CBE != null) {
            boxLeft = Left(CBE) - totalScrollLeft;
            boxRight = parseInt(Left(CBE) + CBE.offsetWidth) - totalScrollLeft;
            boxTop = Top(CBE) - totalScrollTop;
            boxBottom = parseInt(Top(CBE) + CBE.offsetHeight) - totalScrollTop;
            doCheck();
        }
    }

    if (boxMove && CBE) {
        // This added to alleviate bug in IE6 w.r.t DOCTYPE
        bodyScrollTop = document.documentElement && document.documentElement.scrollTop ? document.documentElement.scrollTop : document.body.scrollTop;
        bodyScrollLet = document.documentElement && document.documentElement.scrollLeft ? document.documentElement.scrollLeft : document.body.scrollLeft;
        mouseX = evt.pageX ? evt.pageX - bodyScrollLet : evt.clientX - document.body.clientLeft;
        mouseY = evt.pageY ? evt.pageY - bodyScrollTop : evt.clientY - document.body.clientTop;
        if ((CBE) && (CBE.windowLock)) {
            mouseY < -oy ? lockY = -mouseY - oy : lockY = 0;
            mouseX < -ox ? lockX = -mouseX - ox : lockX = 0;
            mouseY > (SHW()[1] - oDv.offsetHeight - oy) ? lockY = -mouseY + SHW()[1] - oDv.offsetHeight - oy : lockY = lockY;
            mouseX > (SHW()[0] - dvBdy.offsetWidth - ox) ? lockX = -mouseX - ox + SHW()[0] - dvBdy.offsetWidth : lockX = lockX;
        }
        oDv.style.left = ((fixposx) || (fixposx == 0)) ? fixposx : bodyScrollLet + mouseX + ox + lockX + "px";
        oDv.style.top = ((fixposy) || (fixposy == 0)) ? fixposy : bodyScrollTop + mouseY + oy + lockY + "px";

    }
}

function doCheck() {
    if ((mouseX < boxLeft) || (mouseX > boxRight) || (mouseY < boxTop) || (mouseY > boxBottom)) {
        if (!CBE.requireclick)
            fadeOut();
        if (CBE.IEbugfix) {
            showSelects();
        }
        CBE = null;
    }
}

function pauseBox(e) {
    e ? evt = e : evt = event;
    boxMove = false;
    evt.cancelBubble = true;
}

function showHideBox(e) {
    oDv.style.visibility = (oDv.style.visibility != 'visible') ? 'visible' : 'hidden';
}

function hideBox(e) {
    oDv.style.visibility = 'hidden';
}

var COL = 0;
var stopfade = false;

function fadeIn(fs) {
    ID = null;
    COL = 0;
    oDv.style.visibility = 'visible';
    fadeIn2(fs);
}

function fadeIn2(fs) {
    COL = COL + fs;
    COL = (COL > 1) ? 1 : COL;
    oDv.style.filter = 'alpha(opacity=' + parseInt(100 * COL) + ')';
    oDv.style.opacity = COL;
    if (COL < 1)
        ID = setTimeout(fadeIn2, 20, fs);
}


function fadeOut() {
    oDv.style.visibility = 'hidden';

}

function isChild(s, d) {
    while (s) {
        if (s == d)
            return true;
        s = s.parentNode;
    }
    return false;
}

var cSrc;

function checkMove(e) {
    e ? evt = e : evt = event;
    cSrc = evt.target ? evt.target : evt.srcElement;
    if ((!boxMove) && (!isChild(cSrc, oDv))) {
        fadeOut();
        if (CBE && CBE.IEbugfix) {
            showSelects();
        }
        boxMove = true;
        CBE = null;
    }
}

function showSelects() {
    var elements = document.getElementsByTagName("select");
    for (i = 0; i < elements.length; i++) {
        elements[i].style.visibility = 'visible';
    }
}

function hideSelects() {
    var elements = document.getElementsByTagName("select");
    for (i = 0; i < elements.length; i++) {
        elements[i].style.visibility = 'hidden';
    }
}
