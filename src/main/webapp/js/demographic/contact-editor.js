// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const contactEditorData = document.currentScript.dataset;

function setfocus() {
    this.focus();
    var lastName = document.forms[0].elements['contact.lastName'];
    if (lastName) {
        lastName.focus();
        lastName.select();
    }
}

function onSearch() {
    //document.forms[0].submit.value="Search";
    var ret = checkreferral_no();
    return ret;
}

function onSave() {
    //document.forms[0].submit.value="Save";
    /*
    var ret = true;
    if(ret==true) {
        ret = checkAllFields();
    }
    if(ret==true) {
        ret = confirm("Are you sure you want to save?");
    }
    */
    return true;
}

function checkAllFields() {
    var b = true;
    if (document.forms[0].elements['contact.lastName'].value.length <= 0) {
        b = false;
        alert(contactEditorData.contactLastNameRequired);
    } else if (document.forms[0].elements['contact.firstName'].value.length <= 0) {
        b = false;
        alert(contactEditorData.contactFirstNameRequired);
    }
    return b;
}

function isNumber(s) {
    var i;
    for (i = 0; i < s.length; i++) {
        // Check that current character is number.
        var c = s.charAt(i);
        if (c == '.') continue;
        if (c < '0' || c > '9') return false;
    }
    // All characters are numbers.
    return true;
}
