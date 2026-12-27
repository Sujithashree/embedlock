const app = document.querySelector('#app');
const tokenKey = 'embedlock.token';

function readStoredRoles() {
  try {
    const roles = JSON.parse(localStorage.getItem('embedlock.roles') || '[]');
    return Array.isArray(roles)
      ? roles.filter((role) => ['ADMIN', 'EDITOR', 'READER'].includes(role))
      : [];
  } catch {
    return [];
  }
}

const state = {
  token: localStorage.getItem(tokenKey),
  email: localStorage.getItem('embedlock.email') || '',
  roles: readStoredRoles(),
  page: 'overview',
  documents: [],
  audit: [],
  permissionAudit: [],
  permissionDocumentId: null,
  uploadProgress: null,
  uploadResults: [],
  question: '',
  answer: null,
  busy: false,
  notice: '',
  noticeType: 'error',
  health: 'checking',
  filter: '',
};

const paths = {
  shield: '<path d="M12 3 20 6v5.5c0 5.1-3.4 8.9-8 10.9-4.6-2-8-5.8-8-10.9V6l8-3Z"/><path d="m8.7 12 2.1 2.1 4.6-4.8"/>',
  grid: '<rect x="3.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="3.5" width="7" height="7" rx="1.5"/><rect x="3.5" y="13.5" width="7" height="7" rx="1.5"/><rect x="13.5" y="13.5" width="7" height="7" rx="1.5"/>',
  spark: '<path d="m12 3 1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8L12 3Z"/><path d="m19 14 .9 2.1L22 17l-2.1.9L19 20l-.9-2.1L16 17l2.1-.9L19 14Z"/>',
  file: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8Z"/><path d="M14 2v6h6M8 13h8M8 17h8"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3.5 2"/>',
  search: '<circle cx="10.8" cy="10.8" r="6.8"/><path d="m16 16 4 4"/>',
  arrow: '<path d="M5 12h14M13 6l6 6-6 6"/>',
  upload: '<path d="M12 16V4m-5 5 5-5 5 5"/><path d="M4 16v3a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-3"/>',
  logout: '<path d="M10 17l5-5-5-5M15 12H3"/><path d="M12 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-6"/>',
  lock: '<rect x="4" y="10" width="16" height="11" rx="2"/><path d="M8 10V7a4 4 0 1 1 8 0v3"/>',
  users: '<path d="M16 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="10" cy="7" r="4"/><path d="M20 8v6m3-3h-6"/>',
  check: '<path d="m5 12 4 4L19 6"/>',
  close: '<path d="m18 6-12 12M6 6l12 12"/>',
};

function icon(name, extra = '') {
  return `<svg class="icon ${extra}" viewBox="0 0 24 24" aria-hidden="true">${paths[name] || paths.file}</svg>`;
}

function escapeHtml(value = '') {
  return String(value).replace(/[&<>"']/g, (char) => ({
    '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;',
  })[char]);
}

function dateLabel(value) {
  if (!value) return 'Just now';
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return 'Unknown date';
  return new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', year: 'numeric' }).format(date);
}

function titleCase(value = '') {
  return value.charAt(0) + value.slice(1).toLowerCase();
}

function roleChips(roles = []) {
  return roles.map((role) => `<span class="chip ${role.toLowerCase()}">${escapeHtml(titleCase(role))}</span>`).join(' ');
}

async function api(path, { method = 'GET', body, authenticated = true } = {}) {
  const headers = {};
  if (authenticated && state.token) headers.Authorization = `Bearer ${state.token}`;
  if (body && !(body instanceof FormData)) headers['Content-Type'] = 'application/json';
  const response = await fetch(path, {
    method,
    headers,
    body: body instanceof FormData ? body : body ? JSON.stringify(body) : undefined,
  });
  const data = response.status === 204 ? null : await response.json().catch(() => null);
  if (response.status === 401 && authenticated) {
    logout(false);
    throw new Error('Your session has expired. Sign in again.');
  }
  if (!response.ok) throw new Error(data?.message || `Request failed (${response.status}).`);
  return data;
}

function setNotice(message, type = 'error') {
  state.notice = message;
  state.noticeType = type;
  render();
}

function brand() {
  return `<div class="brand"><span class="brand-mark">${icon('shield')}</span><span>embedlock</span></div>`;
}

function loginView() {
  return `<main class="login-page">
    <section class="login-art">
      ${brand()}
      <div class="art-copy">
        <div class="eyebrow">Private knowledge, made useful</div>
        <h1>Your team’s<br>answers are <em>in here.</em></h1>
        <p>Ask clear questions across your team’s documents. Every answer stays grounded in the information your role can access.</p>
      </div>
      <div class="art-foot">Secure document intelligence for your workspace</div>
    </section>
    <section class="login-side">
      <form class="login-card" id="login-form">
        <div class="kicker">Welcome to EmbedLock</div>
        <h2>Sign in to your workspace</h2>
        <p>Use your workspace account to search and manage your team’s knowledge.</p>
        ${state.notice ? `<div class="notice ${state.noticeType}" role="alert">${escapeHtml(state.notice)}</div>` : ''}
        <div class="field"><label for="email">Email address</label><input id="email" name="email" type="email" autocomplete="username" placeholder="you@company.com" required value="${escapeHtml(document.querySelector('#email')?.value || '')}"></div>
        <div class="field"><label for="password">Password</label><input id="password" name="password" type="password" autocomplete="current-password" placeholder="Enter your password" required></div>
        <button class="button full" type="submit" ${state.busy ? 'disabled' : ''}>${state.busy ? 'Signing in…' : `Sign in ${icon('arrow')}`}</button>
        <div class="demo-note">${icon('lock')}<span><strong>Local demo access</strong>See the README for the account email and configured demo password.</span></div>
      </form>
    </section>
  </main>`;
}

const navItems = [
  ['overview', 'Overview', 'grid'],
  ['ask', 'Ask documents', 'spark'],
  ['documents', 'Documents', 'file'],
  ['audit', 'Query history', 'clock'],
  ['account', 'My account', 'lock'],
];

function nav() {
  const items = [...navItems];
  if (state.roles.includes('ADMIN')) items.push(['users', 'People', 'users']);
  return `<aside class="sidebar"><div class="nav-label">Workspace</div><nav class="nav" aria-label="Workspace navigation">${items.map(([id, label, glyph]) => `<button type="button" data-page="${id}" class="${state.page === id ? 'active' : ''}">${icon(glyph)}${label}</button>`).join('')}</nav><div class="side-callout">${icon('lock')}<strong>Your access stays yours</strong><p>Answers only use documents visible to your account role.</p></div></aside>`;
}

function shell(content) {
  const identity = state.email || 'Workspace member';
  const initials = identity.split('@')[0].split(/[._-]/).map((part) => part[0]).join('').slice(0, 2).toUpperCase();
  const roleLabel = state.roles.map(titleCase).join(' · ') || 'Member';
  return `<div class="app">
    <header class="topbar">${brand()}<div class="top-actions"><div class="health ${state.health === 'up' ? '' : 'down'}"><span class="health-dot"></span>${state.health === 'up' ? 'Workspace connected' : state.health === 'checking' ? 'Checking connection' : 'Connection issue'}</div><div class="user-menu"><span class="avatar">${escapeHtml(initials)}</span><span class="user-name">${escapeHtml(identity)}<small class="user-role">${escapeHtml(roleLabel)}</small></span><button class="icon-button" type="button" data-action="logout" aria-label="Sign out" title="Sign out">${icon('logout')}</button></div></div></header>
    <div class="app-shell">${nav()}<main class="main">${content}</main></div>
    ${state.notice ? `<div class="toast" role="status">${escapeHtml(state.notice)}</div>` : ''}
  </div>`;
}

function heading(kicker, title, subtitle, right = '') {
  return `<div class="page-heading ${right ? 'with-search' : ''}"><div><div class="kicker">${kicker}</div><h1>${title}</h1><p>${subtitle}</p></div>${right}</div>`;
}

function emptyState(glyph, title, copy) {
  return `<div class="empty-state"><span class="empty-icon">${icon(glyph)}</span><strong>${title}</strong><p>${copy}</p></div>`;
}

function docRows(docs) {
  if (!docs.length) return `<div class="activity-empty">No documents yet. Upload your first file to get started.</div>`;
  return docs.slice(0, 5).map((doc) => `<div class="doc-row"><div class="doc-main"><span class="file-icon">${icon('file')}</span><div style="min-width:0"><div class="doc-title" title="${escapeHtml(doc.title)}">${escapeHtml(doc.title)}</div><div class="doc-meta">${Number(doc.chunkCount) || 0} chunks · Added ${dateLabel(doc.createdAt)}</div></div></div><div class="chips">${roleChips(doc.allowedRoles || [])}</div></div>`).join('');
}

function recentRows(rows) {
  if (!rows.length) return `<div class="activity-empty">Your recent questions will appear here.</div>`;
  return rows.slice(0, 4).map((entry) => `<div class="audit-row"><div class="doc-main"><span class="stat-icon">${icon('spark')}</span><div class="audit-query">${escapeHtml(entry.query)}</div></div><span class="status ${entry.status === 'FAILED' ? 'failed' : entry.status === 'PROCESSING' ? 'processing' : ''}">${escapeHtml(titleCase(entry.status))}</span></div>`).join('');
}

function overviewView() {
  const successCount = state.audit.filter((item) => item.status === 'SUCCEEDED').length;
  return `${heading('Workspace overview', 'Good to see you.', 'Your team’s knowledge, in one secure place.')}
    <section class="stats">
      <article class="stat-card"><div class="stat-top">Accessible documents<span class="stat-icon">${icon('file')}</span></div><div class="stat-value">${state.documents.length}</div><div class="stat-foot">Visible to your workspace role</div></article>
      <article class="stat-card"><div class="stat-top">Questions asked<span class="stat-icon">${icon('spark')}</span></div><div class="stat-value">${state.audit.length}</div><div class="stat-foot">Recent activity in your audit log</div></article>
      <article class="stat-card"><div class="stat-top">Answered successfully<span class="stat-icon">${icon('check')}</span></div><div class="stat-value">${successCount}</div><div class="stat-foot">Grounded answers with sources</div></article>
    </section>
    <div class="dashboard-grid"><section class="panel"><div class="panel-heading"><h2>Recently added documents</h2><button class="text-link" type="button" data-page="documents">View all →</button></div>${docRows(state.documents)}</section>
      <div class="quick-ask"><h2>Find the answer in your docs.</h2><p>Ask a question and get a clear response with references to the source material.</p><button class="button" type="button" data-page="ask">Ask a question ${icon('arrow')}</button></div>
      <section class="panel"><div class="panel-heading"><h2>Recent activity</h2><button class="text-link" type="button" data-page="audit">View history →</button></div>${recentRows(state.audit)}</section>
      <section class="panel"><div class="panel-heading"><h2>Access controls</h2></div><div class="doc-row"><div class="doc-main"><span class="stat-icon">${icon('lock')}</span><div><div class="doc-title">Role-aware retrieval</div><div class="doc-meta">Search results follow your access permissions.</div></div></div></div><div class="chips">${roleChips(state.roles)}</div></section>
    </div>`;
}

function documentsView() {
  const needle = state.filter.trim().toLowerCase();
  const docs = state.documents.filter((doc) => doc.title.toLowerCase().includes(needle));
  const canManage = state.roles.includes('ADMIN');
  const canDelete = state.roles.includes('ADMIN') || state.roles.includes('EDITOR');
  const hasActions = canManage || canDelete;
  const rows = docs.map((doc) => `<tr><td><strong>${escapeHtml(doc.title)}</strong></td><td>${Number(doc.chunkCount) || 0}</td><td><div class="chips">${roleChips(doc.allowedRoles || [])}</div></td><td>${dateLabel(doc.createdAt)}</td>${hasActions ? `<td class="row-actions">${canManage ? `<button type="button" class="text-link" data-permission-id="${escapeHtml(doc.id)}">Edit access</button>` : ''}${canDelete ? `<button type="button" class="text-link danger-link" data-delete-id="${escapeHtml(doc.id)}" ${state.busy ? 'disabled' : ''}>Delete</button>` : ''}</td>` : ''}</tr>`).join('');
  const selectedDocument = state.documents.find((doc) => doc.id === state.permissionDocumentId);
  const uploadFeedback = state.uploadProgress
    ? `<div class="upload-feedback" role="status">Uploading ${state.uploadProgress.current} of ${state.uploadProgress.total}: ${escapeHtml(state.uploadProgress.fileName)}</div>`
    : state.uploadResults.length
      ? `<ul class="upload-results" aria-label="Batch upload results">${state.uploadResults.map((result) => `<li class="${result.ok ? 'upload-ok' : 'upload-failed'}"><strong>${escapeHtml(result.name)}</strong><span>${escapeHtml(result.message)}</span></li>`).join('')}</ul>`
      : '';
  const permissionDialog = canManage && selectedDocument ? `<div class="modal-backdrop" role="presentation"><section class="modal-card" role="dialog" aria-modal="true" aria-labelledby="permission-title"><div class="panel-heading"><div><div class="kicker">Access control</div><h2 id="permission-title">Update document access</h2></div><button type="button" class="icon-button" data-action="close-permissions" aria-label="Close">${icon('close')}</button></div><p class="modal-copy">Changes apply to all existing chunks immediately. No re-upload or re-embedding is needed.</p><form id="permissions-form"><input type="hidden" name="documentId" value="${escapeHtml(selectedDocument.id)}"><div class="doc-title modal-document">${escapeHtml(selectedDocument.title)}</div><div class="field"><label>Allowed roles</label><div class="role-select">${['READER', 'EDITOR', 'ADMIN'].map((role) => `<label class="role-option"><input type="checkbox" name="allowedRoles" value="${role}" ${(selectedDocument.allowedRoles || []).includes(role) ? 'checked' : ''}> ${titleCase(role)}</label>`).join('')}</div></div><div class="modal-actions"><button type="button" class="button secondary" data-action="close-permissions">Cancel</button><button type="submit" class="button" ${state.busy ? 'disabled' : ''}>${state.busy ? 'Updating…' : 'Save access'}</button></div></form></section></div>` : '';
  return `${heading('Knowledge base', 'Documents', 'Upload text and Markdown files your team can securely search.', `<label class="search-wrap">${icon('search')}<input class="search-input" id="doc-search" type="search" placeholder="Search documents" value="${escapeHtml(state.filter)}" aria-label="Search documents"></label>`)}
    <div class="upload-grid"><section class="panel"><div class="panel-heading"><h2>Add documents</h2></div><form id="upload-form"><div class="dropzone">${icon('upload', 'empty-icon')}<strong>Choose text or Markdown files</strong><p>UTF-8 .txt or .md · Maximum size 5 MiB each</p><input type="file" name="file" accept=".txt,.md,text/plain,text/markdown" multiple required ${state.busy ? 'disabled' : ''}></div><div class="field" style="margin-top:18px"><label>Who can access these documents?</label><div class="role-select"><label class="role-option"><input type="checkbox" name="allowedRoles" value="READER" checked> Reader</label><label class="role-option"><input type="checkbox" name="allowedRoles" value="EDITOR"> Editor</label><label class="role-option"><input type="checkbox" name="allowedRoles" value="ADMIN"> Admin</label></div></div><button class="button" type="submit" ${state.busy ? 'disabled' : ''}>${icon('upload')}${state.busy ? 'Uploading…' : 'Upload selected files'}</button>${uploadFeedback}</form></section>
    <section class="panel"><div class="panel-heading"><h2>How access works</h2></div><div class="doc-row"><div class="doc-main"><span class="stat-icon">${icon('lock')}</span><div><div class="doc-title">Private by default</div><div class="doc-meta">Documents are only returned to people whose role is allowed.</div></div></div></div><p class="muted" style="font-size:10px;line-height:1.7">Choose one or more roles for each upload. Search applies these permissions inside PostgreSQL before document text is sent to the model provider.</p></section></div>
    <section class="panel" style="margin-top:16px"><div class="panel-heading"><h2>Your accessible documents <span class="muted">(${docs.length})</span></h2></div>${docs.length ? `<div class="table-wrap"><table><thead><tr><th>Document</th><th>Chunks</th><th>Allowed roles</th><th>Added</th>${hasActions ? '<th>Actions</th>' : ''}</tr></thead><tbody>${rows}</tbody></table></div>` : emptyState('file', needle ? 'No matching documents' : 'Your library is ready', needle ? 'Try a different search term.' : 'Upload a .txt or .md file to start building your knowledge base.')}</section>${permissionDialog}`;
}

function sourceCards(sources = []) {
  if (!sources.length) return '';
  return `<section><div class="panel-heading"><h2>Sources used</h2><span class="muted" style="font-size:10px">${sources.length} excerpt${sources.length === 1 ? '' : 's'}</span></div><div class="sources">${sources.map((source) => `<article class="source"><div class="source-title"><span>${escapeHtml(source.title)} · chunk ${Number(source.chunkIndex) + 1}</span><span class="score">${Math.round(Math.max(0, Math.min(1, Number(source.score))) * 100)}% match</span></div><div class="source-content">${escapeHtml(source.content)}</div></article>`).join('')}</div></section>`;
}

function askView() {
  const answer = state.answer ? `<section class="panel answer-card"><div class="answer-label">${icon('spark')} Answer</div><div class="answer-body">${escapeHtml(state.answer.answer)}</div>${sourceCards(state.answer.sources || [])}</section>` : '';
  return `<div class="ask-layout">${heading('Ask your knowledge base', 'What do you need to know?', 'Answers are grounded in documents your role can access.')}
    <section class="ask-intro"><h2>Get to the useful part, faster.</h2><p>Ask a specific question. EmbedLock searches your accessible documents and returns relevant excerpts with the answer.</p></section>
    <form class="panel" id="ask-form"><div class="field"><label for="question">Your question</label><textarea id="question" name="question" rows="3" maxlength="4000" required placeholder="For example: What is our process for onboarding a new customer?">${escapeHtml(state.question)}</textarea></div><div style="display:flex;justify-content:space-between;align-items:center;gap:10px"><span class="muted" style="font-size:10px">Up to 4,000 characters</span><button class="button" type="submit" ${state.busy ? 'disabled' : ''}>${icon('spark')}${state.busy ? 'Searching…' : 'Ask EmbedLock'}</button></div></form>${answer}</div>`;
}

function auditView() {
  const rows = state.audit.map((entry) => `<tr><td><div class="audit-query">${escapeHtml(entry.query)}</div>${entry.errorCode ? `<div class="doc-meta">${escapeHtml(entry.errorCode)}</div>` : ''}</td><td><span class="status ${entry.status === 'FAILED' ? 'failed' : entry.status === 'PROCESSING' ? 'processing' : ''}">${escapeHtml(titleCase(entry.status))}</span></td><td>${(entry.sourceDocumentIds || []).length}</td><td>${dateLabel(entry.createdAt)}</td></tr>`).join('');
  const permissionRows = (state.permissionAudit || []).map((change) => `<tr><td><strong>${escapeHtml(change.actorEmail)}</strong><div class="doc-meta">${escapeHtml(change.documentId)}</div></td><td><div class="chips">${roleChips(change.previousRoles || [])}</div></td><td><div class="chips">${roleChips(change.allowedRoles || [])}</div></td><td>${Number(change.chunksUpdated) || 0}</td><td>${dateLabel(change.createdAt)}</td></tr>`).join('');
  const permissionPanel = state.roles.includes('ADMIN') ? `<section class="panel" style="margin-top:16px"><div class="panel-heading"><h2>Document access changes</h2></div>${state.permissionAudit?.length ? `<div class="table-wrap"><table><thead><tr><th>Changed by / document</th><th>Previous roles</th><th>New roles</th><th>Chunks updated</th><th>Changed</th></tr></thead><tbody>${permissionRows}</tbody></table></div>` : emptyState('lock', 'No access changes yet', 'Admin permission changes will be recorded here.')}</section>` : '';
  const exportButton = state.audit.length ? `<button class="button secondary export-button" type="button" data-action="export-audit">Export CSV ${icon('arrow')}</button>` : '';
  return `${heading('Accountability', 'Query history', 'A private record of recent questions and the documents they used.', exportButton)}
    <section class="panel">${state.audit.length ? `<div class="table-wrap"><table><thead><tr><th>Question</th><th>Status</th><th>Sources</th><th>Asked</th></tr></thead><tbody>${rows}</tbody></table></div>` : emptyState('clock', 'No questions yet', 'Ask your document library and the activity will appear here.')}</section>${permissionPanel}`;
}

function usersView() {
  if (!state.roles.includes('ADMIN')) return `${heading('Workspace', 'People', 'This page is only available to workspace admins.')}`;
  const users = state.users || [];
  const rows = users.map((user) => `<tr><td><strong>${escapeHtml(user.email)}</strong></td><td><div class="chips">${roleChips(user.roles || [])}</div></td><td>${dateLabel(user.createdAt)}</td></tr>`).join('');
  return `${heading('Workspace access', 'People', 'Add teammates and choose the roles they use to access documents.')}
    <section class="panel"><div class="panel-heading"><h2>Add a teammate</h2></div><form id="user-form"><div class="field"><label for="new-email">Work email</label><input id="new-email" name="email" type="email" autocomplete="off" maxlength="254" placeholder="teammate@company.com" required></div><div class="field"><label for="new-password">Initial password</label><input id="new-password" name="password" type="password" minlength="12" maxlength="200" autocomplete="new-password" placeholder="At least 12 characters" required></div><div class="field"><label>Workspace roles</label><div class="role-select"><label class="role-option"><input type="checkbox" name="roles" value="READER" checked> Reader</label><label class="role-option"><input type="checkbox" name="roles" value="EDITOR"> Editor</label><label class="role-option"><input type="checkbox" name="roles" value="ADMIN"> Admin</label></div></div><button class="button" type="submit" ${state.busy ? 'disabled' : ''}>${icon('users')}${state.busy ? 'Adding…' : 'Add teammate'}</button></form></section>
    <section class="panel" style="margin-top:16px"><div class="panel-heading"><h2>Workspace members <span class="muted">(${users.length})</span></h2></div>${users.length ? `<div class="table-wrap"><table><thead><tr><th>Account</th><th>Roles</th><th>Added</th></tr></thead><tbody>${rows}</tbody></table></div>` : emptyState('users', 'No workspace members', 'Add a teammate to give them access.')}</section>`;
}

function accountView() {
  return `${heading('Account settings', 'My account', 'Your workspace account and password settings.')}
    <div class="upload-grid"><section class="panel"><div class="panel-heading"><h2>Profile</h2></div><div class="doc-row"><div class="doc-main"><span class="avatar">${escapeHtml((state.email.split('@')[0][0] || 'U').toUpperCase())}</span><div><div class="doc-title">${escapeHtml(state.email)}</div><div class="doc-meta">${escapeHtml(state.roles.map(titleCase).join(' · '))}</div></div></div></div></section>
    <section class="panel"><div class="panel-heading"><h2>Update password</h2></div><form id="password-form"><div class="field"><label for="current-password">Current password</label><input id="current-password" name="currentPassword" type="password" autocomplete="current-password" required></div><div class="field"><label for="new-password-own">New password</label><input id="new-password-own" name="newPassword" type="password" minlength="12" maxlength="200" autocomplete="new-password" required></div><button class="button secondary" type="submit" ${state.busy ? 'disabled' : ''}>Update password</button></form></section></div>`;
}

function render() {
  if (!state.token) {
    app.innerHTML = loginView();
    document.querySelector('#login-form')?.addEventListener('submit', handleLogin);
    return;
  }
  const views = { overview: overviewView, documents: documentsView, ask: askView, audit: auditView, users: usersView, account: accountView };
  app.innerHTML = shell((views[state.page] || overviewView)());
  document.querySelectorAll('[data-page]').forEach((button) => button.addEventListener('click', () => {
    state.page = button.dataset.page;
    state.notice = '';
    render();
  }));
  document.querySelector('[data-action="logout"]')?.addEventListener('click', () => logout());
  document.querySelectorAll('[data-action="close-permissions"]').forEach((button) => button.addEventListener('click', closePermissionEditor));
  document.querySelectorAll('[data-permission-id]').forEach((button) => button.addEventListener('click', () => {
    state.permissionDocumentId = button.dataset.permissionId;
    render();
  }));
  document.querySelectorAll('[data-delete-id]').forEach((button) => button.addEventListener('click', () => {
    handleDeleteDocument(button.dataset.deleteId);
  }));
  document.querySelector('[data-action="export-audit"]')?.addEventListener('click', exportAuditCsv);
  document.querySelector('#upload-form')?.addEventListener('submit', handleUpload);
  document.querySelector('#permissions-form')?.addEventListener('submit', handlePermissionsUpdate);
  document.querySelector('#ask-form')?.addEventListener('submit', handleAsk);
  document.querySelector('#user-form')?.addEventListener('submit', handleCreateUser);
  document.querySelector('#password-form')?.addEventListener('submit', handlePasswordUpdate);
  document.querySelector('#doc-search')?.addEventListener('input', (event) => {
    const position = event.target.selectionStart;
    state.filter = event.target.value;
    render();
    const input = document.querySelector('#doc-search');
    input?.focus();
    input?.setSelectionRange(position, position);
  });
}

async function handleLogin(event) {
  event.preventDefault();
  const form = new FormData(event.currentTarget);
  state.busy = true;
  state.notice = '';
  render();
  try {
    const result = await api('/api/auth/login', {
      method: 'POST',
      authenticated: false,
      body: { email: form.get('email'), password: form.get('password') },
    });
    state.token = result.token;
    state.email = result.email;
    state.roles = result.roles || [];
    state.page = 'overview';
    localStorage.setItem(tokenKey, state.token);
    localStorage.setItem('embedlock.email', state.email);
    localStorage.setItem('embedlock.roles', JSON.stringify(state.roles));
    state.busy = false;
    await refreshData();
    render();
  } catch (error) {
    state.busy = false;
    state.notice = error.message;
    render();
  }
}

async function refreshData() {
  try {
    const [documents, audit, users, permissionAudit] = await Promise.all([
      api('/api/documents'),
      api('/api/audit'),
      state.roles.includes('ADMIN') ? api('/api/users') : Promise.resolve([]),
      state.roles.includes('ADMIN') ? api('/api/admin/documents/permission-audit') : Promise.resolve([]),
    ]);
    state.documents = documents || [];
    state.audit = audit || [];
    state.users = users || [];
    state.permissionAudit = permissionAudit || [];
  } catch (error) {
    state.notice = error.message;
  }
}

function closePermissionEditor() {
  state.permissionDocumentId = null;
  render();
}

async function handlePermissionsUpdate(event) {
  event.preventDefault();
  const form = new FormData(event.currentTarget);
  const documentId = form.get('documentId');
  const allowedRoles = form.getAll('allowedRoles');
  if (!allowedRoles.length) return setNotice('Choose at least one role for this document.');
  state.busy = true;
  state.notice = '';
  render();
  try {
    const result = await api(`/api/admin/documents/${encodeURIComponent(documentId)}/permissions`, {
      method: 'PATCH',
      body: { allowedRoles },
    });
    state.permissionDocumentId = null;
    state.notice = `Access updated. ${result.chunksUpdated} document chunk${result.chunksUpdated === 1 ? '' : 's'} changed.`;
    state.noticeType = 'success';
    await refreshData();
  } catch (error) {
    state.notice = error.message;
    state.noticeType = 'error';
  } finally {
    state.busy = false;
    render();
    window.setTimeout(() => { state.notice = ''; render(); }, 4200);
  }
}

async function handleDeleteDocument(documentId) {
  const document = state.documents.find((item) => item.id === documentId);
  if (!document || !window.confirm(`Delete “${document.title}” and all of its indexed content? This cannot be undone.`)) return;
  state.busy = true;
  state.notice = '';
  render();
  try {
    await api(`/api/documents/${encodeURIComponent(documentId)}`, { method: 'DELETE' });
    state.notice = `${document.title} was deleted.`;
    state.noticeType = 'success';
    if (state.permissionDocumentId === documentId) state.permissionDocumentId = null;
    await refreshData();
  } catch (error) {
    state.notice = error.message;
    state.noticeType = 'error';
  } finally {
    state.busy = false;
    render();
    window.setTimeout(() => { state.notice = ''; render(); }, 4200);
  }
}

async function handleCreateUser(event) {
  event.preventDefault();
  const formElement = event.currentTarget;
  const form = new FormData(formElement);
  const roles = form.getAll('roles');
  if (!roles.length) return setNotice('Choose at least one role for this teammate.');
  state.busy = true;
  state.notice = '';
  render();
  try {
    await api('/api/users', { method: 'POST', body: {
      email: form.get('email'), password: form.get('password'), roles,
    } });
    state.notice = 'Teammate added to this workspace.';
    state.noticeType = 'success';
    await refreshData();
  } catch (error) {
    state.notice = error.message;
    state.noticeType = 'error';
  } finally {
    state.busy = false;
    render();
    window.setTimeout(() => { state.notice = ''; render(); }, 4200);
  }
}

async function handlePasswordUpdate(event) {
  event.preventDefault();
  const form = new FormData(event.currentTarget);
  state.busy = true;
  state.notice = '';
  render();
  try {
    await api('/api/auth/password', { method: 'PUT', body: {
      currentPassword: form.get('currentPassword'), newPassword: form.get('newPassword'),
    } });
    state.notice = 'Your password has been updated.';
    state.noticeType = 'success';
  } catch (error) {
    state.notice = error.message;
    state.noticeType = 'error';
  } finally {
    state.busy = false;
    render();
    window.setTimeout(() => { state.notice = ''; render(); }, 4200);
  }
}

async function handleUpload(event) {
  event.preventDefault();
  const form = event.currentTarget;
  const files = [...form.elements.file.files];
  const roles = [...form.querySelectorAll('input[name="allowedRoles"]:checked')].map((item) => item.value);
  if (!files.length) return setNotice('Choose at least one file to upload.');
  if (!roles.length) return setNotice('Choose at least one role for these documents.');
  state.busy = true;
  state.notice = '';
  state.uploadResults = [];
  for (const [index, file] of files.entries()) {
    state.uploadProgress = { current: index + 1, total: files.length, fileName: file.name };
    render();
    const payload = new FormData();
    payload.append('file', file);
    payload.append('allowedRoles', roles.join(','));
    try {
      await api('/api/documents', { method: 'POST', body: payload });
      state.uploadResults.push({ name: file.name, ok: true, message: 'Added to your knowledge base.' });
    } catch (error) {
      state.uploadResults.push({ name: file.name, ok: false, message: error.message });
    }
  }
  state.uploadProgress = null;
  await refreshData();
  const uploaded = state.uploadResults.filter((result) => result.ok).length;
  state.noticeType = uploaded === files.length ? 'success' : 'error';
  state.notice = `${uploaded} of ${files.length} file${files.length === 1 ? '' : 's'} uploaded.`;
  state.busy = false;
  render();
  window.setTimeout(() => { state.notice = ''; render(); }, 4200);
}

function exportAuditCsv() {
  if (!state.audit.length) return;
  const cell = (value) => {
    let text = String(value ?? '');
    if (/^[\t\r ]*[=+\-@]/.test(text)) text = `'${text}`;
    return `"${text.replaceAll('"', '""')}"`;
  };
  const columns = ['Question', 'Status', 'Source count', 'Source document IDs', 'Error code', 'Asked at'];
  const rows = state.audit.map((entry) => [
    entry.query,
    entry.status,
    (entry.sourceDocumentIds || []).length,
    (entry.sourceDocumentIds || []).join('; '),
    entry.errorCode || '',
    entry.createdAt || '',
  ]);
  const csv = [columns, ...rows].map((row) => row.map(cell).join(',')).join('\r\n');
  const url = URL.createObjectURL(new Blob([`\uFEFF${csv}`], { type: 'text/csv;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = `embedlock-query-history-${new Date().toISOString().slice(0, 10)}.csv`;
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  state.notice = `Exported ${rows.length} query history entr${rows.length === 1 ? 'y' : 'ies'}.`;
  state.noticeType = 'success';
  render();
}

async function handleAsk(event) {
  event.preventDefault();
  const question = document.querySelector('#question').value.trim();
  if (!question) return;
  state.question = question;
  state.answer = null;
  state.busy = true;
  state.notice = '';
  render();
  try {
    state.answer = await api('/api/ask', { method: 'POST', body: { question } });
    await refreshData();
  } catch (error) {
    state.notice = error.message;
  } finally {
    state.busy = false;
    render();
  }
}

function logout(showNotice = true) {
  state.token = null;
  state.email = '';
  state.roles = [];
  state.documents = [];
  state.audit = [];
  state.users = [];
  state.permissionAudit = [];
  state.permissionDocumentId = null;
  state.uploadProgress = null;
  state.uploadResults = [];
  state.answer = null;
  state.question = '';
  state.filter = '';
  state.page = 'overview';
  state.notice = showNotice ? 'You have signed out.' : '';
  localStorage.removeItem(tokenKey);
  localStorage.removeItem('embedlock.email');
  localStorage.removeItem('embedlock.roles');
  render();
}

async function checkHealth() {
  try {
    const health = await api('/api/health', { authenticated: false });
    state.health = health?.status === 'ok' ? 'up' : 'down';
  } catch {
    state.health = 'down';
  }
  render();
}

render();
checkHealth();
if (state.token) refreshData().then(render);
