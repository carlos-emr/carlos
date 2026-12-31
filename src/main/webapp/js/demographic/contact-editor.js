// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const contactEditorData = document.currentScript.dataset;

function setfocus() {
    this.focus();
    var lastName = document.forms[0].elements['lastName'];
    if (lastName) {
        lastName.focus();
        lastName.select();
    }
}

function onSave() {
    return checkAllFields();
}

function checkAllFields() {
    var b = true;
    if (document.forms[0].elements['lastName'].value.trim() === '') {
        b = false;
        alert(contactEditorData.contactLastNameRequired);
    } else if (document.forms[0].elements['firstName'].value.trim() === '') {
        b = false;
        alert(contactEditorData.contactFirstNameRequired);
    }
    return b;
}
