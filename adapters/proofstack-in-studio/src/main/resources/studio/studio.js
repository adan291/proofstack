// Proofstack Studio: loads profile.yaml through the local API, edits it with forms built from the schema,
// shows what `doctor` says next to each field and previews the saved CV and site.
import { SchemaForm, label, settleIds } from './schema-form.js';
import { initAssist, attachAssist } from './assist.js';

const $ = (sel) => document.querySelector(sel);

const state = { doc: null, version: null, dirty: false, section: null, form: null, findings: [], violations: [] };

// Unsaved edits survive an accidental reload of this tab (sessionStorage: this tab and this Studio session only).
const DRAFT = 'studio-draft';
const saveDraft = () => (state.dirty
  ? sessionStorage.setItem(DRAFT, JSON.stringify({ version: state.version, doc: state.doc }))
  : sessionStorage.removeItem(DRAFT));

// The token arrives in the URL fragment (never sent to a server). Keep it for this tab only, then hide it.
const token = (() => {
  const fromHash = new URLSearchParams(location.hash.slice(1)).get('token');
  if (fromHash) {
    sessionStorage.setItem('studio-token', fromHash);
    history.replaceState(null, '', location.pathname);
  }
  return sessionStorage.getItem('studio-token');
})();

async function api(path, options = {}) {
  const response = await fetch(path, {
    ...options,
    headers: { 'X-Studio-Token': token ?? '', ...(options.headers ?? {}) },
    cache: 'no-store',
  });
  let body = null;
  try { body = await response.json(); } catch { /* empty or not JSON */ }
  return { status: response.status, body };
}

function announce(text, kind = 'info') {
  const status = $('#status');
  status.textContent = text;
  status.dataset.kind = kind;
}

// ------------------------------------------------------------------ loading

async function start() {
  if (!token) {
    announce('Falta el token. Abre la URL completa que muestra «proofstack studio» en la terminal.', 'error');
    return;
  }
  const [schema, profile] = await Promise.all([api('/api/schema'), api('/api/profile')]);
  if (profile.status === 422) {
    const where = profile.body?.violations?.[0]?.message ?? '';
    announce(`profile.yaml no es YAML válido. Corrígelo en tu editor de texto y recarga la página. ${where}`, 'error');
    return;
  }
  if (schema.status !== 200 || profile.status !== 200) {
    announce(`No se pudo cargar el perfil (${profile.body?.error ?? profile.status}).`, 'error');
    return;
  }
  state.form = new SchemaForm(schema.body, onChange);
  // The AI buttons exist only when a provider is configured: initAssist finds out before the first render.
  await initAssist({ api, announce, state: () => state, rerender: () => show(state.section) });
  state.form.assist = attachAssist;
  const draft = JSON.parse(sessionStorage.getItem(DRAFT) ?? 'null');
  take(profile.body);
  if (draft && JSON.stringify(draft.doc) !== JSON.stringify(state.doc)) {
    if (confirm('Hay cambios sin guardar de antes de recargar la página. ¿Recuperarlos?')) {
      state.doc = draft.doc;
      state.version = draft.version; // saving finds out whether the file changed since, and offers a merge
      setDirty(true);
    } else {
      sessionStorage.removeItem(DRAFT);
    }
  }
  buildNav();
  show(state.form.sections()[1] ?? state.form.sections()[0]);
  $('#app').hidden = false;
  if ($('#variants').open && $('#publication').open) $('#version-list').focus();
  $('#loading').remove();
  $('#import-linkedin').disabled = false;
  $('#import-github').disabled = false;
  refreshPreview();
  announce(state.violations.length
    ? 'El fichero tiene errores. Corrígelos y guarda.'
    : 'Perfil cargado.', state.violations.length ? 'error' : 'info');
}

let savedProfile;
function take(body) {
  savedProfile = structuredClone(body.document);
  initVersions(body.document);
  if (new URLSearchParams(location.search).has('entrega')) {
    $('#variants').open = true;
    $('#publication').open = true;
    history.replaceState(null, '', location.pathname);
  }
  state.doc = body.document;
  state.version = body.version;
  state.findings = body.findings ?? [];
  state.violations = body.invalid ?? [];
  setDirty(false);
  reviewPublication();
  renderIssues();
}

// ------------------------------------------------------------------ navigation

function buildNav() {
  const nav = $('#sections');
  nav.replaceChildren();
  for (const key of state.form.sections()) {
    const li = document.createElement('li');
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'nav__item';
    b.dataset.section = key;
    b.textContent = label(key);
    b.addEventListener('click', () => show(key));
    li.append(b);
    nav.append(li);
  }
  markNav();
}

function markNav() {
  const counts = {};
  for (const issue of issues()) {
    const top = issue.path.match(/^\$\.([A-Za-z$]+)/)?.[1];
    if (top) counts[top] = (counts[top] ?? 0) + 1;
  }
  for (const b of document.querySelectorAll('.nav__item')) {
    const key = b.dataset.section;
    b.toggleAttribute('aria-current', key === state.section);
    if (key === state.section) b.setAttribute('aria-current', 'page');
    b.querySelector('.badge')?.remove();
    if (counts[key]) {
      const badge = document.createElement('span');
      badge.className = 'badge';
      badge.textContent = counts[key];
      badge.setAttribute('aria-label', `${counts[key]} avisos`);
      b.append(badge);
    }
  }
}

function show(key, focusPath) {
  state.section = key;
  const main = $('#editor');
  state.form.renderSection(main, state.doc, key);
  markNav();
  placeIssues();
  // A field inside a closed list item cannot take the focus: open its items first.
  if (focusPath) openTo(focusPath);
  const target = focusPath && main.querySelector(`input[data-path="${CSS.escape(focusPath)}"], textarea[data-path="${CSS.escape(focusPath)}"], select[data-path="${CSS.escape(focusPath)}"]`);
  (target ?? main.querySelector('legend'))?.focus?.();
  if (target) target.scrollIntoView({ block: 'center' });
}

function onChange(structural, path) {
  setDirty(true);
  if (structural) {
    const top = path.match(/^\$\.([A-Za-z]+)/)?.[1] ?? state.section;
    show(top);
    // Re-rendering closes every list item: reopen the ones around the change, or a link added inside a project
    // would land in a closed project and look as if nothing happened.
    openTo(path);
    const item = $('#editor').querySelector(`details[data-path="${CSS.escape(path)}"]`);
    if (item) {
      item.open = true;
      item.querySelector('input, textarea, select')?.focus();
    }
  }
}

function setDirty(dirty) {
  state.dirty = dirty;
  $('#save').disabled = !dirty;
  $('#download').disabled = !dirty;
  saveDraft();
  scheduleDraft();
  if ($("#publication").open) reviewPublication();
  if ($("#editorial").open) editorialReview();
  document.title = (dirty ? '• ' : '') + 'Proofstack Studio';
}

// ------------------------------------------------------------------ issues (doctor findings and violations)

function issues() {
  return [
    ...state.violations.map((v) => ({ path: v.path, message: v.message, severity: 'error', kind: 'invalid' })),
    ...state.findings.map((f) => ({ path: f.path, message: f.hint ? `${f.message}. ${f.hint}` : f.message, severity: f.severity, kind: 'doctor' })),
  ];
}

function renderIssues() {
  const list = $('#issues');
  list.replaceChildren();
  const all = issues();
  $('#issues-count').textContent = all.length
    ? `${all.filter((i) => i.severity === 'error').length} errores · ${all.filter((i) => i.severity !== 'error').length} avisos`
    : 'Sin avisos: listo para publicar';
  for (const issue of all) {
    const li = document.createElement('li');
    li.className = `issue issue--${issue.severity}`;
    const b = document.createElement('button');
    b.type = 'button';
    b.className = 'issue__link';
    b.textContent = `${issue.path} — ${issue.message}`;
    b.addEventListener('click', () => {
      const top = issue.path.match(/^\$\.([A-Za-z]+)/)?.[1];
      if (top) show(top, issue.path);
    });
    li.append(b);
    list.append(li);
  }
  if (state.form) { markNav(); placeIssues(); }
}

/** Puts each message next to the field it belongs to, or the closest container that exists. */
function placeIssues() {
  const editor = $('#editor');
  editor.querySelectorAll('.field-msg').forEach((n) => n.remove());
  editor.querySelectorAll('[aria-invalid]').forEach((n) => n.removeAttribute('aria-invalid'));
  for (const issue of issues()) {
    let path = issue.path;
    let host = null;
    while (path && !(host = editor.querySelector(`div[data-path="${CSS.escape(path)}"], fieldset[data-path="${CSS.escape(path)}"], details[data-path="${CSS.escape(path)}"]`))) {
      path = path.replace(/(\.[^.[\]]+|\[\d+\])$/, '');
      if (path === '$') break;
    }
    if (!host) continue;
    const msg = document.createElement('p');
    msg.className = `field-msg field-msg--${issue.severity}`;
    msg.id = `msg-${Math.random().toString(36).slice(2)}`;
    msg.textContent = issue.message;
    const control = host.matches('div') ? host.querySelector('input, textarea, select') : null;
    if (control) {
      control.setAttribute('aria-describedby', `${control.getAttribute('aria-describedby') ?? ''} ${msg.id}`.trim());
      if (issue.severity === 'error') control.setAttribute('aria-invalid', 'true');
      host.append(msg);
    } else if (host.tagName === 'DETAILS') {
      host.querySelector('.item__body')?.prepend(msg);
    } else {
      host.querySelector('legend')?.after(msg);
    }
  }
}

function openTo(path) {
  let p = path;
  while (p.includes('[')) {
    const item = $('#editor').querySelector(`details[data-path="${CSS.escape(p.replace(/^(.*\[\d+\]).*$/, '$1'))}"]`);
    if (item) item.open = true;
    p = p.replace(/\[\d+\][^[]*$/, '');
  }
}

// ------------------------------------------------------------------ saving

async function save() {
  if (!state.dirty) return;
  $('#save').disabled = true;
  announce('Guardando…');
  const result = await api('/api/profile', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', 'If-Match': `"${state.version}"` },
    body: JSON.stringify(state.doc),
  });
  if (result.status === 200) {
    state.version = result.body.version;
    state.findings = result.body.findings ?? [];
    settleIds(); // what is on disk now may be referenced: ids stop following the names
    state.violations = [];
    setDirty(false);
    renderIssues();
    refreshPreview();
    const errors = state.findings.filter((f) => f.severity === 'error').length;
    announce(errors ? `Guardado. Quedan ${errors} errores antes de publicar.` : 'Guardado.', errors ? 'warn' : 'ok');
  } else if (result.status === 422) {
    state.violations = result.body.violations ?? [];
    renderIssues();
    setDirty(true);
    announce(`No se guardó: el perfil tiene ${state.violations.length} errores. Están marcados en rojo.`, 'error');
  } else if (result.status === 409) {
    setDirty(true);
    if (result.body?.baseKnown) {
      await mergeWithDisk({});
    } else {
      announce('El fichero cambió en disco y no se puede combinar con tus cambios. Descárgalos y recarga.', 'error');
      $('#reload').hidden = false;
    }
  } else {
    setDirty(true);
    announce(`No se pudo guardar (${result.body?.error ?? result.status}).`, 'error');
  }
}

async function reload() {
  if (state.dirty) {
    if (!confirm('Recargar descarta lo que no has guardado. Antes se descargará en profile.edited.json. ¿Recargar?')) return;
    download();
  }
  const profile = await api('/api/profile');
  if (profile.status !== 200) return announce('No se pudo recargar.', 'error');
  take(profile.body);
  show(state.section);
  $('#reload').hidden = true;
  refreshPreview();
  announce('Perfil recargado desde el disco.');
}

// ------------------------------------------------------------------ merge and download

/** Asks the server to merge my edit (made on state.version) with the file on disk; never saves by itself. */
async function mergeWithDisk(choose) {
  const result = await api('/api/profile/merge', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ base: state.version, document: state.doc, choose }),
  });
  if (result.status !== 200) {
    announce('El fichero cambió en disco y no se pudo combinar. Descarga tus cambios y recarga.', 'error');
    $('#reload').hidden = false;
    return;
  }
  if (result.body.conflicts.length) {
    askConflicts(result.body.conflicts);
    return;
  }
  state.doc = result.body.merged;
  state.version = result.body.version;
  setDirty(true);
  show(state.section);
  $('#reload').hidden = true;
  announce('El fichero cambió en disco: sus cambios se han combinado con los tuyos. Revísalo y guarda.', 'warn');
}

function askConflicts(conflicts) {
  const box = $('#merge-conflicts');
  box.replaceChildren();
  conflicts.forEach((c, i) => {
    const set = document.createElement('fieldset');
    set.className = 'merge__conflict';
    set.dataset.path = c.path;
    const legend = document.createElement('legend');
    legend.textContent = c.path;
    set.append(legend,
      option(`conflict-${i}`, 'mine', 'Lo tuyo', c.mine, true),
      option(`conflict-${i}`, 'theirs', 'Lo que hay en disco', c.theirs, false));
    box.append(set);
  });
  $('#merge').showModal();
}

function option(name, value, title, content, checked) {
  const label = document.createElement('label');
  label.className = 'merge__option';
  const input = document.createElement('input');
  input.type = 'radio';
  input.name = name;
  input.value = value;
  input.checked = checked;
  const text = document.createElement('span');
  text.className = 'merge__value';
  text.textContent = `${title}: ${content === null ? '(borrado)' : typeof content === 'string' ? content : JSON.stringify(content, null, 1)}`;
  label.append(input, text);
  return label;
}

$('#merge-form').addEventListener('submit', () => {
  const choose = {};
  document.querySelectorAll('#merge-conflicts fieldset').forEach((set) => {
    choose[set.dataset.path] = set.querySelector('input:checked')?.value ?? 'mine';
  });
  mergeWithDisk(choose);
});
/** Cancel and Escape leave the same way out: nothing merged, my edit kept, and how to continue. */
function mergeCancelled() {
  announce('No se ha combinado nada. Tus cambios siguen aquí: descárgalos o recarga desde el disco.', 'error');
  $('#reload').hidden = false;
}
$('#merge-cancel').addEventListener('click', () => {
  $('#merge').close();
  mergeCancelled();
});
$('#merge').addEventListener('cancel', mergeCancelled); // Escape closes the dialog by itself

/** The edited document as profile.edited.json: the user's work, whatever happens to the file. */
function download() {
  const url = URL.createObjectURL(new Blob([JSON.stringify(state.doc, null, 2)], { type: 'application/json' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = 'profile.edited.json';
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

// ------------------------------------------------------------------ imports (LinkedIn, GitHub)
/** The GitHub user of the profile's own GitHub link, if it has one. */
function gitHubAccount() {
  for (const link of state.doc?.person?.links ?? []) {
    const m = /^https?:\/\/(?:www\.)?github\.com\/([A-Za-z0-9-]{1,39})\/?$/i.exec(link?.url ?? '');
    if (m) return m[1];
  }
  return null;
}

/** Merges LinkedIn or GitHub into the draft on the server; the result is shown, never saved by itself. */
async function importFrom(kind) {
  const body = { document: state.doc };
  if (kind === 'github') {
    const account = gitHubAccount() ?? prompt('Tu usuario de GitHub:')?.trim();
    if (!account) return;
    body.account = account;
  }
  const buttons = [$('#import-linkedin'), $('#import-github')];
  buttons.forEach((b) => { b.disabled = true; });
  announce(kind === 'linkedin'
    ? 'Autoriza el acceso en la pestaña de LinkedIn que se ha abierto. Esperando…'
    : `Buscando los repositorios públicos de ${body.account}…`);
  try {
    const result = await api(`/api/import/${kind}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (result.status === 200) {
      state.doc = result.body.document;
      setDirty(true);
      show(state.section);
      showImported(kind, result.body);
      announce('Importado. Revisa los cambios y guarda.', 'warn');
    } else if (result.status === 422) {
      state.violations = result.body.violations ?? [];
      renderIssues();
      announce('Corrige los errores marcados en rojo antes de importar.', 'error');
    } else if (result.status === 412 && kind === 'linkedin') {
      announce('LinkedIn aún no está configurado. Ejecuta una vez «./proofstack setup» en la terminal y vuelve a pulsar.', 'error');
    } else if (result.status === 404 && kind === 'github') {
      announce(`GitHub no conoce al usuario «${body.account}».`, 'error');
    } else {
      announce(`No se pudo importar: ${result.body?.error ?? result.status}.`, 'error');
    }
  } finally {
    buttons.forEach((b) => { b.disabled = false; });
  }
}

function showImported(kind, body) {
  const source = kind === 'linkedin' ? 'LinkedIn' : 'GitHub';
  $('#imported-title').textContent = body.added.length
    ? `${source}: ${body.added.length} ${body.added.length === 1 ? 'novedad' : 'novedades'}`
    : `${source}: nada nuevo`;
  $('#imported-intro').textContent = body.added.length
    ? (kind === 'github'
      ? 'Repositorios añadidos como proyectos. Completa el problema, la solución y el resultado de cada uno: es lo que los hace valer.'
      : 'Añadido o actualizado desde LinkedIn. Tus proyectos y evidencias no se tocan.')
    : 'Tu perfil ya tenía todo lo que hay ahí.';
  const fill = (list, items) => {
    list.replaceChildren(...items.map((text) => Object.assign(document.createElement('li'), { textContent: text })));
    list.hidden = items.length === 0;
  };
  fill($('#imported-added'), body.added);
  fill($('#imported-left'), body.leftOut ?? []);
  $('#imported-left-title').hidden = !(body.leftOut ?? []).length;
  $('#imported').showModal();
}

$('#import-linkedin').addEventListener('click', () => importFrom('linkedin'));
$('#import-github').addEventListener('click', () => importFrom('github'));

// ------------------------------------------------------------------ preview

function refreshPreview() {
  scheduleDraft();
  const frame = $('#preview-frame');
  const kind = document.querySelector('.preview__tab[aria-selected="true"]')?.dataset.preview ?? 'cv';
  frame.src = `/preview/${kind}/?v=${encodeURIComponent(state.version ?? '')}`;
  frame.title = kind === 'cv' ? 'Vista previa del CV guardado' : 'Vista previa de la web guardada';
  $('#preview-kind').textContent = kind === 'cv' ? 'CV' : 'Web';
}

// The two dots behave as a tablist: click, or arrow keys to move between them.
const previewTabs = [...document.querySelectorAll('.preview__tab')];

function selectPreview(tab) {
  previewTabs.forEach((t) => {
    t.setAttribute('aria-selected', String(t === tab));
    t.tabIndex = t === tab ? 0 : -1;
  });
  refreshPreview();
}

previewTabs.forEach((tab, i) => {
  tab.addEventListener('click', () => selectPreview(tab));
  tab.addEventListener('keydown', (event) => {
    if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return;
    event.preventDefault();
    const next = previewTabs[(i + (event.key === 'ArrowRight' ? 1 : previewTabs.length - 1)) % previewTabs.length];
    next.focus();
    selectPreview(next);
  });
});

$('#save').addEventListener('click', save);
$('#reload').addEventListener('click', reload);
$('#download').addEventListener('click', download);
document.addEventListener('keydown', (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's') {
    e.preventDefault();
    save();
  }
});
window.addEventListener('beforeunload', (e) => {
  if (state.dirty) e.preventDefault();
});

start().catch(() => announce('No se pudo conectar con Studio. ¿Sigue abierta la terminal?', 'error'));

function editorialReview() {
  const advice = [], seen = new Set();
  const doc = state.doc;
  if (!doc) return;
  if ((doc.person?.summary || '').trim().split(/\s+/).length > 70)
    advice.push('El resumen supera las 70 palabras. Prueba a presentar tu especialidad y un resultado en tres frases.');
  const now = new Date();
  const month = now.getFullYear() + '-' + String(now.getMonth() + 1).padStart(2, '0');
  for (const entry of [...(doc.experience ?? []), ...(doc.education ?? [])]) {
    const where = entry.company || entry.institution || entry.title || 'Fechas';
    if (entry.startDate > month || (entry.endDate && entry.startDate > entry.endDate) || (entry.current && entry.endDate))
      advice.push(where + ' · Comprueba el inicio, el fin y si el puesto sigue vigente.');
  }
  for (const study of doc.education ?? []) {
    if (!study.endDate || /^(curso|grado|master|máster|formación|estudios|course|degree)$/i.test(study.title?.trim()))
      advice.push((study.institution || 'Formación') + ' · Indica la especialidad y aclara si los estudios están en curso o terminados.');
  }
  for (const job of doc.experience ?? []) {
    for (const line of job.highlights ?? []) {
      const key = String(line).trim().toLowerCase();
      if (seen.has(key)) advice.push(job.company + ' · Revisa la frase repetida «' + line + '».');
      seen.add(key);
      if (key && (key.split(/\s+/).length < 6 || /^(responsable de|encargad[oa] de|participaci[oó]n en|responsible for|helped with)\b/i.test(key)))
        advice.push(job.company + ' · «' + line + '» ¿Qué hiciste, sobre qué sistema y qué cambió?');
      const metric = key.match(/\d+(?:[.,]\d+)?\s*(?:%|ms\b|usuarios\b|users\b|peticiones\b|endpoints\b|tests\b)/);
      if (metric && !(doc.evidence ?? []).some(e => job.evidence?.includes(e.id) && e.link?.url
          && e.result?.toLowerCase().includes(metric[0])))
        advice.push(job.company + ' · Confirma la fuente de «' + metric[0] + '» y explica cómo mediste el cambio.');
    }
  }
  for (const p of doc.projects ?? []) {
    const result = (doc.evidence ?? []).some(e => p.evidence?.includes(e.id) && e.result && !e.result.includes('TODO'));
    if (!result) advice.push(p.name + ' · ¿Qué resultado puedes documentar en Evidencias?');
  }
  $('#advice').replaceChildren(...(advice.length ? advice : ['Sin sugerencias automáticas.']).map(text => {
    const li = document.createElement('li');
    li.textContent = text;
    return li;
  }));
}
$('#editorial').ontoggle = editorialReview;
function reviewPublication() {
  const doc = state.doc;
  if (!doc) return;
  const person = doc.person ?? {};
  $('#public-contact').textContent = [doc.language || 'en', person.name, person.location, person.email,
    person.phone && 'Atención, hay un teléfono en el YAML'].filter(Boolean).join(' · ');
  $('#public-options').textContent = 'Para repetir los filtros en build usa --hide-web ' + hiddenFields('web') + ' --hide-cv ' + hiddenFields('cv');
  const extras = ['web','cv'].map(dest => 'PROOFSTACK_HIDE_' + dest.toUpperCase() + ' = ' + (hiddenFields(dest).split(',').slice(1).join(',') || '(vacío)'));
  $('#public-options').textContent += '. En Pages configura ' + extras.join(' · ');
  const changed = Object.keys(doc).filter(key => JSON.stringify(doc[key]) !== JSON.stringify(savedProfile?.[key]));
  $('#public-changes').textContent = changed.length ? 'Cambios sin guardar en ' + changed.map(label).join(', ') : 'Perfil guardado';
  const urls = new Set();
  JSON.stringify(doc, (key, value) => { if (key === 'url') urls.add(value); return value; });
  $('#public-links').replaceChildren(...Array.from(urls, url => {
    const li = document.createElement('li');
    li.textContent = url;
    return li;
  }));
}
$('#publication').addEventListener('toggle', reviewPublication);

// A version contains presentation choices only. Never copy a profile into the preference file.
const sectionNames = { profile:'Perfil', skills:'Habilidades', experience:'Experiencia', other:'Otra experiencia',
  projects:'Proyectos', education:'Formación', certifications:'Certificaciones', languages:'Idiomas' };
const fields = ['style','focus','headline','summary','projects','bullets','accent','font','density','margin','dates','evidence','link','qr'];
const versionsKey = 'cv-versions';
let versions, current = 0, timer, generation = 0;
const undo = [], redo = [];
const active = () => versions[current];

function initVersions(doc) {
  if (!versions) {
    const base = {name:'Completo', sections:Object.keys(sectionNames), style:'developer', projects:5, pin:[], exclude:[]};
    versions = JSON.parse(sessionStorage.getItem(versionsKey) || 'null') || [base,
      {...base, name:'Backend', focus:'backend', projects:3, bullets:4,
        sections:'profile experience projects skills education certifications languages other'.split(' ')},
      {...base, name:'Resumido', projects:2, bullets:2, style:'classic',
        sections:'experience projects skills education languages'.split(' ')}];
    for (const area of ['backend','architecture','messaging','data','devops','ai','hardware','leadership','communication'])
      $('#cv-focus').add(new Option(area, area));
  }
  drawVersion(doc);
}

function remember() {
  undo.push(JSON.stringify({versions,current}));
  if (undo.length > 50) undo.shift();
  redo.length = 0;
}
function restore(from, to) {
  if (!from.length) return;
  to.push(JSON.stringify({versions,current}));
  ({versions,current} = JSON.parse(from.pop()));
  changed();
}
function changed(render = true) {
  sessionStorage.setItem(versionsKey, JSON.stringify(versions));
  if (render) drawVersion(state.doc); else compareVersions();
  scheduleDraft();
}
function compareVersions() {
  const other = versions[Number($('#compare-version').value)];
  if (!other) return;
  const labels = {jobs:'Puestos', sections:'Secciones', pin:'Prioridad', exclude:'Excluidos', projects:'Proyectos',
    style:'Diseño', focus:'Área', headline:'Titular', summary:'Resumen', bullets:'Viñetas', accent:'Color', font:'Fuente', margin:'Margen', dates:'Fechas', density:'Espaciado',
    evidence:'Resultado', link:'Enlace'};
  const list = $('#variant-diffs');
  list.replaceChildren();
  for (const [key,label] of Object.entries(labels)) {
    const display = v => Array.isArray(v[key]) ? v[key].map(x => sectionNames[x] ?? x).join(', ') : v[key];
    if (display(active()) === display(other)) continue;
    const li = document.createElement('li');
    li.textContent = label + ' · ' + (display(active()) || '—') + ' → ' + (display(other) || '—');
    list.append(li);
  }
  if (!list.children.length) list.textContent = 'Sin diferencias de configuración';
}
$('#compare-version').onchange = compareVersions;
function drawVersion(doc) {
  const previous = Number($('#compare-version').value);
  const target = previous === current ? (current + 1) % versions.length : previous;
  $('#compare-version').replaceChildren(...versions.map((v,i) => new Option(v.name, i, false, i === target)));
  compareVersions();
  $('#version-list').replaceChildren(...versions.map((v,i) => new Option(v.name, i, false, i === current)));
  const v = active();
  $('#cv-evidence').replaceChildren(new Option('Automático',''),
    ...(doc.evidence || []).filter(e => e.id).map(e => new Option(e.title || e.id, e.id)));
  $('#remove-portrait').hidden = !v.photo;
  for (const field of fields) $('#cv-' + field).value = v[field] ?? '';
  const order = $('#section-order');
  order.replaceChildren();
  const move = (from, to) => {
    if (to < 0 || to >= v.sections.length || from === to) return;
    remember();
    v.sections.splice(to, 0, v.sections.splice(from,1)[0]);
    changed();
    order.children[to].querySelector('input').focus();
  };
  for (const key of new Set([...v.sections, ...Object.keys(sectionNames)])) {
    const row = document.createElement('div'), label = document.createElement('label');
    const box = document.createElement('input'), index = v.sections.indexOf(key);
    box.type = 'checkbox';
    box.checked = index >= 0;
    box.onchange = () => {
      remember();
      if (box.checked) v.sections.push(key); else v.sections.splice(index,1);
      changed();
    };
    label.append(box, ' ' + sectionNames[key]);
    row.append(label);
    if (index >= 0) {
      row.draggable = true;
      row.ondragstart = e => e.dataTransfer.setData('application/x-proofstack', String(index));
      row.ondragover = e => e.preventDefault();
      row.ondrop = e => {
        e.preventDefault();
        const source = e.dataTransfer.getData('application/x-proofstack');
        if (/^[0-7]$/.test(source)) move(Number(source),index);
      };
      for (const [step, text] of [[-1,'Subir'],[1,'Bajar']]) {
        const b = document.createElement('button');
        b.type = 'button'; b.textContent = step < 0 ? '↑' : '↓';
        b.setAttribute('aria-label', text + ' ' + sectionNames[key]);
        b.disabled = index + step < 0 || index + step >= v.sections.length;
        b.onclick = () => move(index, index + step);
        row.append(b);
      }
    }
    order.append(row);
  }
  const top = $('#top-projects');
  const previousTop = Array.from(top.querySelectorAll('select'), el => el.value);
  top.replaceChildren();
  for (let i = 0; i < 3; i++) {
    const row = document.createElement('label'), select = document.createElement('select');
    select.add(new Option('Automático', ''));
    for (const p of doc.projects ?? []) if (p.id) select.add(new Option(p.name || p.id,p.id));
    select.value = previousTop[i] || '';
    select.onchange = () => selectPreview(document.querySelector('[data-preview=site]'));
    row.append('Proyecto ' + (i + 1),select);
    top.append(row);
  }
  const jobs = $('#job-choice');
  jobs.replaceChildren();
  for (const job of doc.experience ?? []) {
    if (!job.id) continue;
    const label = document.createElement('label'), box = document.createElement('input');
    box.type = 'checkbox';
    box.checked = !v.jobs?.length || v.jobs.includes(job.id);
    box.onchange = () => {
      const ids = doc.experience.map(x => x.id).filter(Boolean);
      const selected = new Set(v.jobs?.length ? v.jobs : ids);
      if (box.checked) selected.add(job.id); else selected.delete(job.id);
      if (!selected.size) {
        box.checked = true;
        announce('Para ocultar todos los puestos desactiva las secciones de experiencia.', 'info');
        return;
      }
      remember();
      v.jobs = selected.size === ids.length ? [] : [...selected];
      changed(false);
    };
    label.append(box, ' ' + job.company + ' · ' + job.role);
    jobs.append(label);
  }
  const projects = $('#project-choice');
  projects.replaceChildren();
  for (const p of doc.projects ?? []) {
    if (!p.id) continue;
    const label = document.createElement('label'), select = document.createElement('select');
    for (const [key,title] of [['auto','Automático'],['pin','Priorizar'],['exclude','Excluir']])
      select.add(new Option(title,key,false,key !== 'auto' && v[key].includes(p.id)));
    select.onchange = () => {
      remember();
      for (const k of ['pin','exclude']) v[k] = v[k].filter(id => id !== p.id);
      if (select.value !== 'auto') v[select.value].push(p.id);
      changed(false);
    };
    label.append(p.name || p.id,select);
    projects.append(label);
  }
}
function properties() {
  const v = active();
  return ['sections','pin','exclude','jobs','photo',...fields].filter(k => k === 'sections' || String(v[k] ?? '') !== '')
    .map(k => k + '=' + String(v[k]).replaceAll('\\','\\\\').replace(/\r?\n/g,'\\n')).join('\n') + '\n';
}
for (const key of fields) $('#cv-' + key).oninput = e => {
  remember(); active()[key] = e.target.value; changed(false);
};
$('#version-list').onchange = e => { current = Number(e.target.value); changed(); };
$('#copy-version').onclick = () => {
  remember();
  versions.push({...structuredClone(active()),name:active().name + ' (copia)'});
  current = versions.length - 1; changed();
};
$('#rename-version').onclick = () => {
  const name = prompt('Nombre de la versión', active().name)?.trim();
  if (name) { remember(); active().name = name; changed(); }
};
$('#undo-version').onclick = () => restore(undo,redo);
$('#redo-version').onclick = () => restore(redo,undo);
$('#import-version').onchange = async e => {
  const file = e.target.files[0];
  e.target.value = '';
  if (!file) return;
  if (file.size > 131072) return announce('La configuración supera 128 KiB.', 'error');
  try {
    const data = await file.text();
    const item = { name:file.name.replace(/\.properties$/i,''), sections:Object.keys(sectionNames),
      pin:[], exclude:[], jobs:[], projects:5, style:'developer' };
    for (const line of data.split(/\r?\n/)) {
      if (!line.trim() || /^\s*[#!]/.test(line)) continue;
      const at = line.indexOf('='), key = line.slice(0,at).trim();
      const raw = line.slice(at+1).trim().replace(/\\(\\|n)/g, (_, c) => c === 'n' ? '\n' : '\\');
      if (at < 1) throw Error();
      if (key === 'photo' || fields.includes(key)) item[key] = raw;
      else if (['pin','exclude','sections','jobs'].includes(key)) item[key] = raw.split(',').map(s => s.trim()).filter(Boolean);
      else throw Error();
    }
    if (!item.sections.length || item.sections.some(s => !Object.hasOwn(sectionNames,s))) throw Error();
    remember(); versions.push(item); current = versions.length - 1; changed();
  } catch { announce('Revisa el fichero de versión. Usa una propiedad por línea con clave=valor.', 'error'); }
};
$('#remove-portrait').onclick = () => { remember(); delete active().photo; changed(); };
$('#cv-photo-file').onchange = async event => {
  const file = event.target.files[0], version = active();
  event.target.value = '';
  if (!file) return;
  if (file.size > 5000000 || !['image/png','image/jpeg','image/webp'].includes(file.type))
    return announce('Selecciona una imagen PNG, JPEG o WebP de hasta 5 MB.', 'error');
  try {
    const bitmap = await createImageBitmap(file);
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 256;
    const context = canvas.getContext('2d');
    const side = Math.min(bitmap.width, bitmap.height);
    context.fillStyle = '#fff';
    context.fillRect(0,0,256,256);
    context.drawImage(bitmap,(bitmap.width-side)/2,(bitmap.height-side)/2,side,side,0,0,256,256);
    bitmap.close();
    if (version !== active()) return;
    remember(); version.photo = canvas.toDataURL('image/jpeg',.84).split(',')[1]; changed();
  } catch { announce('No se pudo preparar la foto. Prueba otra imagen.', 'error'); }
};
$('#export-version').onclick = () => {
  const a = document.createElement('a');
  a.download = active().name + '.properties';
  a.href = URL.createObjectURL(new Blob([properties()], {type:'text/plain;charset=utf-8'}));
  a.click(); setTimeout(() => URL.revokeObjectURL(a.href),1000);
};
$('#variants').ontoggle = () => { if (state.doc) drawVersion(state.doc); };
$('#portfolio-theme').onchange = () => {
  selectPreview(document.querySelector('[data-preview=site]'));
};
function scheduleDraft() {
  if (!versions || !state.doc) return;
  refreshRepositories();
  suggestFeatured();
  clearTimeout(timer);
  $("#manifest").replaceChildren();
  const request = ++generation;
  if (jobText) {
    $('#job-rows').replaceChildren();
    $('#job-status').textContent = 'Esperando una versión válida del CV…';
  }
  $('#pdf-review').close();
  $('#draft-downloads').hidden = true;
  timer = setTimeout(async () => {
    const featured = Array.from($('#top-projects').querySelectorAll('select'), el => el.value).filter(Boolean);
    const response = await api('/api/draft', {method:'POST', headers:{'Content-Type':'application/json'},
      body:JSON.stringify({document:state.doc,offer:jobText,options:properties() + "hideWeb=" + hiddenFields('web') + "\nhideCv=" + hiddenFields('cv') + "\ntheme=" + $("#portfolio-theme").value + "\nfeatured=" + featured.join(',')})}).catch(() => null);
    if (request !== generation || response?.status === 404) return;
    if (response?.status !== 200) {
      $('#draft-note').textContent = 'Vista sin actualizar. ' + (response?.body?.error || 'Revisa la conexión.');
      return;
    }
    if (jobText) renderJobRows(response.body);
    const url = response.body.url, site = $('#preview-kind').textContent === 'Web';
    $('#preview-frame').src = url + (site ? 'index.html' : 'cv/cv.html');
    $('#preview-frame').title = 'Vista previa del borrador';
    $('#draft-note').textContent = active().name + (state.dirty ? ' · Borrador sin guardar' : ' · Perfil guardado');
    $('#review-pdf').dataset.key = response.body.key;
    $('#draft-print').href = url + 'cv/cv.html';
    $('#manifest').replaceChildren(...response.body.files.map(path => {
      const row = document.createElement('li'); row.textContent = path; return row;
    }));
    $('#draft-site').href = url + 'portfolio.zip';
    $('#draft-word').href = url + 'cv/cv.docx';
    $('#draft-md').href = url + 'cv/cv.md';
    $('#draft-downloads').hidden = false;
  },350);
}

const reviewDialog = $('#pdf-review');
let reviewUrl, reviewRequest = 0;
$('#review-close').onclick = () => reviewDialog.close();
reviewDialog.onclose = () => {
  reviewRequest++;
  if (reviewUrl) URL.revokeObjectURL(reviewUrl);
  $('#review-download').removeAttribute('href');
  $('#review-limit').onchange = null;
  for (const id of ['images', 'text', 'word', 'issues']) $('#review-' + id).replaceChildren();
};
$('#review-pdf').onclick = async () => {
  const request = ++reviewRequest;
  $('#review-body').hidden = true;
  $('#review-status').textContent = 'Imprimiendo el borrador y leyendo los documentos en este equipo…';
  reviewDialog.showModal();
  const response = await api('/api/draft/pdf', {
    method: 'POST', headers: {'Content-Type':'application/json'},
    body: JSON.stringify({key: $('#review-pdf').dataset.key})
  }).catch(() => null);
  if (!reviewDialog.open || request !== reviewRequest) return;
  if (response?.status !== 200) {
    $('#review-status').textContent = response?.body?.error || 'No se pudo revisar el documento. Prueba Imprimir / PDF.';
    return;
  }
  const {pdf, pages, images, word, issues} = response.body;
  const bytes = Uint8Array.from(atob(pdf), c => c.charCodeAt(0));
  reviewUrl = URL.createObjectURL(new Blob([bytes], {type:'application/pdf'}));
  $('#review-download').href = reviewUrl;
  $('#review-text').textContent = pages.map((text, i) => 'Página ' + (i + 1) + '\n' + text).join('\n\n');
  $('#review-word').textContent = word;
  $('#review-status').textContent = issues.length ? 'Avisos de lectura · ' + issues.length : 'PDF y Word sin diferencias detectadas en la revisión.';
  for (const issue of issues) {
    const row = document.createElement('li');
    row.textContent = issue;
    $('#review-issues').append(row);
  }
  const limit = $('#review-limit');
  limit.onchange = () => {
    $('#review-count').textContent = (pages.length === 1 ? '1 página.' : pages.length + ' páginas.')
      + (pages.length > Number(limit.value) ? ' Supera el objetivo. Prueba a reducir viñetas o proyectos. Se conserva todo el contenido.' : ' Dentro del objetivo.')
      + (images.length < pages.length ? ' Vista previa de las seis primeras páginas.' : '');
  };
  limit.onchange();
  images.forEach((data, i) => {
    const img = document.createElement('img');
    img.src = 'data:image/png;base64,' + data;
    img.alt = 'Página ' + (i + 1) + ' de ' + pages.length;
    $('#review-images').append(img);
  });
  $('#review-body').hidden = false;
};

function refreshRepositories() {
  const qr = $('#cv-qr');
  const contactLinks = (state.doc.person?.links ?? []).filter(l => l.label && l.url?.startsWith('https://'));
  qr.replaceChildren(new Option('Sin QR',''), ...contactLinks.map(l => new Option(l.label,l.label)));
  if (active().qr && !contactLinks.some(l => l.label === active().qr)) qr.add(new Option('Revisar · ' + active().qr, active().qr));
  qr.value = active().qr || '';
  const select = $('#inspect-repo');
  const previous = select.value;
  const repos = new Set();
  for (const project of state.doc.projects ?? []) {
    for (const link of project.links ?? []) {
      const match = /^https:\/\/github\.com\/([a-z0-9-]+\/[a-z0-9_.-]+)\/?$/i.exec(link.url ?? '');
      if (match) repos.add(match[1].replace(/\.git$/i, ''));
    }
  }
  select.replaceChildren(...Array.from(repos, repo => new Option(repo, repo)));
  if (repos.has(previous)) select.value = previous;
  if (!repos.size || previous !== select.value) select.onchange();
}

$('#inspect-repo').onchange = () => {
  const empty = !$('#inspect-repo').value;
  $('#inspect-start').disabled = empty;
  $('#inspect-result').replaceChildren();
  $('#inspect-status').textContent = empty ? 'Añade un enlace de GitHub a un proyecto o importa tus repositorios.' : '';
};
$('#inspect-start').onclick = async () => {
  const selected = $('#inspect-repo').value;
  if (!selected) return;
  const [owner, repo] = selected.split('/');
  const button = $('#inspect-start'), status = $('#inspect-status'), panel = $('#inspect-result');
  panel.replaceChildren();
  button.disabled = true;
  status.textContent = 'Consultando ' + selected + '…';
  const response = await api('/api/github/inspect', {method:'POST', headers:{'Content-Type':'application/json'},
    body:JSON.stringify({owner, repo})}).catch(() => null);
  if ($('#inspect-repo').value !== selected) return;
  button.disabled = false;
  if (response?.status !== 200) {
    status.textContent = response?.body?.error || 'No se pudo consultar el repositorio.';
    return;
  }
  const report = response.body;
  inspectedRepos.set(selected, report);
  suggestFeatured();
  status.textContent = selected + (report.partial ? ' · Análisis parcial por límite de tamaño o archivos.' : ' · Análisis terminado.');
  const link = document.createElement('a');
  link.href = 'https://github.com/' + selected + '/tree/' + report.revision;
  link.target = '_blank';
  link.rel = 'noopener noreferrer';
  link.textContent = 'Ver revisión ' + report.revision.slice(0, 10) + ' · ID ' + report.id;
  panel.append(link);
  function note(text) {
    const row = document.createElement('p');
    row.textContent = text;
    panel.append(row);
  }
  if (report.fork) note('Es un fork. Identifica los cambios que hiciste tú y enlaza tus contribuciones.');
  if (report.intro) note('Extracto del README · ' + report.intro);
  if (report.languages.length) note('Lenguajes según GitHub · ' + report.languages.join(', '));
  if (report.release) note('Última versión publicada · ' + report.release);
  if (report.homepage) note('Web declarada · ' + report.homepage);
  if (report.signals.length) note('Menciones en manifiestos · ' + report.signals.join(', '));
  if (report.files.length) note('Archivos y carpetas · ' + report.files.join(', '));
  note('Una dependencia no demuestra dominio y la presencia de pruebas no indica que hayan pasado. Describe tu aportación y enlaza un resultado comprobable.');
};

// Session-only evidence. Never infer authorship from repository ownership or popularity.
const inspectedRepos = new Map();
function suggestFeatured() {
  const target = $('#featured-list');
  const slots = Array.from($('#top-projects').querySelectorAll('select'));
  const selected = slots.map(slot => slot.value).filter(Boolean);
  const projects = state.doc.projects ?? [];
  const pinned = selected.length ? selected : projects.filter(p => p.featured).slice(0, 3).map(p => p.id);
  const focus = active().focus;
  const usable = text => text?.trim() && !text.includes('TODO');
  const proposals = [];
  for (const project of projects) {
    if (!project.id || pinned.includes(project.id) || !usable(project.summary)) continue;
    const evidence = (state.doc.evidence ?? []).filter(e => project.evidence?.includes(e.id));
    const links = project.links ?? [];
    const reports = links.map(link => inspectedRepos.get((link.url || '').replace(/^https:\/\/github\.com\//i, '').replace(/\/$/, '').replace(/\.git$/i, ''))).filter(Boolean);
    const reasons = [];
    let score = 0;
    function reason(weight, text) { score += weight; reasons.push(text); }
    if (focus && project.areas?.includes(focus)) reason(5, 'área ' + focus);
    if (usable(project.showcase?.contribution) || evidence.some(e => usable(e.action))) reason(4, 'aportación descrita');
    if (evidence.some(e => usable(e.result))) reason(4, 'resultado documentado');
    if (usable(project.problem) && usable(project.solution)) reason(2, 'problema y solución');
    if (links.some(l => /demo|live/i.test(l.label) && l.url)) reason(2, 'enlace de demo');
    if (links.some(l => /docs|documentaci[oó]n|readme/i.test(l.label) && l.url)
        || reports.some(r => r.files.some(f => /^readme\b|^docs\//i.test(f)))) reason(1, 'documentación');
    if (score) proposals.push({project, score, reasons});
  }
  target.replaceChildren();
  for (const {project, reasons} of proposals.sort((a,b) => b.score - a.score).slice(0, 3)) {
    const row = document.createElement('li');
    row.textContent = (project.name || project.id) + ' · ' + reasons.join(', ') + ' ';
    if (pinned.length < 3) {
      const add = document.createElement('button');
      add.type = 'button';
      add.className = 'btn';
      add.textContent = 'Añadir a portada';
      add.setAttribute('aria-label', 'Añadir a portada ' + (project.name || project.id));
      add.onclick = () => {
        if (!selected.length) pinned.forEach((id, i) => { slots[i].value = id; });
        slots.find(slot => !slot.value).value = project.id;
        selectPreview(document.querySelector('[data-preview=site]'));
      };
      row.append(add);
    }
    target.append(row);
  }
  $('#featured-note').textContent = pinned.length >= 3 ? 'Ya hay tres proyectos elegidos. Puedes sustituirlos en los selectores.'
    : proposals.length ? '' : 'Añade resultados o describe cómo resolviste el problema para obtener sugerencias.';
}

let jobText = '';
const priorities = new Map();
function clearOffer() {
  jobText = '';
  priorities.clear();
  $('#job-rows').replaceChildren();
  $('#job-status').textContent = '';
  scheduleDraft();
}
$('#job-text').oninput = () => { if (jobText) clearOffer(); };
$('#job-clear').onclick = () => { $('#job-text').value = ''; clearOffer(); };
$('#job-check').onclick = () => {
  jobText = $('#job-text').value.trim();
  if (!jobText) { $('#job-status').textContent = 'Pega una oferta para comparar.'; return; }
  scheduleDraft();
};
function renderJobRows({review = [], offerError}) {
  const panel = $('#job-rows');
  panel.replaceChildren();
  $('#job-status').textContent = offerError || (review.length
    ? 'Requisitos revisados · ' + review.length + '. La ubicación indica sección y línea del Markdown.'
    : 'No se detectaron términos relevantes. Prueba a indicar tecnologías o idiomas.');
  for (const item of review) {
    const row = document.createElement('section');
    const heading = document.createElement('h3');
    heading.textContent = item.term + ' · ' + item.status;
    const select = document.createElement('select');
    select.setAttribute('aria-label','Prioridad de ' + item.term);
    for (const [value,name] of [['required','Obligatorio'],['preferred','Deseable'],['unspecified','Sin especificar']])
      select.add(new Option(name,value));
    select.value = priorities.get(item.term) || item.priority;
    select.onchange = () => {
      priorities.set(item.term,select.value);
      row.dataset.priority = select.value;
      sortRows();
      select.focus();
    };
    row.append(heading,select);
    for (const text of ['Fuente · ' + item.source, 'CV · ' + item.location, item.proposal]) {
      const p = document.createElement('p'); p.textContent = text; row.append(p);
    }
    const action = document.createElement('button');
    action.className = 'btn'; action.type = 'button';
    if (item.projectId && !active().pin.includes(item.projectId)) {
      const project = state.doc.projects.find(p => p.id === item.projectId);
      action.textContent = 'Priorizar ' + project.name;
      action.onclick = () => {
        remember();
        const v = active();
        v.exclude = v.exclude.filter(id => id !== project.id);
        v.pin.unshift(project.id);
        if (!v.sections.includes('projects')) v.sections.push('projects');
        changed();
      };
    } else {
      action.textContent = 'Revisar en el perfil';
      action.onclick = () => show(/[abc][12]$/.test(item.term) ? 'languages' : 'evidence');
    }
    row.append(action);
    row.dataset.priority = select.value;
    panel.append(row);
  }
  const rank = {required:0,preferred:1,unspecified:2};
  function sortRows() {
    panel.append(...Array.from(panel.children).sort((a,b) => rank[a.dataset.priority]-rank[b.dataset.priority]));
  }
  sortRows();
}

let reuseGeneration = 0;
$('#reuse-clear').onclick = () => {
  reuseGeneration++;
  $('#reuse-preview').value = '';
  $('#reuse-status').textContent = '';
};
$('#reuse-file').onchange = async event => {
  const file = event.target.files[0];
  event.target.value = '';
  if (!file) return;
  $('#reuse-clear').click();
  const request = reuseGeneration;
  const status = $('#reuse-status');
  const word = /\.docx$/i.test(file.name);
  if (!(word || /\.(md|markdown)$/i.test(file.name)) || file.size > (word ? 650000 : 100000)) {
    status.textContent = 'Elige un DOCX de hasta 650 kB o un Markdown de hasta 100 kB.';
    return;
  }
  status.textContent = 'Leyendo el documento en este equipo…';
  try {
    let text;
    if (word) {
      const bytes = new Uint8Array(await file.arrayBuffer());
      let raw = '';
      for (let i=0; i<bytes.length; i+=8192) raw += String.fromCharCode(...bytes.subarray(i,i+8192));
      const response = await api('/api/draft/word', {method:'POST', headers:{'Content-Type':'application/json'},
        body: JSON.stringify({docx:btoa(raw)})});
      if (response.status !== 200) throw Error();
      text = response.body.text;
    } else text = await file.text();
    if (request !== reuseGeneration) return;
    $('#reuse-preview').value = text;
    status.textContent = 'Selecciona el texto que quieras reutilizar en la versión activa.';
  } catch {
    if (request === reuseGeneration) status.textContent = 'No se pudo leer el documento. Prueba con Markdown.';
  }
};
for (const key of ['headline','summary']) $('#reuse-' + key).onclick = () => {
  const area = $('#reuse-preview');
  const text = area.value.slice(area.selectionStart,area.selectionEnd).trim().replace(/\s+/g,' ');
  if (!text || text.length > (key === 'headline' ? 180 : 1600)) {
    $('#reuse-status').textContent = 'Selecciona un fragmento breve antes de aplicarlo.';
    return;
  }
  remember(); active()[key] = text; changed();
  $('#reuse-status').textContent = 'Aplicado a la versión activa. Puedes deshacer el cambio.';
};

function hiddenFields(destination) {
  return ['phone', ...Array.from($('#hide-' + destination).querySelectorAll('input:checked'), el => el.value)].join(',');
}
for (const dest of ['web','cv']) {
  const box = $('#hide-' + dest);
  box.append(dest === 'web' ? 'Web' : 'CV público');
  for (const field of ['email','location','links',...(dest === 'web' ? ['message'] : [])]) {
    const row = document.createElement('label');
    const check = document.createElement('input');
    check.type = 'checkbox'; check.value = field;
    check.setAttribute('aria-label','Ocultar ' + label(field === 'message' ? 'contactMessage' : field) + ' en ' + dest);
    check.onchange = () => { reviewPublication(); scheduleDraft(); };
    row.append(check,' ' + label(field === 'message' ? 'contactMessage' : field));
    box.append(row);
  }
}
