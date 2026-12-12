// SPDX-License-Identifier: GPL-2.0-or-later
// Only loaded in the template editor. Nothing in this module runs on a patient form.
import { readPdf, scanImage } from './read.js';
import { suggest } from './detect.js';

const byId = (id) => document.getElementById(id);
const dialog = byId('pdfReview');
const status = byId('pdfStatus');
const results = byId('pdfResults');
const scope = byId('pdfScope');
const apply = byId('pdfApply');
const undo = byId('pdfUndo');
const messages = Object.fromEntries(
    Array.from(byId('pdfMessages').children, (el) => [el.dataset.key, el.textContent])
);
const pages = () => Array.from(document.querySelectorAll('#inputForm .page_container'));
const pending = new WeakMap();
const hex = () =>
    Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('');
let lastUndo = [];
let controller;

function pendingImages(root) {
    return Array.from(root.querySelectorAll('img.gen-layer1')).filter(
        (img) => pending.get(img)?.url === img.src
    );
}

// Keep the editable canvas intact if save fails. The JSP adds the path placeholder
// and fingerprint to the finished markup, including these final filenames.
window.pdfEditor = {
    serialize(root, payload) {
        const images = pendingImages(root);
        if (!images.length) return root.innerHTML;
        const copy = root.cloneNode(true);
        for (const img of images) {
            const { name, url } = pending.get(img);
            payload[name] = url.slice(url.indexOf(',') + 1);
            copy.querySelector('#' + CSS.escape(img.id)).setAttribute('src', OSCAR_DISPLAY_IMG_SRC + name);
        }
        return copy.innerHTML;
    },
    saved(payload) {
        for (const img of pendingImages(byId('inputForm'))) {
            const { name } = pending.get(img);
            if (!Object.hasOwn(payload, name)) continue;
            img.src = OSCAR_DISPLAY_IMG_SRC + name;
            pending.delete(img);
            eFormImageList.push(name);
        }
        this.reset();
    },
    reset() {
        lastUndo = [];
        undo.disabled = true;
        if (dialog.open) closeReview();
    },
};

function closeReview() {
    controller?.abort();
    dialog.close();
    apply.onclick = null;
    results.replaceChildren();
}

function updateScope() {
    const selected = scope.value;
    scope.length = 1;
    pages().forEach((_, index) => scope.add(new Option('#' + (index + 1), String(index + 1))));
    if (Number(selected) <= pages().length) scope.value = selected;
}

function addPage(item, changes) {
    const first = pages()[0];
    const reuse = first && pages().length === 1 && !first.querySelector('img,.gen-widget');
    const page = reuse ? $(first) : createNewPage();
    const old = reuse && $('#pagesControlGroup .page_control_item').first().detach();
    const image = addBackgroundImage(page, item.url);
    const scale = Math.min(page.width() / item.width, page.height() / item.height);
    image.css({ width: item.width * scale, height: item.height * scale });
    pending.set(image[0], { url: item.url, name: 'pdf-' + hex() + '.png' });
    const control = createPageControlDiv(page).appendTo('#pagesControlGroup');
    changes.push(() => {
        control.remove();
        if (!reuse) page.remove();
        else {
            image.remove();
            old.prependTo('#pagesControlGroup');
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

function setTag(input, tag) {
    if (tag) input.setAttribute('oscarDB', tag);
    else input.removeAttribute('oscarDB');
}

// Build from clean controls. Cloning the live palette can copy measurement names,
// default values, linked fields, side effects and gender precheck settings.
function place(target, field, groups, changes) {
    const parent = $(target.page).children('.input_elements');
    const { type } = field;
    const sx = target.scale,
        sy = target.scaleY || sx;
    const w = field.w * sx,
        h = field.h * sy;
    const id = getUniqueId(baseWidgetName);
    const tick = type === 'checkbox';
    const radio = type === 'radio';
    const css = tick ? 'gen-xBox' : radio ? 'only-one-radio' : '';
    const widget = createBasicDraggableDiv(id, w, h, css + ' gen-layer3')
        .css({
            position: 'absolute',
            left: target.x + field.x * sx,
            top: target.y + field.y * sy,
        })
        .appendTo(parent);
    changes.push(() => widget.remove());
    if (type === 'signature') {
        widget.remove();
        const pad = cloneWidgetAt(
            parent,
            {
                position: 'absolute',
                left: target.x + field.x * sx,
                top: target.y + field.y * sy,
                width: w,
                height: h,
            },
            $('#signaturePad')
        );
        changes.push(() => pad.remove());
        return;
    }
    const input = document.createElement(type === 'select' || type === 'textarea' ? type : 'input');
    input.id = getUniqueId(baseInputName);
    input.name = field.name;
    input.className = 'gen_input';
    input.title = field.name;
    if (type === 'select') {
        input.classList.add('pdf-choice');
        input.style.cssText = 'width:100%;height:100%';
        input.add(new Option('', ''));
        for (const option of field.options)
            input.add(new Option(option.displayValue, option.exportValue ?? option.displayValue));
    } else {
        if (type !== 'textarea') input.type = 'text';
        if (radio) {
            if (!groups.has(field.group)) groups.set(field.group, 'only-one-radio#' + id);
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
    widget.append(input, createInputOverrideDiv());
    makeDraggable(widget, false, '.gen-layer1, .gen-layer2, .gen-layer3');
    makeResizable(widget);
}

function availableTags() {
    return new Set(Array.from(byId('oscarDbTagSelect').options, (option) => option.value).filter(Boolean));
}

function uniqueName(label, names) {
    const stem =
        'pdf_' +
        (label || 'field')
            .toLowerCase()
            .replace(/[^a-z0-9]+/g, '_')
            .slice(0, 48);
    let name = stem,
        index = 1;
    while (names.has(name)) name = stem + '_' + ++index;
    names.add(name);
    return name;
}

function reviewRow(field, tags, names, overlay) {
    const row = document.createElement('div');
    const use = document.createElement('input');
    use.type = 'checkbox';
    use.checked = field.type !== 'signature' && !field.unsupported;
    use.disabled = !!field.unsupported || (field.type === 'signature' && !byId('signaturePad'));
    const name = document.createElement('input');
    name.value = field.input?.name || uniqueName(field.label || field.type, names);
    name.maxLength = 60;
    name.disabled = !!field.input || field.type === 'signature';
    name.setAttribute('aria-label', messages.name);
    const label = document.createElement('label');
    label.append(use, field.label || field.type);
    label.title = field.type === 'signature' ? messages.signature : field.type;
    const tag = document.createElement('select');
    tag.add(new Option(messages.untagged, ''));
    tag.disabled = !tags.size || !['date', 'text', 'textarea'].includes(field.type);
    if (!tag.disabled) {
        for (const value of tags) tag.add(new Option(value, value));
        tag.value = suggest(field.label, tags, field.type);
    }
    tag.setAttribute('aria-label', 'oscarDB');
    row.append(label, name, tag);
    if (overlay) {
        const marker = document.createElement('span');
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
        !importing || (!eFormFid && pages().length === 1 && !pages()[0].querySelector('img,.gen-widget'));
    const seen = new Set(names);
    for (const [i, item] of items.entries()) {
        const section = document.createElement('section');
        const list = document.createElement('div');
        if (item.url) {
            const image = new Image();
            image.src = item.url;
            image.alt = '#' + (i + 1);
            item.preview = document.createElement('div');
            item.preview.append(image);
            section.append(item.preview);
        }
        for (const field of item.fields) list.append(reviewRow(field, tags, names, item.preview && item));
        section.append(list);
        results.append(section);
    }
    apply.disabled = !count && !importing;
    apply.onclick = () => {
        const selected = items.map((item) => item.fields.map((f) => f.read()).filter(Boolean));
        const used = new Set(seen);
        for (const f of selected.flat()) {
            if (f.input || f.type === 'signature') continue;
            if (!/^pdf_[a-z0-9_]+$/i.test(f.name) || used.has(f.name)) {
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
                        if (field.tag && !field.input.hasAttribute('oscarDB')) {
                            setTag(field.input, field.tag);
                            changes.push(() => setTag(field.input, ''));
                        }
                    } else place(target, field, groups, changes);
                }
            });
            dragAndDropEnable(dragAndDropEnabled);
            lastUndo = changes;
            undo.disabled = !changes.length;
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
    const available = selectedPages().filter(
        (page) => page.querySelector(':scope > img') && !page.querySelector('.gen-widget')
    );
    const items = [];
    for (const page of available) {
        signal.throwIfAborted();
        progress(items.length + 1, available.length);
        items.push({ ...(await scanImage(page.querySelector(':scope > img'), signal)), page });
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
    if (eformLoadPending || dialog.open) return;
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
            ? await readPdf(file, byId('pdfMode').value, signal, progress)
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
            status.textContent = error instanceof RangeError ? messages.limit : messages.error;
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
    lastUndo.reverse().forEach((revert) => revert());
    window.pdfEditor.reset();
};
new MutationObserver(updateScope).observe(byId('inputForm'), { childList: true });
updateScope();
byId('pdfTools').hidden = false;
