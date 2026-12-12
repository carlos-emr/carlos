// Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
const teamEditorData = document.currentScript.dataset;

var popupWindow;

//--> Add contact from popup selection or internal method.
function popUpData(data) {
    if (data != null) {
        jQuery('#searchHealthCareTeamInput').attr('value', null);
        var path = teamEditorData.contextPath + '/demographic/Contact';
        var target = '#listHealthCareTeam';
        var json = JSON.parse(data);

        var role = json.contactRole.toUpperCase(); // type of doctor - user determined
        var type = json.contactType.trim(); // type of contact - pre-determined as 0 = internal | 3 = external
        var contactId = json.contactId; // id number of any contact.
        var contactName = json.contactName.trim(); // name of the contact being added.
        var method = json.method.trim();
        var id = json.demographicContactId;

        // Hoping for Action servlets that consume JSON in the future.
        var demographic_no = teamEditorData.patient;
        var active = 1;
        var consentToContact = 1;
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

        var param =
            'postMethod=ajax&method=' +
            method +
            '&demographic_no=' +
            demographic_no +
            '&procontact_num=' +
            procontact_num +
            '&contact_num=' +
            contact_num +
            '&' +
            contactObject +
            'id=' +
            id +
            '&' +
            contactObject +
            'contactId=' +
            contactId +
            '&' +
            contactObject +
            'contactName=' +
            contactName +
            '&' +
            contactObject +
            'type=' +
            type +
            '&' +
            contactObject +
            'role=' +
            role +
            '&' +
            contactObject +
            'active=' +
            active +
            '&' +
            contactObject +
            'consentToContact=' +
            consentToContact;

        //this.window.focus();
        return sendData(path, param, target);
    }
}

//--> AJAX the data to the server.
function sendData(path, param, target) {
    var success = false;
    jQuery.ajax({
        url: path,
        type: 'POST',
        data: param,
        dataType: 'html',
        success: function (data) {
            if (target === 'popup') {
                popupWindow = window.open('', '_blank', 'scrollbars=yes, resizable=yes, width=600, height=600');
                with (popupWindow.document) {
                    open();
                    write(data);
                    close();
                }
            } else {
                renderResponse(jQuery(data), target);
            }
            success = true;
        }
    });
    return success;
}

//--> Refresh containing elements
function renderResponse(html, id) {
    console.log(html);
    console.log(id);
    if (id instanceof Array) {
        jQuery.each(id, function (i, val) {
            jQuery(val).replaceWith(jQuery(val, html));
        });
    } else {
        jQuery(id).replaceWith(jQuery(id, html));
    }

    jQuery().bindFunctions();

    // bounce back to parent
    try {
        opener.popUpData(html);
    } catch (error) {
        // do nothing
    }

    try {
        jQuery('input:submit').eq(1).focus();
        jQuery().resetFields();
    } catch (error) {
        // do nothing
    }

    /* var lastrow = jQuery( id + " tr:last" );
    lastrow.css( { backgroundColor: "yellow" } );

    setTimeout(function(){
        lastrow.css( { backgroundColor:"inherit" });
    },3000); */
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
        var param =
            '{"contactId":"' +
            id +
            '","contactName":"' +
            '","contactRole":"' +
            '","demographicContactId":"0' +
            '","contactType":"';

        if (this.value == 'remove') {
            param += '","method":"removeContact"}';
        } else if (this.value == 'edit') {
            param += '","method":"editHealthCareTeam"}';
        }

        popUpData(param);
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
            searchfield +
            '&contactRole=' +
            contactRole +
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

        var param =
            '{"contactId":"' +
            contactId +
            '","contactName":"' +
            contactName +
            '","contactRole":"' +
            roledata +
            '","demographicContactId":"0' +
            '","method":"saveManage' +
            '","contactType":""}';

        popUpData(param);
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
        searchExternalProviders(this.value);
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
