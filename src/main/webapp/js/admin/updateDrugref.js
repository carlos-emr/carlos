/**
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from admin/updateDrugref.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
(function () {
    'use strict';

    // Administration > Update Drugref.
    //
    // Three server calls, all below /rx/:
    //   drugrefVersion       -> {lastUpdate, drugDatabase, version}   (lastUpdate is "updating" mid-run)
    //   drugrefUpdateStatus  -> {state, step, message, startedAt, finishedAt, lastUpdate}
    //                           state: IDLE | RUNNING | SUCCEEDED | FAILED, or UNAVAILABLE when
    //                           DrugRef cannot answer (down, or a build without getUpdateStatus)
    //   startDrugrefUpdate   -> {result: "running" | "updating" | null}
    //
    // Polls status until the run ends and reports how it ended.
    const POLL_MS = 15000;
    let pollTimer = null;
    // The newest history timestamp seen from a verify probe, and a copy frozen at the moment a
    // run starts. On an older DrugRef without getUpdateStatus there is no outcome to read, and
    // the timestamp moving is the only evidence a run succeeded.
    let lastVerifiedUpdate = null;
    let lastUpdateBeforeRun = null;
    // Distinct from lastVerifiedUpdate === null, which is also what a healthy install that has
    // never been updated returns.
    let baselineKnown = false;
    let baselineKnownBeforeRun = false;
    let updateRequestUncertain = false;
    let observedUncertainRun = false;
    // Read on _admin / _admin.misc opens this page; only WRITE may start a rebuild.
    let canTriggerUpdate = false;
    let versionAddress = '';
    let statusAddress = '';
    let startAddress = '';

    function getVersion() {
        return carlosPage.get(versionAddress).then((response) => response.json());
    }

    function getStatus() {
        return carlosPage.get(statusAddress).then((response) => response.json());
    }

    function requestUpdate() {
        return carlosPage.send(startAddress, {}).then((response) => response.json());
    }

    function show(id, visible) {
        // One check for all callers: an administrator who may only look is never offered a
        // button that the server refuses. This is presentation only; the server checks the
        // right itself.
        if (id === 'updateButton' && (!canTriggerUpdate || updateRequestUncertain)) {
            visible = false;
        }
        const el = document.getElementById(id);
        if (el) {
            el.style.display = visible ? 'block' : 'none';
        }
    }

    function setResult(text, kind) {
        const el = document.getElementById('updateResult');
        el.textContent = text;
        el.className = kind ? 'alert alert-' + kind + ' mt-3' : '';
        el.style.display = text ? 'block' : 'none';
    }

    function renderVerify(json) {
        // An all-null payload means DrugRef did not answer, not that the database has never been
        // updated. Keep the trigger hidden until the status is definite.
        if (!json || (json.lastUpdate == null && json.drugDatabase == null && json.version == null)) {
            document.getElementById('dbInfo').textContent = 'Drugref database is unavailable. Contact support.';
            show('dbInfo', true);
            show('statusDisplay', false);
            show('updateButton', false);
        } else if (json.lastUpdate == null) {
            baselineKnown = true;
            lastVerifiedUpdate = null;
            document.getElementById('dbInfo').textContent = 'Drugref database has not been updated, please update.';
            show('dbInfo', true);
            show('statusDisplay', false);
            show('updateButton', true);
        } else if (json.lastUpdate === 'updating') {
            document.getElementById('dbInfo').textContent = 'Drugref database is updating';
            show('dbInfo', true);
            show('statusDisplay', false);
            show('updateButton', false);
        } else {
            baselineKnown = true;
            lastVerifiedUpdate = json.lastUpdate;
            document.getElementById('dbDateTime').textContent = json.lastUpdate;
            document.getElementById('drugDatabaseVersion').textContent = json.version;
            document.getElementById('drugDatabase').textContent = json.drugDatabase;
            show('dbInfo', false);
            show('statusDisplay', true);
            show('updateButton', true);
        }
    }

    function getUpdateTime() {
        return getVersion()
            .then((json) => {
                renderVerify(json);
                return json;
            })
            .catch(() => {
                document.getElementById('dbInfo').textContent = 'Drugref database is unavailable. Contact support.';
                show('dbInfo', true);
                show('statusDisplay', false);
                show('updateButton', false);
                return null;
            });
    }

    function renderStatus(status) {
        let running = false;
        if (!status || status.state === 'UNAVAILABLE' || status.state === 'IDLE') {
            return false;
        }
        if (status.state === 'RUNNING') {
            running = true;
            setResult('Update in progress' + (status.startedAt ? ' since ' + status.startedAt : '')
                + (status.step ? ': ' + status.step : '') + '. Drug lookups are limited until it finishes.', 'info');
            show('updateButton', false);
        } else if (status.state === 'FAILED') {
            setResult('The last update' + (status.finishedAt ? ' (' + status.finishedAt + ')' : '')
                + ' FAILED: ' + (status.message || 'no details'), 'danger');
            show('updateButton', true);
        } else if (status.state === 'SUCCEEDED') {
            setResult('Update completed' + (status.finishedAt ? ' at ' + status.finishedAt : '')
                + (status.message ? ': ' + status.message : '') + '.', 'success');
            show('updateButton', true);
        }
        return running;
    }

    function schedulePoll() {
        if (pollTimer) {
            clearTimeout(pollTimer);
        }
        pollTimer = setTimeout(pollStatus, POLL_MS);
    }

    function pollStatus() {
        if (updateRequestUncertain) return pollUncertainUpdate();
        return getStatus()
            .then((status) => {
                const running = renderStatus(status);
                if (!running && status && status.state === 'UNAVAILABLE') {
                    return getVersion().then((v) => {
                        renderVerify(v);
                        if (v && v.lastUpdate === 'updating') {
                            schedulePoll();
                        } else if (!v || (v.lastUpdate == null && v.drugDatabase == null
                                && v.version == null)) {
                            setResult('DrugRef stopped responding, so the outcome of this update is '
                                + 'unknown. Still checking. If this persists, check the DrugRef service '
                                + '(journalctl -u carlos-emr) before prescribing.', 'danger');
                            show('updateButton', false);
                            schedulePoll();
                        } else if (!baselineKnownBeforeRun) {
                            setResult('The update has ended. This DrugRef build cannot report '
                                + 'whether it succeeded, and this page did not see the previous '
                                + 'timestamp to compare against. DrugRef reports last updated '
                                + (v.lastUpdate || 'never')
                                + ' - confirm drug search before prescribing.', 'warning');
                            show('updateButton', true);
                        } else if (v.lastUpdate != null && v.lastUpdate !== lastUpdateBeforeRun) {
                            setResult('Update finished at ' + v.lastUpdate + '.', 'success');
                        } else {
                            setResult('The update has ended, but DrugRef reports no new update'
                                + (v.lastUpdate ? ' (still ' + v.lastUpdate + ')' : '')
                                + ', so it most likely FAILED. This DrugRef build is too old to '
                                + 'report why - check the service log (journalctl -u carlos-emr) '
                                + 'and confirm drug search before prescribing.', 'danger');
                            show('updateButton', true);
                        }
                    });
                }
                if (running) {
                    schedulePoll();
                } else {
                    return getUpdateTime().then((v) => {
                        if (v && v.lastUpdate === 'updating') {
                            show('updateButton', false);
                            schedulePoll();
                        }
                    });
                }
                return undefined;
            })
            .catch((error) => {
                console.error('Error reading update status:', error);
                schedulePoll();
            });
    }

    function updateDB() {
        if (updateRequestUncertain) return;
        setResult('Starting the update...', 'info');
        show('updateButton', false);
        verifyForBaseline()
            .then(startUpdate)
            .catch((error) => {
                console.error('Could not re-read the baseline before updating:', error);
                baselineKnown = false;
                startUpdate();
            });
    }

    function verifyForBaseline() {
        return getVersion().then((json) => {
            const unavailable = !json
                || (json.lastUpdate == null && json.drugDatabase == null && json.version == null);
            if (unavailable || json.lastUpdate === 'updating') {
                baselineKnown = false;
                return;
            }
            renderVerify(json);
        });
    }

    function startUpdate() {
        if (updateRequestUncertain) return;
        lastUpdateBeforeRun = lastVerifiedUpdate;
        baselineKnownBeforeRun = baselineKnown;
        show('updateButton', false);
        requestUpdate()
            .then((json) => {
                if (json && json.result === 'running') {
                    setResult("Update has started. It rebuilds the drug database from Health Canada's "
                        + 'extract and usually takes 15 to 60 minutes; drug lookups are limited until it '
                        + 'finishes. This page follows its progress.', 'info');
                    show('updateButton', false);
                    pollStatus();
                } else if (json && json.result === 'updating') {
                    setResult('An update is already running.', 'info');
                    show('updateButton', false);
                    pollStatus();
                } else {
                    markUpdateUncertain();
                }
            })
            .catch(() => {
                markUpdateUncertain();
            });
    }

    function markUpdateUncertain() {
        updateRequestUncertain = true;
        observedUncertainRun = false;
        setResult('DrugRef did not confirm the request. An update may already be running. '
            + 'Do not start another update; this page is checking its status.', 'warning');
        show('updateButton', false);
        schedulePoll();
    }

    // A stale SUCCEEDED/FAILED status from an earlier run is not acknowledgement of this request.
    // Require an observed active run followed by a terminal state, or a verified timestamp newer
    // than this attempt's baseline, before enabling retry.
    function pollUncertainUpdate() {
        return getStatus().then((status) => getVersion().then((verify) => {
            if ((status && status.state === 'RUNNING') || (verify && verify.lastUpdate === 'updating')) {
                observedUncertainRun = true;
                setResult('An update is running. This page is following it; do not start another.', 'info');
                return;
            }
            const terminal = status && (status.state === 'SUCCEEDED' || status.state === 'FAILED');
            const currentTimestamp = verify && verify.lastUpdate ? Date.parse(verify.lastUpdate) : NaN;
            const baselineTimestamp = lastUpdateBeforeRun == null ? null : Date.parse(lastUpdateBeforeRun);
            const timestampChanged = baselineKnownBeforeRun && Number.isFinite(currentTimestamp)
                && (baselineTimestamp === null || (Number.isFinite(baselineTimestamp)
                    && currentTimestamp > baselineTimestamp));
            if ((observedUncertainRun && terminal) || timestampChanged) {
                updateRequestUncertain = false;
                renderVerify(verify);
                if (observedUncertainRun && terminal) renderStatus(status);
                else setResult('DrugRef reports a completed update at ' + verify.lastUpdate + '.', 'success');
            } else {
                setResult('The update request outcome is still unknown. Do not retry. '
                    + 'This page is checking; contact support if DrugRef cannot confirm the outcome.', 'warning');
            }
        })).catch(() => {
            setResult('The update request outcome is unknown and DrugRef is not responding. '
                + 'Do not retry; this page will keep checking.', 'warning');
        }).finally(() => {
            if (updateRequestUncertain) {
                show('updateButton', false);
                schedulePoll();
            }
        });
    }

    carlosPage.start('admin.updateDrugref', (root) => {
        if (pollTimer) {
            clearTimeout(pollTimer);
            pollTimer = null;
        }
        lastVerifiedUpdate = null;
        lastUpdateBeforeRun = null;
        baselineKnown = false;
        baselineKnownBeforeRun = false;
        updateRequestUncertain = false;
        observedUncertainRun = false;
        canTriggerUpdate = root.dataset.canTriggerUpdate === 'true';
        versionAddress = root.dataset.versionAddress || '';
        statusAddress = root.dataset.statusAddress || '';
        startAddress = root.dataset.startAddress || '';

        if (!window.CarlosCsrf || typeof window.CarlosCsrf.token !== 'function') {
            document.getElementById('dbInfo').textContent =
                'Could not load CSRF token. Refresh the page or contact support.';
            show('updateButton', false);
            return;
        }

        window.CarlosCsrf.token()
            .then(() => getUpdateTime())
            .then((verifyJson) => getStatus().then((status) => {
                if (renderStatus(status)) {
                    schedulePoll();
                    return;
                }
                if (status && status.state === 'UNAVAILABLE'
                        && verifyJson && verifyJson.lastUpdate === 'updating') {
                    setResult('An update is already running. This page is following it.', 'info');
                    show('updateButton', false);
                    schedulePoll();
                }
            }).catch((error) => {
                console.warn('Update status not available:', error);
            }))
            .catch((err) => {
                console.warn('Skipping getUpdateTime - CSRF token not available:', err);
                document.getElementById('dbInfo').textContent =
                    'Could not load CSRF token. Refresh the page or contact support.';
                show('updateButton', false);
            });
    });

    carlosPage.on('click', {
        'admin.updateDrugref.start': () => updateDB()
    });
}());
