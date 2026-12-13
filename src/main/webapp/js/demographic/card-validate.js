// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
function verifyInput() {
    var input = document.forms[0].magneticStripe.value;
    var tracks = input.split(";");
    var track1 = tracks[0];

    if (track1.length == 78 || track1.length == 79) {
        return true;
    }

    alert("I didn't get that.  Try scanning again");
    document.forms[0].magneticStripe.value = "";
    return false;
}

function setfocus() {
    document.forms[0].magneticStripe.focus();
}
