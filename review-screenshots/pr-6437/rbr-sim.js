// Patterns the OSCAR 19 rbr2014.js relies on (per PR #6437): Prototype $()/$$() incl. digit-leading
// classes, Element#hide/next, and jQuery 1.x jqXHR .success/.error/.complete on Sign & Save.
function start() {
  $('resourcesPanel').hide();
  $$('.guide').invoke('hide');
  $$('.1w').each(function (td) { td.addClassName('period-active'); });
  window.__labelViaNext = $('rf1').next().next().innerHTML;
  window.__started = true;
}
function toggleResources() { var p = $('resourcesPanel'); p.style.display === 'none' ? p.show() : p.hide(); }
function signAndSave() {
  jQuery.post('../eform/mockSave', { weight_1w: '3.9' })
    .success(function (data) { window.__saveSuccess = data; })
    .error(function () { window.__saveError = true; })
    .complete(function (xhr, status) { window.__completeArgs = [typeof xhr.status, status]; });
}
