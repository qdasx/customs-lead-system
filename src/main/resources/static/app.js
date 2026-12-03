/* ===================================================================
 * 外贸客户开发系统 · 控制台前端（原生 JS，无构建步骤）
 * 结构：登录 -> 路由 -> 五个中心页面
 * 约定：所有写操作后端都要 confirm=true；权限点同时用于隐藏按钮和后端校验
 * =================================================================== */
'use strict';

/* ---------------- 基础工具 ---------------- */
const $ = (sel, root = document) => root.querySelector(sel);
const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));

const esc = (v) => String(v == null ? '' : v)
  .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
  .replace(/"/g, '&quot;').replace(/'/g, '&#39;');

const num = (v) => (v == null || v === '' ? '0' : Number(v).toLocaleString('zh-CN'));
const dt = (v) => (v ? String(v).replace('T', ' ').slice(0, 16) : '-');

const STATUS_TEXT = {
  DRAFT: '草稿', RUNNING: '发送中', PAUSED: '已暂停', FINISHED: '已完成', CANCELED: '已取消',
  PENDING: '待发送', QUEUED: '已入队', SENDING: '发送中', SENT: '已提交', FAILED: '失败',
  RETRYING: '重试中', BOUNCED: '退信', SUPPRESSED: '已抑制', DEAD: '死信',
  ACTIVE: '正常', DISABLED: '停用', DELETED: '已删除'
};
const statusTag = (s) => {
  const cls = ['SENT', 'FINISHED', 'ACTIVE', 'MERGED'].includes(s) ? 'ok'
    : ['FAILED', 'DEAD', 'BOUNCED', 'DISABLED', 'DELETED'].includes(s) ? 'bad'
      : ['RUNNING', 'SENDING', 'QUEUED', 'PAUSED', 'RETRYING'].includes(s) ? 'warn' : 'info';
  return '<span class="tag ' + cls + '">' + esc(STATUS_TEXT[s] || s || '-') + '</span>';
};

let toastTimer = null;
function toast(msg, isErr) {
  const el = $('#toast');
  el.textContent = msg;
  el.className = 'toast' + (isErr ? ' err' : '');
  el.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.hidden = true; }, isErr ? 5000 : 2600);
}

function openModal(title, bodyHtml, footHtml, opts = {}) {
  closeModal();
  const wrap = document.createElement('div');
  wrap.className = 'overlay';
  wrap.id = 'overlay';
  wrap.innerHTML =
    '<div class="modal ' + (opts.wide ? 'wide' : '') + '">' +
      '<div class="modal-head"><h3>' + esc(title) + '</h3>' +
        '<button class="close" data-close="1">&times;</button></div>' +
      '<div class="modal-body">' + bodyHtml + '</div>' +
      (footHtml ? '<div class="modal-foot">' + footHtml + '</div>' : '') +
    '</div>';
  $('#modal-root').appendChild(wrap);
  wrap.addEventListener('click', (e) => {
    if (e.target === wrap || e.target.dataset.close) closeModal();
  });
  return wrap;
}
function closeModal() {
  const el = $('#overlay');
  if (el) el.remove();
}
function modalBody() { return $('#overlay .modal-body'); }

/* ---------------- 状态 ---------------- */
const S = {
  token: localStorage.getItem('customs.token') || '',
  me: null,
  perms: new Set(),
  isAdmin: false,
  page: 'dashboard',
  cust: { keyword: '', country: '', status: '', tag: '', page: 1, size: 20 },
  mailTab: 'campaigns',
  sysTab: 'users',
  tradeQ: ''
};

const can = (code) => S.isAdmin || !code || S.perms.has(code);

/* ---------------- API ---------------- */
async function api(path, opts = {}) {
  const headers = {};
  if (opts.body !== undefined) headers['Content-Type'] = 'application/json';
  if (S.token) headers['Authorization'] = 'Bearer ' + S.token;
  const res = await fetch(path, {
    method: opts.method || 'GET',
    headers,
    body: opts.body !== undefined ? JSON.stringify(opts.body) : undefined
  });
  if (res.status === 401) {
    doLogout();
    throw new Error('登录已失效，请重新登录');
  }
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch (e) { data = null; }
  if (!res.ok) {
    throw new Error((data && data.message) || ('请求失败（' + res.status + '）'));
  }
  return data;
}

/* ---------------- 登录 / 会话 ---------------- */
function showLogin() {
  $('#login').hidden = false;
  $('#shell').hidden = true;
}
function showShell() {
  $('#login').hidden = true;
  $('#shell').hidden = false;
}

async function doLogin(username, password) {
  const data = await api('/api/auth/login', { method: 'POST', body: { username, password } });
  S.token = data.token;
  localStorage.setItem('customs.token', data.token);
  applyMe(data.user, data.permissions, data.roles);
  showShell();
  if (data.mustChangePassword) {
    toast('当前使用的是初始密码，请先在「系统管理 → 我的账号」修改');
  }
  route();
}

function applyMe(user, perms, roles) {
  S.me = { ...user, roles: roles || user.roles || [] };
  S.perms = new Set(perms || []);
  S.isAdmin = (S.me.roles || []).includes('ADMIN');
  $('#side-name').textContent = S.me.displayName || S.me.username || '-';
  $('#side-avatar').textContent = (S.me.displayName || S.me.username || 'A').slice(0, 1).toUpperCase();
  $('#side-role').textContent = (S.me.roles || []).join(' / ') || '-';
  applyMenuPermissions();
}

/** 菜单权限：没有对应接口权限的入口直接不展示，避免点进去全是 403 */
function applyMenuPermissions() {
  $$('#nav a[data-perm]').forEach(a => {
    const codes = a.dataset.perm.split(',');
    const ok = S.isAdmin || codes.some(c => S.perms.has(c));
    a.style.display = ok ? '' : 'none';
  });
}

async function loadMe() {
  const me = await api('/api/auth/me');
  applyMe(me, me.permissions, me.roles);
}

function doLogout() {
  S.token = '';
  S.me = null;
  S.perms = new Set();
  localStorage.removeItem('customs.token');
  showLogin();
}

/* ---------------- 路由 ---------------- */
const PAGES = {
  dashboard: { title: '概览', sub: '客户漏斗、团队产出与今日待办', render: renderDashboard },
  customers: { title: '客户资源', sub: '公司 / 联系人 / 域名 / 标签 / 跟进，全生命周期管理', render: renderCustomers },
  mail: { title: '邮件营销', sub: '模板、任务快照、发送状态机与抑制名单', render: renderMail },
  trade: { title: '海关数据', sub: '公开提单与公司画像，用来补客户背景', render: renderTrade },
  system: { title: '系统管理', sub: '账号、角色、六类权限、审计与会话', render: renderSystem }
};

function route() {
  if (!S.token) { showLogin(); return; }
  const hash = (location.hash || '#/dashboard').replace(/^#\//, '');
  const page = PAGES[hash] ? hash : 'dashboard';
  S.page = page;
  $$('#nav a').forEach(a => a.classList.toggle('active', a.dataset.page === page));
  $('#page-title').textContent = PAGES[page].title;
  $('#page-sub').textContent = PAGES[page].sub;
  $('#top-actions').innerHTML = '';
  const view = $('#view');
  view.innerHTML = '<div class="loading">加载中…</div>';
  PAGES[page].render(view).catch(err => {
    view.innerHTML = '<div class="empty"><strong>加载失败</strong><p>' + esc(err.message) + '</p>' +
      '<button class="btn" onclick="location.reload()">刷新页面</button></div>';
  });
}

/* ---------------- 概览 ---------------- */
async function renderDashboard(view) {
  const [ov, funnel, team, todo] = await Promise.all([
    api('/api/dashboard/overview'),
    api('/api/dashboard/funnel'),
    api('/api/dashboard/team'),
    api('/api/follow-ups/todo?days=7').catch(() => [])
  ]);

  const steps = (funnel && funnel.steps) || [];
  const max = Math.max(1, ...steps.map(s => Number(s.value) || 0));
  const teamRows = (team || []).map(t =>
    '<tr><td>' + esc(t.owner) + '</td><td>' + num(t.customers) + '</td></tr>').join('');
  const todoRows = (todo || []).slice(0, 8).map(f =>
    '<tr><td>' + esc(f.customerName) + '</td><td>' + esc(f.content).slice(0, 40) + '</td>' +
    '<td>' + dt(f.nextFollowAt) + '</td></tr>').join('');

  view.innerHTML =
    '<div class="kpi-grid">' +
      kpi('客户公司', ov.customers, '在库、未删除') +
      kpi('联系人', ov.contacts, '全库去重邮箱') +
      kpi('已提交邮件', ov.sent, 'SENT：服务商已接受') +
      kpi('抑制名单', ov.suppressions, '退订 / 退信 / 投诉') +
    '</div>' +
    '<div class="grid-2" style="margin-top:16px;gap:16px">' +
      '<div class="card"><div class="card-head"><h3>客户开发漏斗</h3></div><div class="card-body">' +
        (steps.length ? '<div class="funnel">' + steps.map(s =>
          '<div class="funnel-row"><span>' + esc(s.name) + '</span>' +
          '<div class="funnel-bar"><i style="width:' + Math.round((Number(s.value) || 0) / max * 100) + '%"></i></div>' +
          '<b>' + num(s.value) + '</b></div>').join('') + '</div>'
          : emptyBlock('还没有漏斗数据', '先录入客户、添加联系人，再创建第一个开发信任务')) +
      '</div></div>' +
      '<div class="card"><div class="card-head"><h3>团队客户数</h3></div><div class="card-body">' +
        (teamRows ? '<table><thead><tr><th>负责人</th><th>客户数</th></tr></thead><tbody>' + teamRows + '</tbody></table>'
          : emptyBlock('暂无客户', '新建客户时可以指定负责人')) +
      '</div></div>' +
    '</div>' +
    '<div class="card" style="margin-top:16px"><div class="card-head"><h3>未来 7 天待跟进</h3>' +
      '<button class="btn sm" id="dash-refresh">刷新</button></div><div class="card-body">' +
      (todoRows ? '<table><thead><tr><th>客户</th><th>上次沟通</th><th>下次跟进</th></tr></thead><tbody>' + todoRows + '</tbody></table>'
        : emptyBlock('没有待办', '在客户详情里记录跟进并设置下次跟进时间')) +
    '</div></div>';

  $('#dash-refresh').onclick = () => route();
}

function kpi(label, value, note) {
  return '<div class="card kpi"><div class="label">' + esc(label) + '</div>' +
    '<div class="value">' + num(value) + '</div><div class="note">' + esc(note) + '</div></div>';
}
function emptyBlock(title, desc, actionHtml) {
  return '<div class="empty"><strong>' + esc(title) + '</strong><p>' + esc(desc || '') + '</p>' + (actionHtml || '') + '</div>';
}

/* ---------------- 客户资源 ---------------- */
async function renderCustomers(view) {
  const c = S.cust;
  const qs = new URLSearchParams();
  if (c.keyword) qs.set('keyword', c.keyword);
  if (c.country) qs.set('country', c.country);
  if (c.status) qs.set('status', c.status);
  if (c.tag) qs.set('tag', c.tag);
  qs.set('page', c.page);
  qs.set('size', c.size);

  const data = await api('/api/customer?' + qs.toString());

  const rows = (data.items || []).map(x =>
    '<tr>' +
      '<td><a href="javascript:void 0" data-open="' + x.id + '"><b>' + esc(x.name) + '</b></a>' +
        '<div style="color:var(--muted);font-size:11.5px">' + esc(x.industry || '') + '</div></td>' +
      '<td>' + esc(x.country || '-') + '</td>' +
      '<td>' + esc(x.primaryContactName || '-') + '<div style="color:var(--muted);font-size:11.5px">' + esc(x.primaryEmail || '') + '</div></td>' +
      '<td>' + num(x.contactCount) + ' 人 / ' + num(x.domainCount) + ' 域名</td>' +
      '<td>' + esc(x.ownerName || '未分配') + '</td>' +
      '<td>' + statusTag(x.status) + '</td>' +
      '<td class="actions"><button class="btn sm" data-open="' + x.id + '">详情</button></td>' +
    '</tr>').join('');

  view.innerHTML =
    '<div class="toolbar">' +
      '<input type="search" id="c-keyword" placeholder="公司名 / 域名 / 联系人" value="' + esc(c.keyword) + '" style="width:240px">' +
      '<input type="text" id="c-country" placeholder="国家" value="' + esc(c.country) + '" style="width:110px">' +
      '<select id="c-status"><option value="">全部状态</option>' +
        ['ACTIVE', 'NEW', 'CONTACTED', 'QUALIFIED', 'CUSTOMER', 'LOST'].map(s =>
          '<option value="' + s + '"' + (c.status === s ? ' selected' : '') + '>' + esc(STATUS_TEXT[s] || s) + '</option>').join('') +
      '</select>' +
      '<input type="text" id="c-tag" placeholder="标签" value="' + esc(c.tag) + '" style="width:110px">' +
      '<button class="btn" id="c-search">查询</button>' +
      '<div class="spacer"></div>' +
      (can('api:customer:write') ? '<button class="btn primary" id="c-new">新建客户</button>' : '') +
      (can('api:customer:import') ? '<button class="btn" id="c-import">导入</button>' : '') +
      (can('export:customer') ? '<button class="btn" id="c-export">导出</button>' : '') +
      '<button class="btn" id="c-dedupe">去重审核</button>' +
    '</div>' +
    '<div class="card"><div class="table-wrap">' +
      (rows ? '<table><thead><tr><th>公司</th><th>国家</th><th>主联系人</th><th>联系人数</th><th>负责人</th><th>状态</th><th>操作</th></tr></thead><tbody>' + rows + '</tbody></table>'
        : emptyBlock('没有匹配的客户', '换个关键词，或者新建一个客户', can('api:customer:write') ? '<button class="btn primary" id="c-empty-new">新建客户</button>' : '')) +
    '</div>' + pager(data) + '</div>';

  $$('.pager [data-p]').forEach(b => b.onclick = () => { c.page = Number(b.dataset.p); route(); });

  $('#c-search').onclick = () => {
    c.keyword = $('#c-keyword').value.trim();
    c.country = $('#c-country').value.trim();
    c.status = $('#c-status').value;
    c.tag = $('#c-tag').value.trim();
    c.page = 1;
    route();
  };
  $('#c-keyword').addEventListener('keydown', (e) => { if (e.key === 'Enter') $('#c-search').click(); });

  const newBtn = $('#c-new') || $('#c-empty-new');
  if (newBtn) newBtn.onclick = () => openCustomerForm();
  if ($('#c-import')) $('#c-import').onclick = () => openImport();
  if ($('#c-export')) $('#c-export').onclick = () => exportCustomers();
  $('#c-dedupe').onclick = () => openDedupe();

  $$('[data-open]', view).forEach(el => el.onclick = () => openCustomer(Number(el.dataset.open)));
}

function pager(data) {
  const page = data.page || 1;
  const size = data.size || 20;
  const total = data.total || 0;
  const pages = Math.max(1, Math.ceil(total / size));
  return '<div class="pager">' +
    '<span>共 ' + num(total) + ' 条 · 第 ' + page + ' / ' + pages + ' 页</span>' +
    '<button class="btn sm" data-p="' + (page - 1) + '"' + (page <= 1 ? ' disabled' : '') + '>上一页</button>' +
    '<button class="btn sm" data-p="' + (page + 1) + '"' + (page >= pages ? ' disabled' : '') + '>下一页</button>' +
    '</div>';
}

function openCustomerForm() {
  openModal('新建客户',
    '<div class="grid-2">' +
      field('公司名称 *', 'f-name', 'text', '', '例如 Ningbo Sunrise Trading Co., Ltd') +
      field('国家', 'f-country', 'text', '', 'US / DE / AE …') +
      field('官网', 'f-website', 'text', '', 'example.com') +
      field('行业', 'f-industry', 'text', '', 'Food / Packaging …') +
      field('来源', 'f-source', 'select', '', '', [['MANUAL', '手动录入'], ['IMPORT', '表格导入'], ['TRADE', '海关数据'], ['REFERRAL', '转介绍']]) +
      field('负责人', 'f-owner', 'text', '', '默认就是当前账号') +
    '</div>' +
    field('备注', 'f-remark', 'textarea', '', '客户背景、采购习惯等'),
    '<button class="btn" data-close="1">取消</button><button class="btn primary" id="f-save">保存</button>');

  $('#f-save').onclick = async () => {
    const name = $('#f-name').value.trim();
    if (!name) return toast('公司名称不能为空', true);
    try {
      const body = {
        name,
        country: $('#f-country').value.trim(),
        website: $('#f-website').value.trim(),
        industry: $('#f-industry').value.trim(),
        source: $('#f-source').value,
        ownerName: $('#f-owner').value.trim(),
        remark: $('#f-remark').value.trim()
      };
      const created = await api('/api/customer', { method: 'POST', body });
      closeModal();
      toast('客户已创建');
      S.cust.page = 1;
      if (S.page === 'customers') route(); else openCustomer(created.id);
    } catch (e) { toast(e.message, true); }
  };
}

function field(label, id, type, value, placeholder, options) {
  if (type === 'textarea') {
    return '<label class="field">' + esc(label) + '<textarea id="' + id + '" placeholder="' + esc(placeholder || '') + '">' + esc(value || '') + '</textarea></label>';
  }
  if (type === 'select') {
    return '<label class="field">' + esc(label) + '<select id="' + id + '">' +
      (options || []).map(o => '<option value="' + esc(o[0]) + '">' + esc(o[1]) + '</option>').join('') +
      '</select></label>';
  }
  return '<label class="field">' + esc(label) + '<input id="' + id + '" type="' + type + '" value="' + esc(value || '') + '" placeholder="' + esc(placeholder || '') + '"></label>';
}

async function openCustomer(id) {
  const [c, fus] = await Promise.all([
    api('/api/customer/' + id),
    api('/api/follow-ups/customer/' + id).catch(() => [])
  ]);

  const contacts = (c.contacts || []).map(ct =>
    '<tr><td>' + esc(ct.name || '-') + '</td><td>' + esc(ct.title || '-') + '</td>' +
      '<td>' + esc(ct.email || '-') + '</td><td>' + esc(ct.phone || '-') + '</td>' +
      '<td>' + (ct.primary ? '<span class="tag info">主</span>' : '') + '</td>' +
      '<td>' + (can('api:customer:delete') ? '<button class="btn sm danger" data-del-contact="' + ct.id + '">删除</button>' : '') + '</td></tr>').join('');

  const domains = (c.domains || []).map(d =>
    '<span class="tag" style="margin:0 6px 6px 0">' + esc(d.domain) +
      (can('api:customer:delete') ? ' <a href="javascript:void 0" data-del-domain="' + d.id + '" style="color:var(--bad)">×</a>' : '') + '</span>').join('');

  const followRows = (fus || []).map(f =>
    '<tr><td>' + esc(f.type) + '</td><td>' + esc(f.content) + '</td><td>' + dt(f.nextFollowAt) + '</td><td>' + esc(f.username) + '</td></tr>').join('');

  const body =
    '<div class="detail-grid">' +
      dv('公司', c.name) + dv('国家', c.country) + dv('行业', c.industry) +
      dv('官网', c.website) + dv('负责人', c.ownerName || '未分配') + dv('状态', STATUS_TEXT[c.status] || c.status) +
      dv('来源', c.source) + dv('创建时间', dt(c.createdAt)) + dv('更新时间', dt(c.updatedAt)) +
    '</div>' +
    (c.remark ? '<p style="margin-top:10px;color:var(--muted)">备注：' + esc(c.remark) + '</p>' : '') +

    '<div class="section-title">联系人（' + (c.contacts || []).length + '）</div>' +
    (contacts ? '<div class="table-wrap"><table><thead><tr><th>姓名</th><th>职位</th><th>邮箱</th><th>电话</th><th>主</th><th></th></tr></thead><tbody>' + contacts + '</tbody></table></div>' : '<p class="hint">还没有联系人。一个公司可以挂多个联系人和邮箱。</p>') +
    (can('api:customer:write') ?
      '<div class="toolbar" style="margin-top:10px">' +
        '<input id="ct-name" placeholder="姓名" style="width:110px">' +
        '<input id="ct-email" placeholder="邮箱" style="width:190px">' +
        '<input id="ct-title" placeholder="职位" style="width:110px">' +
        '<button class="btn sm" id="ct-add">添加联系人</button>' +
      '</div>' : '') +

    '<div class="section-title">域名</div>' +
    '<div>' + (domains || '<span class="hint">暂无域名</span>') + '</div>' +
    (can('api:customer:write') ?
      '<div class="toolbar" style="margin-top:8px"><input id="dm-value" placeholder="example.com" style="width:200px">' +
      '<button class="btn sm" id="dm-add">添加域名</button></div>' : '') +

    '<div class="section-title">标签</div>' +
    '<div>' + ((c.tags || []).map(t => '<span class="tag info" style="margin:0 6px 6px 0">' + esc(t) + '</span>').join('') || '<span class="hint">暂无标签</span>') + '</div>' +

    '<div class="section-title">跟进记录（' + (fus || []).length + '）</div>' +
    (followRows ? '<div class="table-wrap"><table><thead><tr><th>方式</th><th>内容</th><th>下次跟进</th><th>记录人</th></tr></thead><tbody>' + followRows + '</tbody></table></div>' : '<p class="hint">还没有跟进记录。</p>') +
    '<div class="grid-2" style="margin-top:10px">' +
      '<label class="field">方式<select id="fu-type"><option value="EMAIL">邮件</option><option value="CALL">电话</option><option value="WECHAT">微信/WhatsApp</option><option value="MEETING">会议</option><option value="OTHER">其他</option></select></label>' +
      '<label class="field">下次跟进<input id="fu-next" type="date"></label>' +
    '</div>' +
    '<label class="field">内容<textarea id="fu-content" placeholder="这次沟通的结论、对方关注点…"></textarea></label>' +
    '<button class="btn primary sm" id="fu-add">保存跟进</button>';

  const foot = '<button class="btn" data-close="1">关闭</button>' +
    (can('api:customer:delete') ? '<button class="btn danger" id="c-del">删除客户</button>' : '');

  openModal(c.name, body, foot, { wide: true });

  const root = $('#overlay');
  root.addEventListener('click', async (e) => {
    const t = e.target;
    try {
      if (t.id === 'ct-add') {
        const email = $('#ct-email').value.trim();
        if (!email) return toast('邮箱不能为空', true);
        await api('/api/customer/' + id + '/contacts', { method: 'POST', body: { name: $('#ct-name').value.trim(), email, title: $('#ct-title').value.trim() } });
        toast('联系人已添加'); openCustomer(id);
      } else if (t.id === 'dm-add') {
        const d = $('#dm-value').value.trim();
        if (!d) return;
        await api('/api/customer/' + id + '/domains', { method: 'POST', body: { domain: d } });
        toast('域名已添加'); openCustomer(id);
      } else if (t.id === 'fu-add') {
        const content = $('#fu-content').value.trim();
        if (!content) return toast('跟进内容不能为空', true);
        await api('/api/follow-ups', { method: 'POST', body: { customerId: id, type: $('#fu-type').value, content, nextFollowAt: $('#fu-next').value || null } });
        toast('跟进已记录'); openCustomer(id);
      } else if (t.dataset.delContact) {
        if (!confirm('确认删除这个联系人？删除后邮箱会释放，可被其他客户复用。')) return;
        await api('/api/customer/' + id + '/contacts/' + t.dataset.delContact + '?confirm=true', { method: 'DELETE' });
        toast('联系人已删除'); openCustomer(id);
      } else if (t.dataset.delDomain) {
        if (!confirm('确认删除这个域名？')) return;
        await api('/api/customer/' + id + '/domains/' + t.dataset.delDomain + '?confirm=true', { method: 'DELETE' });
        toast('域名已删除'); openCustomer(id);
      } else if (t.id === 'c-del') {
        if (!confirm('删除是敏感操作：客户会被软删除，联系人邮箱会加后缀释放唯一约束。确认继续？')) return;
        await api('/api/customer/' + id + '?confirm=true', { method: 'DELETE' });
        closeModal(); toast('客户已软删除'); route();
      }
    } catch (err) { toast(err.message, true); }
  });
}

function dv(label, value) {
  return '<div><span>' + esc(label) + '</span><b>' + esc(value || '-') + '</b></div>';
}

function openImport() {
  openModal('批量导入客户',
    '<p class="hint" style="margin-bottom:10px">每行一个客户，用逗号或 Tab 分隔：公司名, 国家, 官网, 联系人, 邮箱。第一行可以是表头。</p>' +
    '<textarea id="imp-text" style="min-height:220px" placeholder="Ningbo Sunrise Trading,US,sunrise.com,John,john@sunrise.com"></textarea>',
    '<button class="btn" data-close="1">取消</button><button class="btn primary" id="imp-go">开始导入</button>');
  $('#imp-go').onclick = async () => {
    try {
      const r = await api('/api/customer/import', { method: 'POST', body: { text: $('#imp-text').value } });
      closeModal();
      toast('导入完成：新增 ' + r.created + '，跳过 ' + r.skipped + (r.errors && r.errors.length ? '，异常 ' + r.errors.length : ''));
      route();
    } catch (e) { toast(e.message, true); }
  };
}

async function exportCustomers() {
  try {
    const res = await fetch('/api/customer/export', { headers: { Authorization: 'Bearer ' + S.token } });
    if (!res.ok) throw new Error('导出失败（' + res.status + '）');
    const blob = await res.blob();
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = 'customers.csv';
    a.click();
    URL.revokeObjectURL(a.href);
  } catch (e) { toast(e.message, true); }
}

async function openDedupe() {
  const data = await api('/api/customer/dedupe?page=1&size=50');
  const rows = (data.items || []).map(d =>
    '<tr><td>' + esc(d.customerA) + '</td><td>' + esc(d.customerB) + '</td>' +
      '<td>' + (Number(d.similarity || 0) * 100).toFixed(0) + '%</td>' +
      '<td class="actions">' +
        '<button class="btn sm primary" data-merge="' + d.id + '" data-a="' + d.customerAId + '" data-b="' + d.customerBId + '" data-na="' + esc(d.customerA) + '" data-nb="' + esc(d.customerB) + '">合并</button>' +
        '<button class="btn sm" data-ignore="' + d.id + '">不是同一家</button>' +
      '</td></tr>').join('');

  openModal('疑似重复客户审核',
    '<p class="hint" style="margin-bottom:10px">系统只做提示，不自动合并。合并会保留原始 ID 映射与操作日志。</p>' +
    (rows ? '<div class="table-wrap"><table><thead><tr><th>客户 A</th><th>客户 B</th><th>相似度</th><th>处理</th></tr></thead><tbody>' + rows + '</tbody></table></div>'
      : '<div class="empty"><strong>没有待审核的重复项</strong><p>新建客户时如果名称高度相似，会自动进入这个队列</p></div>'),
    '<button class="btn" data-close="1">关闭</button>', { wide: true });

  $$('[data-merge]').forEach(btn => btn.onclick = async () => {
    const keep = confirm('把 B 合并进 A？确认后 B 的联系人、域名、标签、跟进都会转到 A，并保留合并日志。\n\nA = ' + btn.dataset.na + '\nB = ' + btn.dataset.nb);
    if (!keep) return;
    try {
      await api('/api/customer/merge?confirm=true', { method: 'POST', body: { sourceId: Number(btn.dataset.b), targetId: Number(btn.dataset.a) } });
      toast('已合并'); openDedupe();
    } catch (e) { toast(e.message, true); }
  });
  $$('[data-ignore]').forEach(btn => btn.onclick = async () => {
    try {
      await api('/api/customer/dedupe/' + btn.dataset.ignore + '/ignore', { method: 'POST' });
      toast('已忽略'); openDedupe();
    } catch (e) { toast(e.message, true); }
  });
}

/* ---------------- 邮件营销 ---------------- */
async function renderMail(view) {
  const tab = S.mailTab;
  view.innerHTML =
    '<div class="tabs">' +
      tabBtn('campaigns', '发送任务') + tabBtn('templates', '邮件模板') +
      tabBtn('messages', '发送明细') + tabBtn('suppressions', '抑制名单') +
    '</div><div id="mail-body"><div class="loading">加载中…</div></div>';

  $$('[data-tab]').forEach(b => {
    b.onclick = () => {
      if (S.mailTab === b.dataset.tab) return;
      S.mailTab = b.dataset.tab;
      renderMail($('#view'));
    };
  });

  if (tab === 'templates') return renderTemplates();
  if (tab === 'messages') return renderMessages();
  if (tab === 'suppressions') return renderSuppressions();
  return renderCampaigns();
}
function tabBtn(key, label) {
  return '<button class="' + (S.mailTab === key ? 'active' : '') + '" data-tab="' + key + '">' + esc(label) + '</button>';
}

async function renderCampaigns() {
  const data = await api('/api/mail/campaigns?page=1&size=50');
  const rows = (data.items || []).map(c =>
    '<tr><td><b>' + esc(c.name) + '</b></td><td>' + esc(c.templateName || ('#' + c.templateId)) + '</td>' +
      '<td>' + num(c.totalTargets) + '</td><td>' + num(c.sentCount) + '</td><td>' + num(c.deadCount) + '</td>' +
      '<td>' + statusTag(c.status) + '</td><td>' + dt(c.createdAt) + '</td>' +
      '<td class="actions">' +
        (c.status === 'DRAFT' && can('api:mail:send') ? '<button class="btn sm primary" data-send="' + c.id + '">开始发送</button>' : '') +
        (c.status === 'RUNNING' ? '<button class="btn sm" data-pause="' + c.id + '">暂停</button>' : '') +
        (c.status === 'PAUSED' ? '<button class="btn sm" data-resume="' + c.id + '">继续</button>' : '') +
        '<button class="btn sm" data-msgs="' + c.id + '">明细</button>' +
      '</td></tr>').join('');

  $('#mail-body').innerHTML =
    '<div class="toolbar"><span class="hint">任务创建时会把目标联系人快照下来，后续改名单不影响已发出的任务。</span>' +
      '<div class="spacer"></div>' +
      (can('api:mail:write') ? '<button class="btn primary" id="cp-new">新建任务</button>' : '') + '</div>' +
    '<div class="card"><div class="table-wrap">' +
      (rows ? '<table><thead><tr><th>任务</th><th>模板</th><th>目标</th><th>已提交</th><th>失败</th><th>状态</th><th>创建</th><th>操作</th></tr></thead><tbody>' + rows + '</tbody></table>'
        : emptyBlock('还没有发送任务', '先准备一个模板，再选择客户或标签生成任务')) +
    '</div></div>';

  if ($('#cp-new')) $('#cp-new').onclick = openCampaignForm;

  $$('[data-send]').forEach(b => b.onclick = async () => {
    if (!confirm('确认开始发送？系统会按每分钟速率和每日上限逐封发送，并自动跳过退订/退信名单。')) return;
    try { await api('/api/mail/campaigns/' + b.dataset.send + '/send?confirm=true', { method: 'POST' }); toast('任务已启动'); renderCampaigns(); }
    catch (e) { toast(e.message, true); }
  });
  $$('[data-pause]').forEach(b => b.onclick = async () => {
    try { await api('/api/mail/campaigns/' + b.dataset.pause + '/pause', { method: 'POST' }); toast('已暂停'); renderCampaigns(); }
    catch (e) { toast(e.message, true); }
  });
  $$('[data-resume]').forEach(b => b.onclick = async () => {
    try { await api('/api/mail/campaigns/' + b.dataset.resume + '/resume', { method: 'POST' }); toast('已继续'); renderCampaigns(); }
    catch (e) { toast(e.message, true); }
  });
  $$('[data-msgs]').forEach(b => b.onclick = () => { S.mailTab = 'messages'; S.msgCampaign = b.dataset.msgs; renderMail($('#view')); });
}

async function openCampaignForm() {
  const templates = await api('/api/mail/templates?page=1&size=100');
  const opts = (templates.items || []).map(t => '<option value="' + t.id + '">' + esc(t.name) + '</option>').join('');
  if (!opts) return toast('请先创建邮件模板', true);

  openModal('新建发送任务',
    field('任务名称 *', 'cp-name', 'text', '', '例如 2026-12 美国食品进口商') +
    '<label class="field">邮件模板<select id="cp-template">' + opts + '</select></label>' +
    '<div class="grid-2">' +
      '<label class="field">选人方式<select id="cp-mode"><option value="tag">按标签</option><option value="ids">指定客户 ID</option></select></label>' +
      '<label class="field">标签 / 客户 ID<input id="cp-target" placeholder="如 prospect 或 1,2,3"></label>' +
    '</div>' +
    '<div class="grid-2">' +
      field('每分钟上限', 'cp-rate', 'number', '20', '默认 20') +
      field('每日上限', 'cp-daily', 'number', '200', '默认 200') +
    '</div>' +
    '<p class="hint">只会发给已订阅且有邮箱的联系人；命中全局抑制名单的会直接标记为 SUPPRESSED。</p>',
    '<button class="btn" data-close="1">取消</button><button class="btn primary" id="cp-save">创建任务</button>');

  $('#cp-save').onclick = async () => {
    const name = $('#cp-name').value.trim();
    if (!name) return toast('任务名称不能为空', true);
    const body = {
      name,
      templateId: Number($('#cp-template').value),
      ratePerMinute: Number($('#cp-rate').value) || 20,
      dailyLimit: Number($('#cp-daily').value) || 200
    };
    const mode = $('#cp-mode').value;
    const raw = $('#cp-target').value.trim();
    if (mode === 'tag') body.tag = raw;
    else body.customerIds = raw.split(/[,，\s]+/).filter(Boolean).map(Number);
    try {
      const c = await api('/api/mail/campaigns', { method: 'POST', body });
      closeModal();
      if (!c.totalTargets) {
        toast('任务已创建，但没有匹配到可发送的联系人：检查标签、客户是否有邮箱、是否已退订', true);
      } else {
        toast('任务已创建（目标 ' + c.totalTargets + ' 人），确认无误后点「开始发送」');
      }
      renderCampaigns();
    } catch (e) { toast(e.message, true); }
  };
}

async function renderTemplates() {
  const data = await api('/api/mail/templates?page=1&size=100');
  S.templates = data.items || [];
  const rows = (data.items || []).map(t =>
    '<tr><td><b>' + esc(t.name) + '</b></td><td>' + esc(t.subject) + '</td>' +
      '<td style="max-width:420px;color:var(--muted)">' + esc((t.textBody || '').slice(0, 90)) + '</td>' +
      '<td>' + dt(t.updatedAt) + '</td>' +
      '<td class="actions">' +
        (can('api:mail:template') ? '<button class="btn sm" data-tpl="' + t.id + '">编辑</button>' : '') +
        (can('api:mail:template') ? '<button class="btn sm danger" data-tpl-del="' + t.id + '">删除</button>' : '') +
      '</td></tr>').join('');

  $('#mail-body').innerHTML =
    '<div class="toolbar"><span class="hint">支持占位符 {{name}} / {{company}} / {{email}}</span><div class="spacer"></div>' +
      (can('api:mail:template') ? '<button class="btn primary" id="tpl-new">新建模板</button>' : '') + '</div>' +
    '<div class="card"><div class="table-wrap">' +
      (rows ? '<table><thead><tr><th>名称</th><th>主题</th><th>正文摘要</th><th>更新时间</th><th>操作</th></tr></thead><tbody>' + rows + '</tbody></table>'
        : emptyBlock('还没有模板', '模板是发送任务的前置条件，建议先写一封 80 词以内的开发信')) +
    '</div></div>';

  if ($('#tpl-new')) $('#tpl-new').onclick = () => openTemplateForm();
  $$('[data-tpl]').forEach(b => b.onclick = () => openTemplateForm(Number(b.dataset.tpl)));
  $$('[data-tpl-del]').forEach(b => b.onclick = async () => {
    if (!confirm('确认删除这个模板？已创建的任务不受影响。')) return;
    try { await api('/api/mail/templates/' + b.dataset.tplDel + '?confirm=true', { method: 'DELETE' }); toast('已删除'); renderTemplates(); }
    catch (e) { toast(e.message, true); }
  });
}

async function openTemplateForm(id) {
  let t = { name: '', subject: '', textBody: '' };
  if (id) {
    t = (S.templates || []).find(x => Number(x.id) === Number(id));
    if (!t) return toast('模板已刷新，请重新打开', true);
  }
  openModal(id ? '编辑模板' : '新建模板',
    field('模板名称 *', 'tp-name', 'text', t.name, '内部识别用') +
    field('邮件主题 *', 'tp-subject', 'text', t.subject, 'Quick question about {{company}}') +
    field('正文', 'tp-body', 'textarea', t.textBody, 'Hi {{name}}, …'),
    '<button class="btn" data-close="1">取消</button><button class="btn primary" id="tp-save">保存</button>');
  $('#tp-body').style.minHeight = '220px';
  $('#tp-save').onclick = async () => {
    const body = { name: $('#tp-name').value.trim(), subject: $('#tp-subject').value.trim(), textBody: $('#tp-body').value };
    if (!body.name || !body.subject) return toast('名称和主题不能为空', true);
    try {
      if (id) await api('/api/mail/templates/' + id, { method: 'PUT', body });
      else await api('/api/mail/templates', { method: 'POST', body });
      closeModal(); toast('已保存'); renderTemplates();
    } catch (e) { toast(e.message, true); }
  };
}

async function renderMessages() {
  const cid = S.msgCampaign || '';
  const qs = new URLSearchParams({ page: 1, size: 100 });
  if (cid) qs.set('campaignId', cid);
  const data = await api('/api/mail/messages?' + qs.toString());
  const rows = (data.items || []).map(m =>
    '<tr><td>' + m.id + '</td><td>' + esc(m.email) + '</td><td>' + esc(m.subject) + '</td>' +
      '<td>' + statusTag(m.status) + '</td><td>' + num(m.retryCount) + '</td>' +
      '<td style="color:var(--muted)">' + esc(m.lastError || '') + '</td>' +
      '<td>' + dt(m.sentAt) + '</td>' +
      '<td class="actions"><button class="btn sm" data-attempts="' + m.id + '">尝试记录</button></td></tr>').join('');

  $('#mail-body').innerHTML =
    '<div class="toolbar"><input id="msg-cid" placeholder="任务 ID" value="' + esc(cid) + '" style="width:110px">' +
      '<button class="btn" id="msg-filter">筛选</button><button class="btn" id="msg-all">全部</button>' +
      '<div class="spacer"></div><span class="hint">SENT 只代表服务商已接受，送达/退信要看后续回执。</span></div>' +
    '<div class="card"><div class="table-wrap">' +
      (rows ? '<table><thead><tr><th>ID</th><th>收件人</th><th>主题</th><th>状态</th><th>重试</th><th>最后错误</th><th>发送时间</th><th></th></tr></thead><tbody>' + rows + '</tbody></table>'
        : emptyBlock('没有发送记录', '启动一个任务后，这里会出现每一封邮件的状态')) +
    '</div></div>';

  $('#msg-filter').onclick = () => { S.msgCampaign = $('#msg-cid').value.trim(); renderMessages(); };
  $('#msg-all').onclick = () => { S.msgCampaign = ''; renderMessages(); };
  $$('[data-attempts]').forEach(b => b.onclick = async () => {
    try {
      const list = await api('/api/mail/messages/' + b.dataset.attempts + '/attempts');
      openModal('发送尝试记录',
        (list || []).length ? '<table><thead><tr><th>#</th><th>结果</th><th>错误码</th><th>详情</th><th>时间</th></tr></thead><tbody>' +
          list.map(a => '<tr><td>' + a.attemptNo + '</td><td>' + esc(a.result) + '</td><td>' + esc(a.errorCode || '') + '</td><td>' + esc(a.detail || '') + '</td><td>' + dt(a.createdAt) + '</td></tr>').join('') + '</tbody></table>'
          : '<p class="hint">还没有尝试记录。</p>',
        '<button class="btn" data-close="1">关闭</button>');
    } catch (e) { toast(e.message, true); }
  });
}

async function renderSuppressions() {
  const data = await api('/api/mail/suppressions?page=1&size=100');
  const rows = (data.items || []).map(s =>
    '<tr><td>' + esc(s.email) + '</td><td>' + esc(s.reason) + '</td><td>' + esc(s.source || '-') + '</td>' +
      '<td>' + dt(s.createdAt) + '</td>' +
      '<td class="actions"><button class="btn sm" data-unsuppress="' + s.id + '">移出</button></td></tr>').join('');

  $('#mail-body').innerHTML =
    '<div class="toolbar"><span class="hint">退订、硬退信、投诉都会自动进入这里，且对所有任务生效。</span>' +
      '<div class="spacer"></div>' +
      '<input id="sp-email" placeholder="手动加入的邮箱" style="width:220px">' +
      '<button class="btn" id="sp-add">加入名单</button></div>' +
    '<div class="card"><div class="table-wrap">' +
      (rows ? '<table><thead><tr><th>邮箱</th><th>原因</th><th>来源</th><th>加入时间</th><th></th></tr></thead><tbody>' + rows + '</tbody></table>'
        : emptyBlock('名单为空', '收到退订或硬退信后会自动出现')) +
    '</div></div>';

  $('#sp-add').onclick = async () => {
    const email = $('#sp-email').value.trim();
    if (!email) return;
    try { await api('/api/mail/suppressions', { method: 'POST', body: { email, reason: 'MANUAL', note: '手动加入' } }); toast('已加入'); renderSuppressions(); }
    catch (e) { toast(e.message, true); }
  };
  $$('[data-unsuppress]').forEach(b => b.onclick = async () => {
    if (!confirm('确认移出？移出后该邮箱可能再次收到开发信。')) return;
    try { await api('/api/mail/suppressions/' + b.dataset.unsuppress, { method: 'DELETE' }); toast('已移出'); renderSuppressions(); }
    catch (e) { toast(e.message, true); }
  });
}

/* ---------------- 海关数据 ---------------- */
async function renderTrade(view) {
  const q = S.tradeQ;
  let data = { items: [], total: 0 };
  if (q) data = await api('/api/local/trade/search?q=' + encodeURIComponent(q) + '&page=1&size=20');
  const stats = await api('/api/local/trade/stats').catch(() => ({}));

  const rows = (data.items || []).map(c =>
    '<tr><td><b>' + esc(c.name) + '</b><div style="color:var(--muted);font-size:11.5px">' + esc(c.address || '') + '</div></td>' +
      '<td>' + esc(c.country || '-') + '</td><td>' + esc(c.primaryHs || '-') + '</td>' +
      '<td>' + num(c.totalShipments) + '</td><td>' + esc(c.mostRecentShipment || '-') + '</td>' +
      '<td class="actions"><button class="btn sm" data-company="' + esc(c.key) + '">提单</button></td></tr>').join('');

  view.innerHTML =
    '<div class="toolbar"><input type="search" id="t-q" placeholder="公司名 / 关键词，如 coffee" value="' + esc(q) + '" style="width:280px">' +
      '<button class="btn primary" id="t-search">搜索</button>' +
      '<div class="spacer"></div>' +
      '<span class="hint">本地库：公司 ' + num(stats.companies) + ' · 提单 ' + num(stats.bols) + '</span></div>' +
    '<div class="card"><div class="table-wrap">' +
      (rows ? '<table><thead><tr><th>公司</th><th>国家</th><th>主要 HS</th><th>提单数</th><th>最近到港</th><th></th></tr></thead><tbody>' + rows + '</tbody></table>'
        : emptyBlock(q ? '没有匹配的公司' : '输入关键词查本地海关数据', '数据来自公开提单接口，采集后落本地库，可反复查询')) +
    '</div></div>';

  $('#t-search').onclick = () => { S.tradeQ = $('#t-q').value.trim(); route(); };
  $('#t-q').addEventListener('keydown', e => { if (e.key === 'Enter') $('#t-search').click(); });
  $$('[data-company]').forEach(b => b.onclick = () => openCompanyBols(b.dataset.company));
}

async function openCompanyBols(key) {
  const [c, bols] = await Promise.all([
    api('/api/local/trade/company?key=' + encodeURIComponent(key)),
    api('/api/local/trade/company/bols?key=' + encodeURIComponent(key) + '&page=1&size=50')
  ]);
  const rows = (bols.items || []).map(b =>
    '<tr><td>' + esc(b.bol_number) + '</td><td>' + esc(b.arrival_date || '-') + '</td>' +
      '<td>' + esc(b.supplier_name || '-') + '</td><td>' + esc(b.entry_port || '-') + '</td>' +
      '<td>' + esc((b.hs_codes || []).join ? (b.hs_codes || []).join(', ') : (b.hs_codes || '-')) + '</td>' +
      '<td>' + esc((b.products || '').slice(0, 60)) + '</td></tr>').join('');

  const info = '<div class="detail-grid">' + dv('公司', c.name) + dv('国家', c.country) + dv('类型', c.type) +
    dv('官网', c.website) + dv('邮箱', c.email) + dv('电话', c.phone) +
    dv('主要 HS', c.primaryHs) + dv('提单数', c.totalShipments) + dv('最近到港', c.mostRecentShipment) + '</div>' +
    (can('api:customer:write') ? '<div style="margin-top:12px"><button class="btn primary sm" id="to-cust">存为客户并去重</button></div>' : '');

  openModal(c.name + ' · 提单',
    info + '<div class="section-title">提单明细</div>' +
    (rows ? '<div class="table-wrap"><table><thead><tr><th>提单号</th><th>到港</th><th>供应商</th><th>进口港</th><th>HS</th><th>产品</th></tr></thead><tbody>' + rows + '</tbody></table></div>' : '<p class="hint">本地暂无提单</p>'),
    '<button class="btn" data-close="1">关闭</button>', { wide: true });

  if ($('#to-cust')) $('#to-cust').onclick = () => {
    closeModal();
    openCustomerForm();
    setTimeout(() => {
      if ($('#f-name')) { $('#f-name').value = c.name || ''; $('#f-country').value = c.country || ''; $('#f-website').value = c.website || ''; $('#f-industry').value = ''; }
    }, 30);
  };
}

/* ---------------- 系统管理 ---------------- */
async function renderSystem(view) {
  view.innerHTML =
    '<div class="tabs">' + ['users', 'roles', 'audit', 'account'].map(k =>
      '<button class="' + (S.sysTab === k ? 'active' : '') + '" data-sys="' + k + '">' +
      ({ users: '账号', roles: '角色权限', audit: '审计日志', account: '我的账号' })[k] + '</button>').join('') +
    '</div><div id="sys-body"><div class="loading">加载中…</div></div>';
  $$('[data-sys]').forEach(b => b.onclick = () => { S.sysTab = b.dataset.sys; renderSystem($('#view')); });

  if (S.sysTab === 'users') return renderUsers();
  if (S.sysTab === 'roles') return renderRoles();
  if (S.sysTab === 'audit') return renderAudit();
  return renderAccount();
}

async function renderUsers() {
  if (!can('api:user:manage')) { $('#sys-body').innerHTML = emptyBlock('没有账号管理权限', '需要 api:user:manage 权限点'); return; }
  const data = await api('/api/users?page=1&size=100');
  const rows = (data.items || []).map(u =>
    '<tr><td><b>' + esc(u.username) + '</b></td><td>' + esc(u.displayName || '-') + '</td>' +
      '<td>' + esc((u.roles || []).join(', ')) + '</td><td>' + esc(u.department || '-') + '</td>' +
      '<td>' + statusTag(u.status) + '</td><td>' + dt(u.lastLoginAt) + '</td>' +
      '<td class="actions">' +
        (u.status === 'ACTIVE' ? '<button class="btn sm" data-disable="' + u.id + '">停用</button>' : '<button class="btn sm" data-enable="' + u.id + '">启用</button>') +
        '<button class="btn sm" data-reset="' + u.id + '">重置密码</button>' +
      '</td></tr>').join('');

  $('#sys-body').innerHTML =
    '<div class="toolbar"><span class="hint">初始密码只显示一次，请线下转达给本人。</span><div class="spacer"></div>' +
      '<button class="btn primary" id="u-new">新建账号</button></div>' +
    '<div class="card"><div class="table-wrap">' +
      (rows ? '<table><thead><tr><th>账号</th><th>姓名</th><th>角色</th><th>部门</th><th>状态</th><th>最近登录</th><th>操作</th></tr></thead><tbody>' + rows + '</tbody></table>'
        : emptyBlock('没有账号', '')) + '</div></div>' +
    '<div class="card"><div class="card-head"><h3>登录会话</h3></div><div id="sessions" class="card-body"></div></div>';

  $('#u-new').onclick = openUserForm;
  $$('[data-disable]').forEach(b => b.onclick = async () => {
    if (!confirm('停用后该账号立即无法登录，确认？')) return;
    try { await api('/api/users/' + b.dataset.disable + '/disable', { method: 'POST' }); toast('已停用'); renderUsers(); } catch (e) { toast(e.message, true); }
  });
  $$('[data-enable]').forEach(b => b.onclick = async () => {
    try { await api('/api/users/' + b.dataset.enable + '/enable', { method: 'POST' }); toast('已启用'); renderUsers(); } catch (e) { toast(e.message, true); }
  });
  $$('[data-reset]').forEach(b => b.onclick = async () => {
    if (!confirm('重置后旧密码立即失效，新密码只显示一次。确认？')) return;
    try {
      const r = await api('/api/users/' + b.dataset.reset + '/reset-password', { method: 'POST' });
      openModal('新密码（只显示一次）', '<p style="font-size:20px;font-weight:600;letter-spacing:1px">' + esc(r.initialPassword) + '</p><p class="hint">请立即复制并通过线下渠道转达。</p>', '<button class="btn primary" data-close="1">我已保存</button>');
    } catch (e) { toast(e.message, true); }
  });

  try {
    const sessions = await api('/api/auth/sessions');
    $('#sessions').innerHTML = (sessions || []).length
      ? '<table><thead><tr><th>登录时间</th><th>IP</th><th>设备</th><th>过期</th><th></th></tr></thead><tbody>' +
        sessions.map(s => '<tr><td>' + dt(s.createdAt) + '</td><td>' + esc(s.ip || '-') + '</td><td style="max-width:360px">' + esc((s.userAgent || '').slice(0, 60)) + '</td><td>' + dt(s.expiresAt) + '</td>' +
          '<td><button class="btn sm danger" data-kill="' + esc(s.token) + '">强制下线</button></td></tr>').join('') + '</tbody></table>'
      : '<p class="hint">当前没有活跃会话。</p>';
    $$('[data-kill]').forEach(b => b.onclick = async () => {
      if (!confirm('强制下线该设备？')) return;
      try { await api('/api/auth/sessions/' + b.dataset.kill, { method: 'DELETE' }); toast('已下线'); renderUsers(); } catch (e) { toast(e.message, true); }
    });
  } catch (e) { $('#sessions').innerHTML = '<p class="hint">' + esc(e.message) + '</p>'; }
}

async function openUserForm() {
  const roles = await api('/api/roles');
  openModal('新建账号',
    field('登录名 *', 'nu-username', 'text', '', '拼音或工号') +
    field('姓名', 'nu-name', 'text', '', '显示名称') +
    field('邮箱', 'nu-email', 'text', '', 'name@company.com') +
    field('部门', 'nu-dept', 'text', '', '销售一部') +
    '<label class="field">角色<select id="nu-role">' + roles.map(r => '<option value="' + esc(r.code) + '">' + esc(r.name) + '</option>').join('') + '</select></label>',
    '<button class="btn" data-close="1">取消</button><button class="btn primary" id="nu-save">创建</button>');

  $('#nu-save').onclick = async () => {
    try {
      const r = await api('/api/users', {
        method: 'POST',
        body: { username: $('#nu-username').value.trim(), displayName: $('#nu-name').value.trim(), email: $('#nu-email').value.trim(), department: $('#nu-dept').value.trim(), roleCode: $('#nu-role').value }
      });
      closeModal();
      openModal('初始密码（只显示一次）', '<p style="font-size:20px;font-weight:600">' + esc(r.initialPassword) + '</p><p class="hint">账号 ' + esc(r.username) + '，首次登录需修改密码。</p>', '<button class="btn primary" data-close="1">我已保存</button>');
      renderUsers();
    } catch (e) { toast(e.message, true); }
  };
}

async function renderRoles() {
  if (!can('api:role:manage')) { $('#sys-body').innerHTML = emptyBlock('没有角色管理权限', '需要 api:role:manage 权限点'); return; }
  const [roles, catalog] = await Promise.all([api('/api/roles'), api('/api/roles/permissions')]);
  const groups = {};
  (catalog || []).forEach(p => { (groups[p.type] = groups[p.type] || []).push(p); });
  const typeName = { MENU: '菜单', PAGE: '页面', API: '接口', DATA: '数据', FIELD: '字段', EXPORT: '导出' };

  const body = roles.map(r =>
    '<div class="card" style="margin-bottom:14px"><div class="card-head"><h3>' + esc(r.name) + ' <span class="tag">' + esc(r.code) + '</span></h3>' +
      '<button class="btn sm primary" data-save-role="' + esc(r.code) + '">保存</button></div><div class="card-body" data-role="' + esc(r.code) + '">' +
      Object.keys(groups).map(t => '<div class="section-title">' + esc(typeName[t] || t) + '</div><div style="display:flex;flex-wrap:wrap;gap:8px 16px">' +
        groups[t].map(p => '<label style="font-size:12.5px;color:var(--muted)"><input type="checkbox" value="' + esc(p.code) + '"' +
          ((r.permissions || []).includes(p.code) ? ' checked' : '') + '> ' + esc(p.name || p.code) + '</label>').join('') + '</div>').join('') +
      '</div></div>').join('');

  $('#sys-body').innerHTML = '<p class="hint" style="margin-bottom:12px">六类权限：菜单 / 页面 / 接口 / 数据 / 字段 / 导出。接口权限同时由后端拦截器校验，改完立即生效（60 秒缓存）。</p>' + body;

  $$('[data-save-role]').forEach(btn => btn.onclick = async () => {
    const code = btn.dataset.saveRole;
    const box = $('[data-role="' + code + '"]');
    const codes = $$('input[type=checkbox]:checked', box).map(i => i.value);
    if (!confirm('保存后该角色下的所有账号立即按新权限生效，确认？')) return;
    try { await api('/api/roles/' + code + '/permissions', { method: 'POST', body: { codes } }); toast('已保存 ' + codes.length + ' 个权限点'); }
    catch (e) { toast(e.message, true); }
  });
}

async function renderAudit() {
  if (!can('api:audit:read')) { $('#sys-body').innerHTML = emptyBlock('没有审计查看权限', '需要 api:audit:read 权限点'); return; }
  const q = S.auditQ || {};
  const qs = new URLSearchParams({ page: 1, size: 100 });
  if (q.username) qs.set('username', q.username);
  if (q.action) qs.set('action', q.action);
  const data = await api('/api/audit?' + qs.toString());
  const rows = (data.items || []).map(a =>
    '<tr><td>' + dt(a.createdAt) + '</td><td>' + esc(a.username) + '</td><td>' + esc(a.action) + '</td>' +
      '<td>' + esc(a.targetType || '') + ' ' + esc(a.targetId || '') + '</td>' +
      '<td>' + esc((a.detail || '').slice(0, 60)) + '</td><td>' + esc(a.ip || '') + '</td>' +
      '<td>' + (a.result === 'OK' ? '<span class="tag ok">成功</span>' : '<span class="tag bad">' + esc(a.result || '失败') + '</span>') + '</td></tr>').join('');

  $('#sys-body').innerHTML =
    '<div class="toolbar"><input id="a-user" placeholder="操作人" value="' + esc(q.username || '') + '" style="width:140px">' +
      '<input id="a-action" placeholder="动作关键词" value="' + esc(q.action || '') + '" style="width:160px">' +
      '<button class="btn" id="a-search">查询</button></div>' +
    '<div class="card"><div class="table-wrap">' +
      (rows ? '<table><thead><tr><th>时间</th><th>操作人</th><th>动作</th><th>对象</th><th>摘要</th><th>IP</th><th>结果</th></tr></thead><tbody>' + rows + '</tbody></table>'
        : emptyBlock('没有审计记录', '所有写操作都会自动记录')) + '</div></div>';

  $('#a-search').onclick = () => { S.auditQ = { username: $('#a-user').value.trim(), action: $('#a-action').value.trim() }; renderAudit(); };
}

async function renderAccount() {
  $('#sys-body').innerHTML =
    '<div class="card"><div class="card-head"><h3>我的信息</h3></div><div class="card-body">' +
      '<div class="detail-grid">' + dv('账号', S.me.username) + dv('姓名', S.me.displayName) + dv('部门', S.me.department) +
      dv('角色', (S.me.roles || []).join(', ')) + dv('权限点', S.perms.size + ' 个') + dv('管理员', S.isAdmin ? '是' : '否') + '</div>' +
    '</div></div>' +
    '<div class="card"><div class="card-head"><h3>修改密码</h3></div><div class="card-body">' +
      '<div class="grid-2">' + field('当前密码', 'pw-old', 'password') + field('新密码', 'pw-new', 'password') + '</div>' +
      '<p class="hint">至少 8 位，建议大小写字母 + 数字 + 符号。修改后所有会话失效，需要重新登录。</p>' +
      '<button class="btn primary" id="pw-save" style="margin-top:10px">修改密码</button>' +
    '</div></div>';

  $('#pw-save').onclick = async () => {
    try {
      await api('/api/auth/change-password', { method: 'POST', body: { oldPassword: $('#pw-old').value, newPassword: $('#pw-new').value } });
      toast('密码已修改，请重新登录');
      setTimeout(doLogout, 800);
    } catch (e) { toast(e.message, true); }
  };
}

/* ---------------- 启动 ---------------- */
$('#login-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  $('#login-error').textContent = '';
  try {
    await doLogin($('#login-user').value.trim(), $('#login-pass').value);
  } catch (err) {
    $('#login-error').textContent = err.message;
  }
});

$('#btn-logout').onclick = async () => {
  try { await api('/api/auth/logout', { method: 'POST' }); } catch (e) { /* ignore */ }
  doLogout();
};

window.addEventListener('hashchange', route);

(async function boot() {
  if (!S.token) { showLogin(); return; }
  try {
    await loadMe();
    showShell();
    route();
  } catch (e) {
    doLogout();
  }
})();
