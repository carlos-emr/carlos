// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const professionalContactEditorData = document.currentScript.dataset;

function setfocus() {
    window.focus();
    // The page names a contact only after it was saved.
    if (professionalContactEditorData.contactId) forwardToParent();
}

/** Hands the saved contact to the window that opened this one, and closes the editor when that window has taken it. */
function forwardToParent() {
    const { contactId, contactName, contactRole, contactType, demographicContactId } = professionalContactEditorData;
    const showError = () => { document.getElementById('contactReturnError').hidden = false; };
    const closeEditor = () => window.close();
    if (!window.opener || window.opener.closed) return showError();
    try {
        if (typeof opener.popUpData === 'function') {
            // The Health Care Team panel takes the whole contact and links it to the patient.
            const contact = { contactId, contactName, contactRole, contactType, demographicContactId };
            if (opener.popUpData(JSON.stringify(contact), closeEditor, showError) === true) closeEditor();
        } else if (fillParentFields(contactId, contactName, contactType)) {
            // The Contacts editor only has an id and a name field on the row being filled: choose the
            // saved contact there, the same as picking it from the search list (#4987).
            closeEditor();
        } else {
            showError();
        }
    } catch (error) {
        showError();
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

function onSave() {
    if ((!window.carlosPhoneInput || window.carlosPhoneInput.check(document.contactForm)) && checkAllFields()) {
        document.contactForm.submit();
    }
}

/** Marks the required fields that are empty. */
function checkAllFields() {
    const missing = ['lastName', 'firstName', 'workPhone'].map(id => document.getElementById(id))
        .filter(field => field.value.trim() === '');
    missing.forEach(field => { field.style.border = 'medium solid red'; });
    return missing.length === 0;
}
