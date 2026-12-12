// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
function showAppt(targetAppt, eventObj) {
    if (eventObj) {
        targetObjectId = 'menu' + targetAppt;
        hideCurrentPopup();
        eventObj.cancelBubble = true;
        moveObject(targetObjectId, 300, 200);
        if (changeObjectVisibility(targetObjectId, 'visible')) {
            window.currentlyVisiblePopup = targetObjectId;
            return true;
        } else {
            return false;
        }
    } else {
        return false;
    }
} // showPopup

function closeApptBox(e) {
    if (!e) var e = window.event;
    var tg = window.event ? e.srcElement : e.target;
    if (tg.nodeName != 'DIV') return;
    var reltg = e.relatedTarget ? e.relatedTarget : e.toElement;
    while (reltg != tg && reltg.nodeName != 'BODY') reltg = reltg.parentNode;
    if (reltg == tg) return;

    // Mouseout took place when mouse actually left layer
    // Handle event
    hideCurrentPopup();
}
