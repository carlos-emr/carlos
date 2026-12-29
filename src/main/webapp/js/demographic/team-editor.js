// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later.
const teamEditorData = document.currentScript.dataset;

var popupWindow;

//--> Add contact from popup selection or internal method.
function popUpData(data, onRendered, onError) {
    if (data != null) {
        jQuery('#searchHealthCareTeamInput').attr('value', null);
        var path = teamEditorData.contextPath + '/demographic/Contact';
        var target = '#listHealthCareTeam';
        var json = JSON.parse(data);

        var role = json.contactRole; // type of doctor - user determined
        var type = json.contactType.trim(); // type of contact - pre-determined as 0 = internal | 3 = external
        var contactId = json.contactId; // id number of any contact.
        var contactName = json.contactName.trim(); // name of the contact being added.
        var method = json.method.trim();
        var id = json.demographicContactId;

        // An edited member keeps its stored role: the eChart's doctor panels look for the exact text.
        if (String(id) === '0') {
            role = role.toUpperCase();
        }

        // Hoping for Action servlets that consume JSON in the future.
        var demographic_no = teamEditorData.patient;
        var procontact_num = '';
        //var id = 0;
        var contact_num = '';
        var contactCategory = '';
        var contactObject = '';

        // force parameters required by the saveManage action method.
        if (method === 'saveManage') {
            procontact_num = 1; // total number of procontacts to add.
            //id = 0; // Id of a demographicContact object - set as zero when adding new.
            contact_num = 0; // total number of demographic contacts to add.
            contactCategory = 'procontact'; // prefix is always "procontact" but could change later.
            contactObject = contactCategory + '_' + procontact_num + '.';
        }

        if ('editHealthCareTeam' === method) {
            target = 'popup';
        }

        if (!type) {
            type = jQuery('#searchInternalExternal').val().trim();
        }

        if (!role.trim()) {
            role = jQuery('#selectHealthCareTeamRoleType option:selected').val();
        }

        const params = {
            postMethod: 'ajax', method, demographic_no, procontact_num, contact_num,
            [contactObject + 'id']: id,
            [contactObject + 'contactId']: contactId,
            [contactObject + 'contactName']: contactName,
            [contactObject + 'type']: type,
            [contactObject + 'role']: role
        };
        if (method === 'saveManage' && String(id) === '0') {
            params[contactObject + 'active'] = 1;
            params[contactObject + 'consentToContact'] = 1;
        }
        return sendData(path, params, target, onRendered, onError);
    }
}

// Contact accepts the usual form fields. jQuery encodes each value independently.
// Only notify an editor once its confirmed row is in the refreshed team table.
function sendData(path, params, target, onRendered, onError) {
    const status = document.getElementById('teamRequestError');
    status.hidden = true;
    const showError = () => {
        status.hidden = false;
        if (typeof onError === 'function') onError();
    };
    return jQuery.ajax({ url: path, type: 'POST', data: params, dataType: 'html' })
        .fail(showError)
        .done(function (data) {
            if (target === 'popup') {
                popupWindow = window.open('', '_blank', 'scrollbars=yes, resizable=yes, width=600, height=600');
                if (!popupWindow) return showError();
                popupWindow.document.open();
                popupWindow.document.write(data);
                popupWindow.document.close();
                return;
            }
            const parsed = new DOMParser().parseFromString(data, 'text/html');
            const replacement = parsed.querySelector(target);
            const current = document.querySelector(target);
            if (!replacement || !current) return showError();
            if (params.method === 'saveManage') {
                const id = String(params['procontact_1.id']);
                const matches = Array.from(replacement.querySelectorAll('[data-team-link]')).some(row =>
                    row.dataset.teamContact === String(params['procontact_1.contactId'])
                    && row.dataset.teamType === String(params['procontact_1.type'])
                    && (id === '0' || row.dataset.teamLink === id));
                if (!matches) return showError();
            }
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

//--> Remove/Edit contact action. Wrapped in a function to re-bind after postback
jQuery.fn.bindFunctions = function () {
    jQuery('.actionlink').on('click', function (event) {
        var id = this.id.split('_')[1].trim();
        popUpData(JSON.stringify({
            contactId: id, contactName: '', contactRole: '', demographicContactId: '0', contactType: '',
            method: this.value === 'remove' ? 'removeContact' : 'editHealthCareTeam'
        }));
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
        var contactId = selected.val();
        var contactName = selectedtext.split('(')[0].trim();

        popUpData(JSON.stringify({
            contactId, contactName, contactRole: roledata, demographicContactId: '0',
            method: 'saveManage', contactType: ''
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
