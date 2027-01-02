/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    let settings;

    function showMembershipError() {
        const banner = document.getElementById('membership-error');
        if (banner) {
            banner.classList.remove('d-none');
        }
    }

    function hideMembershipError() {
        const banner = document.getElementById('membership-error');
        if (banner) {
            banner.classList.add('d-none');
        }
    }

    function showDuplicateMember(groupId, show) {
        const el = document.getElementById('duplicate-member-' + groupId);
        if (el) {
            el.classList.toggle('d-none', !show);
        }
    }

    function resetMemberPick(groupId) {
        const hidden = document.getElementById('add-member-id-' + groupId);
        const button = document.getElementById('add-' + groupId);
        if (hidden) {
            hidden.value = '';
        }
        if (button) {
            button.disabled = true;
        }
    }

    function inGroup(groupId, memberKey) {
        const list = document.getElementById('group-member-list-' + groupId);
        if (!list) {
            return false;
        }
        return Array.from(list.querySelectorAll('[data-member-key]'))
            .some((el) => el.getAttribute('data-member-key') === memberKey);
    }

    async function replaceChildrenFromAdmin(selector) {
        const target = document.querySelector(selector);
        if (!target) {
            return;
        }
        const response = await carlosPage.get(settings.adminUrl);
        const html = await response.text();
        const template = document.createElement('template');
        template.innerHTML = html;
        const source = template.content.querySelector(selector);
        if (!source) {
            showMembershipError();
            return;
        }
        target.replaceChildren(...source.childNodes);
        carlosPage.begin(target);
    }

    async function refreshGroupMembers(groupId) {
        try {
            await replaceChildrenFromAdmin('#group-member-list-' + CSS.escape(String(groupId)));
        } catch {
            showMembershipError();
        }
    }

    async function reloadGroups() {
        try {
            await replaceChildrenFromAdmin('#manageGroups');
            initProviderAutocomplete();
        } catch {
            showMembershipError();
        }
    }

    async function addMember(memberId, groupId, checkbox) {
        hideMembershipError();
        if (checkbox) {
            checkbox.disabled = true;
        }
        try {
            await carlosPage.send(settings.addMemberUrl, {member: memberId, group: String(groupId)});
            await refreshGroupMembers(groupId);
            document.querySelectorAll('#addContacts input[type="checkbox"]').forEach((box) => {
                if (box.value === memberId) {
                    box.checked = true;
                }
            });
        } catch (error) {
            if (error.status === 409) {
                if (String(groupId) !== '0') {
                    showDuplicateMember(groupId, true);
                    await refreshGroupMembers(groupId);
                }
                if (checkbox) {
                    checkbox.checked = true;
                }
            } else {
                if (checkbox) {
                    checkbox.checked = false;
                }
                showMembershipError();
            }
        } finally {
            if (checkbox) {
                checkbox.disabled = false;
            }
        }
    }

    async function removeMember(memberId, checkbox) {
        if (!memberId) {
            return;
        }
        hideMembershipError();
        if (checkbox) {
            checkbox.disabled = true;
        }
        try {
            await carlosPage.send(settings.removeMemberUrl, {member: memberId});
            document.querySelectorAll('#manageGroups i[id]').forEach((icon) => {
                if (icon.id.startsWith(memberId + '-')) {
                    const row = icon.closest('.row');
                    if (row) {
                        row.remove();
                    }
                }
            });
        } catch {
            if (checkbox) {
                checkbox.checked = true;
            }
            showMembershipError();
        } finally {
            if (checkbox) {
                checkbox.disabled = false;
            }
        }
    }

    async function removeGroupMember(memberId, groupId) {
        if (!memberId) {
            return;
        }
        hideMembershipError();
        try {
            await carlosPage.send(settings.removeGroupMemberUrl, {member: memberId, group: String(groupId)});
            const icon = document.getElementById(memberId + '-' + groupId);
            const row = icon ? icon.closest('.row') : null;
            if (row) {
                row.remove();
            }
        } catch {
            showMembershipError();
        }
    }

    async function createGroup(groupName) {
        hideMembershipError();
        try {
            await carlosPage.send(settings.createGroupUrl, {groupName});
            await reloadGroups();
        } catch {
            showMembershipError();
        }
    }

    async function deleteGroup(groupId) {
        hideMembershipError();
        try {
            await carlosPage.send(settings.deleteGroupUrl, {group: String(groupId)});
            await reloadGroups();
        } catch {
            showMembershipError();
        }
    }

    function collectProviders() {
        const providers = [];
        document.querySelectorAll('#local-contacts span.provider-name').forEach((span) => {
            providers.push({
                value: span.id,
                key: span.getAttribute('data-member-key'),
                label: span.textContent.trim()
            });
        });
        return providers;
    }

    function initProviderAutocomplete() {
        if (!window.jQuery || !window.jQuery.fn.autocomplete) {
            return;
        }
        const providers = collectProviders();
        window.jQuery('.search-provider').each(function () {
            const $input = window.jQuery(this);
            if ($input.data('uiAutocomplete')) {
                return;
            }
            $input.autocomplete({
                source: providers,
                focus: function (_event, ui) {
                    $input.val(ui.item.label);
                    return false;
                },
                select: function (_event, ui) {
                    const groupId = this.id;
                    $input.val(ui.item.label);
                    if (inGroup(groupId, ui.item.key)) {
                        resetMemberPick(groupId);
                        showDuplicateMember(groupId, true);
                    } else {
                        showDuplicateMember(groupId, false);
                        const hidden = document.getElementById('add-member-id-' + groupId);
                        const button = document.getElementById('add-' + groupId);
                        if (hidden) {
                            hidden.value = ui.item.value;
                        }
                        if (button) {
                            button.disabled = false;
                        }
                    }
                    return false;
                }
            });
        });
    }

    carlosPage.start('messenger.admin', (root) => {
        settings = JSON.parse(root.dataset.settings);
        initProviderAutocomplete();
    });

    carlosPage.on('change', {
        'messenger.toggleContact': (checkbox) => {
            if (checkbox.checked) {
                addMember(checkbox.value, 0, checkbox);
            } else {
                removeMember(checkbox.value, checkbox);
            }
        }
    });

    carlosPage.on('input', {
        'messenger.resetMemberPick': (input) => {
            resetMemberPick(input.id);
            showDuplicateMember(input.id, false);
        }
    });

    carlosPage.on('click', {
        'messenger.addMember': (button) => {
            const groupId = button.id.replace('add-', '');
            const hidden = document.getElementById('add-member-id-' + groupId);
            const memberId = hidden ? hidden.value : '';
            if (memberId) {
                resetMemberPick(groupId);
                addMember(memberId, groupId, null);
                const input = document.getElementById(groupId);
                if (input) {
                    input.value = '';
                }
            }
        },
        'messenger.removeGroupMember': (control) => {
            removeGroupMember(control.dataset.memberId, control.dataset.groupId);
        },
        'messenger.createGroup': () => {
            const input = document.getElementById('new-group-name');
            const groupName = input ? input.value : '';
            if (groupName) {
                createGroup(groupName);
            }
        },
        'messenger.deleteGroup': (button) => {
            const groupId = button.id ? button.id.replace('delete-', '') : '';
            if (groupId) {
                deleteGroup(groupId);
            }
        }
    });
}());
