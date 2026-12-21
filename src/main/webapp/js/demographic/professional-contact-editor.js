// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const professionalContactEditorData = document.currentScript.dataset;

function setfocus() {
    this.window.focus();
    captureParameters(this);
    forwardToParent();
    // document.forms[0].referral_no.focus();
    // document.forms[0].referral_no.select();
}

function captureParameters(id) {
    var keyword = professionalContactEditorData.keyword;
    var keywordLastName = null;
    var keywordFirstName = null;
    var firstName = professionalContactEditorData.firstName;
    var lastName = professionalContactEditorData.lastName;

    if (keyword && keyword.includes(',')) {
        keywordLastName = keyword.split(',')[0].trim();
        keywordFirstName = keyword.split(',')[1].trim();
    } else if (keyword) {
        keywordLastName = keyword;
    }

    if (!lastName) {
        document.getElementById('pcontact.lastName').value = keywordLastName;
    }
    if (!firstName) {
        document.getElementById('pcontact.firstName').value = keywordFirstName;
    }
}

function forwardToParent() {
    var contactId = professionalContactEditorData.contactId; // server returns the id that was saved.
    var demographicContactId = professionalContactEditorData.demographicContactId;
    var contactRole = professionalContactEditorData.contactRole;
    var contactName = professionalContactEditorData.contactName;
    var contactType = professionalContactEditorData.contactType;

    if (contactId && !/^[1-9][0-9]*$/.test(contactId)) {
        document.getElementById('contactReturnError').hidden = false;
        return;
    }
    if (contactId) {
        var data = new Object();
        data.contactId = contactId;
        data.contactName = contactName;
        data.contactRole = contactRole;
        data.demographicContactId = demographicContactId;
        data.method = 'saveManage';
        data.contactType = contactType;

        const showError = () => { document.getElementById('contactReturnError').hidden = false; };
        if (!window.opener || window.opener.closed) return showError();
        try {
            if (typeof opener.popUpData === 'function') {
                // The Health Care Team panel takes the whole contact and links it to the patient.
                const closeEditor = () => window.close();
                const result = opener.popUpData(JSON.stringify(data), closeEditor, showError);
                if (result === true) closeEditor();
            } else if (fillParentFields(contactId, contactName, contactType)) {
                // The Contacts editor only has an id and a name field on the row being filled: choose the
                // saved contact there, the same as picking it from the search list (#4987).
                this.window.close();
            } else {
                showError();
            }
        } catch (error) {
            showError();
        }
    }
}

/**
 * Puts the saved contact's id and name in the opener's row, as the search popup does for a picked result.
 * Returns false when the opener named no row to fill, or when the row's type was changed to something
 * other than the saved contact's type while this popup was open: the id would then be saved under the
 * wrong kind of contact.
 */
function fillParentFields(contactId, contactName, contactType) {
    var parentForm = professionalContactEditorData.parentForm;
    var parentElementId = professionalContactEditorData.parentElementId;
    var parentElementName = professionalContactEditorData.parentElementName;
    if (!parentForm || !parentElementId || !parentElementName) {
        return false;
    }
    var elements = opener.document.forms[parentForm].elements;
    var rowType = elements[parentElementId.replace(/\.contactId$/, '.type')];
    if (rowType && rowType.value !== contactType) {
        return false;
    }
    elements[parentElementId].value = contactId;
    elements[parentElementName].value = contactName;
    return true;
}

function onSearch() {
    //document.forms[0].submit.value="Search";
    var ret = checkreferral_no();
    return ret;
}

function onSave() {
    if ((!window.carlosPhoneInput || window.carlosPhoneInput.check(document.contactForm)) && checkAllFields()) {
        document.contactForm.submit();
    }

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
    // return true;
}

function checkAllFields() {
    var verified = true;
    var fields = document.forms[0].elements;
    var fieldname;
    var fieldvalue;
    var fieldobject;

    for (var i = 0; i < fields.length; i++) {
        fieldobject = fields[i];
        fieldname = fieldobject.id;
        fieldvalue = fieldobject.value.trim();

        if (fieldname == 'pcontact.lastName' && fieldvalue.length == 0) {
            verified = false;
            paintErrorField(fieldobject);
        }

        if (fieldname == 'pcontact.firstName' && fieldvalue.length == 0) {
            verified = false;
            paintErrorField(fieldobject);
        }

        if (fieldname == 'pcontact.workPhone' && fieldvalue.length == 0) {
            verified = false;
            paintErrorField(fieldobject);
        }
    }

    return verified;
}

function paintErrorField(fieldobject) {
    fieldobject.style.border = 'medium solid red';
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
