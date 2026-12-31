// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const teamEditorData = document.currentScript.dataset;

var popupWindow;

/**
 * Puts a contact on the team, or changes the role of a member. The windows opened from here call it too.
 *
 * @param data       JSON with contactId, contactRole, contactType, and demographicContactId: the member, or 0 for a new one
 * @param onRendered called when the list shows the member
 * @param onError    called when it does not
 */
function popUpData(data, onRendered, onError) {
    const contact = JSON.parse(data);
    const id = String(contact.demographicContactId);
    const contactId = String(contact.contactId);
    const type = contact.contactType || jQuery('#searchInternalExternal').val();
    // An edited member keeps its stored role: the eChart's doctor panels look for the exact text.
    let role = id === '0' ? contact.contactRole.toUpperCase() : contact.contactRole;
    if (!role.trim()) role = jQuery('#selectHealthCareTeamRoleType').val();

    const isShown = list => Array.from(list.querySelectorAll('[data-team-link]')).some(row =>
        row.dataset.teamContact === contactId && row.dataset.teamType === type
        && (id === '0' || row.dataset.teamLink === id));
    return changeTeam('ContactSaveTeamMember', { id, contactId, type, role }, isShown, onRendered, onError);
}

/** Posts a change, and takes the new list of the team out of the master record that comes back. */
function changeTeam(operation, fields, isExpected, onRendered, onError) {
    const status = document.getElementById('teamRequestError');
    status.hidden = true;
    const showError = () => {
        status.hidden = false;
        if (typeof onError === 'function') onError();
    };
    return jQuery.ajax({
        url: teamEditorData.contextPath + '/demographic/' + operation, type: 'POST', dataType: 'html',
        data: { demographic_no: teamEditorData.patient, ...fields }
    }).fail(showError).done(function (page) {
        const parsed = new DOMParser().parseFromString(page, 'text/html');
        const replacement = parsed.querySelector('#listHealthCareTeam');
        const current = document.querySelector('#listHealthCareTeam');
        if (!replacement || !current || !isExpected(replacement)) return showError();
        current.replaceWith(replacement);
        jQuery().bindFunctions();
        jQuery().resetFields();
        if (typeof onRendered === 'function') onRendered();
        if (window.opener && !window.opener.closed && typeof window.opener.popUpData === 'function') {
            window.opener.popUpData(jQuery(parsed.body));
        }
    });
}

//--> reset all list input fields
jQuery.fn.resetFields = function () {
    // clean search fields and re-focus
    jQuery('#searchHealthCareTeamInput').val(teamEditorData.placeholder).css('color', '#666');
};

//--> Remove/Edit buttons of the members. Wrapped in a function to re-bind after the list was replaced
jQuery.fn.bindFunctions = function () {
    jQuery('.actionlink').on('click', function () {
        const id = this.id.split('_')[1].trim();
        if (this.value === 'remove') {
            changeTeam('ContactRemove', { id }, () => true);
        } else {
            popupWindow = window.open(teamEditorData.contextPath + '/demographic/ContactEditTeamMember?id=' + id,
                '_blank', 'scrollbars=yes, resizable=yes, width=600, height=600');
        }
    });
};

//--> Search external providers    function
function searchExternalProviders(action) {
    var contactRole = jQuery('#selectHealthCareTeamRoleType option:selected').val();
    var searchfield = jQuery('#searchHealthCareTeamInput').val();
    var windowspecs = 'width=500,height=600,left=100,top=100, scrollbars=yes, resizable=yes';

    popupWindow = window.open(
        teamEditorData.contextPath +
            '/demographic/ViewProContactSearch?form=updatedelete' +
            '&elementName=contactName' +
            '&elementId=contactId' +
            '&keyword=' +
            encodeURIComponent(searchfield) +
            '&contactRole=' +
            encodeURIComponent(contactRole) +
            '&submit=' +
            action +
            '&list=all',
        'ManageContacts',
        windowspecs
    );
}

window.addEventListener('pagehide', function (event) {
    if (!event.persisted && popupWindow && !popupWindow.closed) {
        popupWindow.close();
    }
});

//--> Document Ready Methods
jQuery(document).ready(function ($) {
    //--> Add internal providers
    jQuery('#addHealthCareTeamButton').on('click', function () {
        // get the selected value
        var selected = jQuery('#internalProviderList option:selected');
        var selectedtext = selected.text();
        var roledata = selectedtext.split('(')[1].trim().split(')')[0].trim();

        popUpData(JSON.stringify({
            contactId: selected.val(), contactRole: roledata, demographicContactId: '0', contactType: ''
        }));
    });

    //--> Search external providers events
    jQuery('#searchHealthCareTeamInput').on('keydown', function (event) {
        if (event.keyCode == 13) {
            event.preventDefault();
            searchExternalProviders('Search');
        }
    });

    jQuery('#searchHealthCareTeamInput')
        .val(teamEditorData.placeholder)
        .css('color', '#666')
        .focus(function () {
            if (this.value == teamEditorData.placeholder) {
                this.value = '';
                jQuery('#searchHealthCareTeamInput').css('color', 'black');
            }
        })
        .blur(function () {
            if (this.value == '') {
                this.value = teamEditorData.placeholder;
                jQuery('#searchHealthCareTeamInput').css('color', '#666');
            }
        });

    jQuery('#searchHealthCareTeamButton').on('click', function () {
        // The button's label is translated; the search window acts on this word.
        searchExternalProviders('Search');
    });

    // The displayed option text is localized. Use the selected provider type instead.
    jQuery('#searchInternalExternal')
        .on('change', function () {
            var internal = this.value === this.options[0].value;
            jQuery('#addEditHealthCareTeam .internal').toggle(internal);
            jQuery('#addEditHealthCareTeam .external').toggle(!internal);
        })
        .triggerHandler('change');

    //--> do on page ready
    jQuery().resetFields();
    jQuery().bindFunctions();
});
