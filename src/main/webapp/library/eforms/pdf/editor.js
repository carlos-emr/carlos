// SPDX-License-Identifier: GPL-3.0-or-later
// Only loaded in the template editor. Nothing in this module runs on a patient form.
import { readPdf, scanImage } from './read.js';
import { phraseFor, suggest } from './detect.js';

// Including the prefix and collision suffix. OSCAR 19 stores 30 characters of a field name, so a template
// made here also works there.
const maxFieldName = 30;
const componentPicker = '.hasDatepicker:is([oscarDB="dob_year"],[oscarDB="dob_month"],[oscarDB="dob_day"])';

const defaultHex = () =>
    Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('');

export function initPdfEditor(host, deps = {}) {
    const doc = deps.document || document;
    const readPdfFn = deps.readPdf || readPdf;
    const scanImageFn = deps.scanImage || scanImage;
    const hex = deps.hex || defaultHex;
    const Observe = deps.MutationObserver || (typeof MutationObserver !== 'undefined' ? MutationObserver : null);
    const escapeCss = deps.cssEscape || ((value) => CSS.escape(value));
    const OptionCtor = deps.Option || Option;
    const ImageCtor = deps.Image || Image;

    const byId = (id) => doc.getElementById(id);
    const dialog = byId('pdfReview');
    const status = byId('pdfStatus');
    const results = byId('pdfResults');
    const scope = byId('pdfScope');
    const apply = byId('pdfApply');
    const undo = byId('pdfUndo');
    const messages = Object.fromEntries(
        Array.from(byId('pdfMessages').children, (el) => [el.dataset.key, el.textContent])
    );
    const pages = () => Array.from(doc.querySelectorAll('#inputForm .page_container'));
    const pending = new WeakMap();
    let lastUndo = [];
    let controller;

    function pendingImages(root) {
        return Array.from(root.querySelectorAll('img.gen-layer1')).filter(
            (img) => pending.get(img)?.url === img.src
        );
    }

    function closeReview() {
        controller?.abort();
        dialog.close();
        apply.onclick = null;
        results.replaceChildren();
    }

    // Keep the editable canvas intact if save fails. The JSP adds the path placeholder
    // and fingerprint to the finished markup, including these final filenames.
    const api = {
        serialize(template, payload, liveRoot = template) {
            // Pending PNGs are keyed by the live image elements. Only write to the
            // token-free template copy, even when the save needs to be retried.
            const images = pendingImages(liveRoot);
            if (!images.length && !template.querySelector(componentPicker)) return template.innerHTML;
            const copy = template === liveRoot ? template.cloneNode(true) : template;
            // Older templates can already have a calendar on a single DOB part.
            for (const input of copy.querySelectorAll(componentPicker)) input.classList.remove('hasDatepicker');
            if (!images.length) return copy.innerHTML;
            const names = [],
                pngs = [];
            for (const img of images) {
                const { name, url } = pending.get(img);
                names.push(name);
                pngs.push(url.slice(url.indexOf(',') + 1));
                copy.querySelector('#' + escapeCss(img.id)).setAttribute('src', host.getDisplayImageSrc() + name);
            }
            payload.names = names;
            payload.pngs = pngs.join(',');
            return copy.innerHTML;
        },
        saved(payload) {
            const savedNames = new Set(payload.names || []);
            for (const img of pendingImages(byId('inputForm'))) {
                const { name } = pending.get(img);
                if (!savedNames.has(name)) continue;
                img.src = host.getDisplayImageSrc() + name;
                pending.delete(img);
                host.registerSavedImage(name);
            }
            this.reset();
        },
        reset() {
            lastUndo = [];
            undo.disabled = true;
            if (dialog.open) closeReview();
        },
    };

    function updateScope() {
        const selected = scope.value;
        scope.length = 1;
        pages().forEach((_, index) => scope.add(new OptionCtor('#' + (index + 1), String(index + 1))));
        if (Number(selected) <= pages().length) scope.value = selected;
    }

    function nextPageName() {
        const dateStamp = host.getPageDate?.();
        return /^\d{8}$/.test(dateStamp || '') ? 'pdf-' + dateStamp + '-' + hex() + '.png' : 'pdf-' + hex() + '.png';
    }

    function addPage(item, changes) {
        const first = pages()[0];
        const reuse = first && pages().length === 1 && !first.querySelector('img,.gen-widget');
        const page = reuse ? host.wrap(first) : host.createNewPage();
        const old = reuse && host.firstPageControl().detach();
        const image = host.addBackgroundImage(page, item.url);
        const scale = Math.min(page.width() / item.width, page.height() / item.height);
        image.css({ width: item.width * scale, height: item.height * scale });
        pending.set(image[0], { url: item.url, name: nextPageName() });
        const control = host.createPageControlDiv(page).appendTo(host.pagesControlGroup());
        changes.push(() => {
            // Keep a page if the author has added their own controls or replaced its image.
            if (page.find('.gen-widget').length || image[0].src !== item.url || !image[0].isConnected) return;
            control.remove();
            if (!reuse) page.remove();
            else {
                image.remove();
                old.prependTo(host.pagesControlGroup());
            }
        });
        return { page: page[0], scale, x: 0, y: 0 };
    }

    function existingPage(item) {
        const image = item.page.querySelector(':scope > img');
        const box = image.getBoundingClientRect(),
            page = item.page.getBoundingClientRect();
        return {
            page: item.page,
            scale: box.width / item.width,
            scaleY: box.height / item.height,
            x: box.left - page.left,
            y: box.top - page.top,
        };
    }

    function setTag(input, tag, changes) {
        if (!tag) return;
        input.setAttribute('oscarDB', tag);
        // The reviewer can choose a single DOB part for a box detected as a full date.
        // A calendar would parse and rewrite that value on blur.
        const removePicker = input.matches(componentPicker);
        if (removePicker) input.classList.remove('hasDatepicker');
        // New widgets are removed as a whole. Existing ones need their original state back.
        changes?.push(() => {
            input.removeAttribute('oscarDB');
            if (removePicker) input.classList.add('hasDatepicker');
        });
    }

    // Build from clean controls. Cloning the live palette can copy measurement names,
    // default values, linked fields, side effects and gender precheck settings.
    function place(target, field, groups, changes) {
        const parent = host.wrap(target.page).children('.input_elements');
        const { type } = field;
        const sx = target.scale,
            sy = target.scaleY || sx;
        const w = field.w * sx,
            h = field.h * sy;
        const id = host.nextWidgetId();
        const tick = type === 'checkbox';
        const radio = type === 'radio';
        const css = tick ? 'gen-xBox' : radio ? 'only-one-radio' : '';
        if (type === 'signature') {
            const pad = host.cloneSignaturePad(parent, {
                position: 'absolute',
                left: target.x + field.x * sx,
                top: target.y + field.y * sy,
                width: w,
                height: h,
            });
            changes.push(() => pad.remove());
            return;
        }
        const widget = host
            .createBasicDraggableDiv(id, w, h, css + ' gen-layer3')
            .css({ position: 'absolute', left: target.x + field.x * sx, top: target.y + field.y * sy })
            .appendTo(parent);
        changes.push(() => widget.remove());
        const input = doc.createElement(type === 'select' || type === 'textarea' ? type : 'input');
        input.id = host.nextInputId();
        input.name = field.name;
        input.className = 'gen_input';
        input.title = field.name;
        if (type === 'select') {
            input.classList.add('pdf-choice');
            input.style.cssText = 'position:absolute;top:0;left:0;width:100%;height:100%';
            input.add(new OptionCtor('', ''));
            for (const option of field.options)
                input.add(new OptionCtor(option.displayValue, option.exportValue ?? option.displayValue));
        } else {
            if (type !== 'textarea') input.type = 'text';
            if (radio) {
                if (!groups.has(field.group)) groups.set(field.group, 'only-one-radio#pdf-' + hex());
                input.classList.add('cradio', groups.get(field.group));
                input.setAttribute('onclick', 'myupdate(this)');
            } else if (tick) {
                input.classList.add('xBox');
            } else {
                input.classList.add(type === 'textarea' ? 'TextArea' : 'TextBox');
                if (type === 'date') input.classList.add('hasDatepicker');
                setTag(input, field.tag);
            }
            if (radio || tick) input.autocomplete = 'off';
            widget.attr('ondblclick', radio ? 'mydclick(this)' : 'mydclick2(this)');
        }
        widget.append(input, host.createInputOverrideDiv());
        if (tick || radio) host.setNoborderStyle(input, host.isXboxBordersVisible());
        else if (type !== 'select') host.setNoborderStyle(input, host.isTextBordersVisible());
        host.makeDraggable(widget);
        host.makeResizable(widget);
    }

    function availableTags() {
        return new Set(Array.from(byId('oscarDbTagSelect').options, (option) => option.value).filter(Boolean));
    }

    function uniqueName(label, names) {
        // Preserve word boundaries so re-tagging can still recognize OfficeUseOnly after reopening.
        const normalized = phraseFor(label || '').replaceAll(' ', '_') || 'field';
        const stem = ('pdf_' + normalized).slice(0, maxFieldName);
        let name = stem,
            index = 1;
        while (names.has(name)) {
            const suffix = '_' + ++index;
            name = stem.slice(0, maxFieldName - suffix.length) + suffix;
        }
        names.add(name);
        return name;
    }

    function reviewRow(field, tags, names, overlay) {
        const row = doc.createElement('div');
        const use = doc.createElement('input');
        use.type = 'checkbox';
        use.checked = field.type !== 'signature' && !field.unsupported;
        use.disabled = !!field.unsupported || (field.type === 'signature' && !byId('signaturePad'));
        const name = doc.createElement('input');
        name.value = field.input?.name || uniqueName(field.label || field.type, names);
        name.maxLength = maxFieldName;
        name.disabled = !!field.input || field.type === 'signature';
        name.setAttribute('aria-label', messages.name);
        const label = doc.createElement('label');
        label.append(use, field.label || field.type);
        label.title = field.type === 'signature' ? messages.signature : field.type;
        const tag = doc.createElement('select');
        tag.add(new OptionCtor(messages.untagged, ''));
        tag.disabled = !tags.size || !['date', 'text', 'textarea'].includes(field.type);
        if (!tag.disabled) {
            // After import a full-length name may have lost "of spouse" or "expiry date".
            // Leave these fields open for manual selection, including on older templates.
            const clipped =
                field.input && /^pdf_/i.test(field.input.name) && field.input.name.length >= maxFieldName;
            const proposed = clipped ? '' : suggest(field.label, tags, field.type);
            if (proposed) tag.add(new OptionCtor(proposed, proposed, true, true));
            // Only expand the full clinic catalogue for a dropdown the author opens.
            const expand = () => {
                tag.onfocus = tag.onpointerdown = null;
                for (const value of tags) if (value !== proposed) tag.add(new OptionCtor(value, value));
            };
            tag.onfocus = tag.onpointerdown = expand;
        }
        tag.setAttribute('aria-label', 'oscarDB');
        row.append(label, name, tag);
        if (overlay) {
            const marker = doc.createElement('span');
            marker.style.cssText =
                'left:' +
                (field.x / overlay.width) * 100 +
                '%;top:' +
                (field.y / overlay.height) * 100 +
                '%;width:' +
                (field.w / overlay.width) * 100 +
                '%;height:' +
                (field.h / overlay.height) * 100 +
                '%';
            marker.hidden = !use.checked;
            overlay.preview.append(marker);
            use.onchange = () => {
                marker.hidden = !use.checked;
            };
            row.onmouseenter = row.onfocusin = () => marker.classList.add('active');
            row.onmouseleave = row.onfocusout = () => marker.classList.remove('active');
        }
        field.read = () => (use.checked && !use.disabled ? { ...field, tag: tag.value, name: name.value } : null);
        return row;
    }

    function review(items, importing) {
        const tags = availableTags();
        const names = new Set(Array.from(byId('inputForm').elements, (el) => el.name));
        const count = items.reduce((n, item) => n + item.fields.length, 0);
        if (count > 500) throw new RangeError();
        status.textContent = [
            String(count),
            !tags.size && messages.missing,
            items.some((p) => p.unread) && messages.unread,
            !count && messages.empty,
        ]
            .filter(Boolean)
            .join(' · ');
        byId('pdfAppend').hidden =
            !importing || (!host.getFid() && pages().length === 1 && !pages()[0].querySelector('img,.gen-widget'));
        const seen = new Set(names);
        for (const [i, item] of items.entries()) {
            const section = doc.createElement('section');
            if (item.url) {
                const heading = doc.createElement('h4');
                heading.textContent =
                    '#' + (item.page ? pages().indexOf(item.page) + 1 : i + 1) + ' · ' + item.fields.length;
                results.append(heading);
            }
            const list = doc.createElement('div');
            if (item.url) {
                const image = new ImageCtor();
                image.src = item.url;
                image.alt = '#' + (i + 1);
                item.preview = doc.createElement('div');
                item.preview.style.maxWidth = (59 * item.width) / item.height + 'vh';
                item.preview.append(image);
                section.append(item.preview);
            }
            for (const field of item.fields) list.append(reviewRow(field, tags, names, item.preview && item));
            section.append(list);
            results.append(section);
        }
        apply.disabled = !count && !importing;
        apply.onclick = () => {
            if (host.isBusy()) return host.alert(host.getBusyAlert());
            const selected = items.map((item) => item.fields.map((f) => f.read()).filter(Boolean));
            const used = new Set(seen);
            for (const f of selected.flat()) {
                if (f.input || f.type === 'signature') continue;
                if (f.name.length > maxFieldName || !/^pdf_[a-z0-9_]+$/i.test(f.name) || used.has(f.name)) {
                    status.textContent = messages.name + ' · pdf_… ' + f.name;
                    return;
                }
                used.add(f.name);
            }
            const changes = [],
                background = [],
                groups = new Map();
            try {
                items.forEach((item, i) => {
                    const target = importing ? addPage(item, background) : item.page && existingPage(item);
                    for (const field of selected[i]) {
                        if (field.input) {
                            if (!field.input.hasAttribute('oscarDB')) setTag(field.input, field.tag, changes);
                        } else place(target, field, groups, changes);
                    }
                });
                host.setDragEnabled(host.isDragEnabled());
                lastUndo = [...background, ...changes];
                undo.disabled = !lastUndo.length;
                closeReview();
            } catch {
                changes.reverse().forEach((revert) => revert());
                background.reverse().forEach((revert) => revert());
                status.textContent = messages.error;
            }
        };
    }

    function selectedPages() {
        return pages().filter((_, index) => !scope.value || Number(scope.value) === index + 1);
    }

    async function scan(signal, progress) {
        const available = selectedPages().filter((page) => page.querySelector(':scope > img'));
        if (available.length > 20) throw new RangeError();
        const items = [];
        for (const page of available) {
            signal.throwIfAborted();
            progress(items.length + 1, available.length);
            const image = page.querySelector(':scope > img');
            const widgets = page.querySelectorAll('.gen-widget');
            items.push({ ...(await scanImageFn(image, signal, widgets)), page });
        }
        return items;
    }

    function untagged() {
        const fields = [];
        for (const page of selectedPages()) {
            for (const input of page.querySelectorAll('.gen-widget input[type=text],.gen-widget textarea')) {
                if (
                    input.hasAttribute('oscarDB') ||
                    input.matches('.xBox,.cradio') ||
                    input.name.startsWith('m$')
                )
                    continue;
                fields.push({
                    input,
                    type: 'text',
                    label: input.name.startsWith('pdf_')
                        ? input.name.slice(4).replaceAll('_', ' ')
                        : input.title || input.name,
                });
            }
        }
        return [{ fields }];
    }

    async function start(file, tagOnly = false) {
        if (dialog.open) return;
        if (host.isBusy()) return host.alert(host.getBusyAlert());
        controller = new AbortController();
        const { signal } = controller;
        apply.disabled = true;
        byId('pdfAppend').hidden = true;
        dialog.showModal();
        const progress = (i, total) => {
            if (!signal.aborted) status.textContent = messages.reading + ' ' + i + ' / ' + total;
        };
        status.textContent = messages.reading;
        try {
            const items = file
                ? await readPdfFn(file, byId('pdfMode').value, signal, progress)
                : tagOnly
                  ? untagged()
                  : await scan(signal, progress);
            signal.throwIfAborted();
            if (file) {
                const previous = pendingImages(byId('inputForm'));
                const bytes =
                    previous.reduce((n, img) => n + img.src.length, 0) +
                    items.reduce((n, item) => n + item.url.length, 0);
                if (previous.length + items.length > 20 || bytes > 12 * 1024 * 1024) throw new RangeError();
            }
            review(items, Boolean(file));
        } catch (error) {
            if (!signal.aborted)
                status.textContent =
                    error.name === 'NotSupportedError'
                        ? messages.unsupported
                        : error instanceof RangeError
                          ? messages.limit
                          : messages.error;
        }
    }

    dialog.oncancel = (event) => {
        event.preventDefault();
        closeReview();
    };
    dialog.addEventListener('keydown', (event) => event.stopPropagation());
    byId('pdfCancel').onclick = closeReview;
    byId('pdfImport').onclick = () => byId('pdfFile').click();
    byId('pdfFile').onchange = (event) => {
        const file = event.target.files[0];
        event.target.value = '';
        if (file) start(file);
    };
    byId('pdfDetect').onclick = () => start();
    byId('pdfTag').onclick = () => start(null, true);
    undo.onclick = () => {
        if (host.isBusy()) return host.alert(host.getBusyAlert());
        lastUndo.reverse().forEach((revert) => revert());
        api.reset();
    };
    if (Observe) new Observe(updateScope).observe(byId('inputForm'), { childList: true });
    updateScope();
    byId('pdfTools').hidden = false;
    return api;
}
