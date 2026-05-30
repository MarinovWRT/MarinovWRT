/* ═══════════════════════════════════════════════════
   app.js — núcleo: auth, tabs, modal, toast, init
   Depende de: api.js, tab-*.js (carregados antes)
═══════════════════════════════════════════════════ */

'use strict';

/* ════════════════════════════════════════════════
   ESCAPE HTML — global, usado por todos os módulos
════════════════════════════════════════════════ */
function h(str) {
  if (str == null) return '';
  return String(str)
    .replace(/&/g,'&amp;').replace(/</g,'&lt;')
    .replace(/>/g,'&gt;').replace(/"/g,'&quot;')
    .replace(/'/g,'&#39;');
}

/* ════════════════════════════════════════════════
   TOAST
════════════════════════════════════════════════ */
const Toast = (() => {
  let timer;
  const el = () => document.getElementById('toast');

  function show(msg, type = '') {
    const t = el();
    t.textContent = msg;
    t.className = `toast${type ? ' t-' + type : ''}`;
    t.removeAttribute('hidden');
    clearTimeout(timer);
    timer = setTimeout(() => t.setAttribute('hidden', ''), 3200);
  }
  return { show };
})();

/* ════════════════════════════════════════════════
   MODAL
════════════════════════════════════════════════ */
const Modal = (() => {
  let _onConfirm = null;

  function open({ title, body, confirmLabel = 'Confirmar', confirmClass = 'btn-primary',
                  showCancel = true, onConfirm = null, onOpen = null }) {
    document.getElementById('modal-title').textContent = title;
    document.getElementById('modal-body').innerHTML    = body;

    const okBtn = document.getElementById('modal-ok');
    okBtn.textContent = confirmLabel;
    okBtn.className   = confirmClass;

    document.getElementById('modal-cancel').hidden = !showCancel;
    document.getElementById('modal-overlay').removeAttribute('hidden');

    _onConfirm = onConfirm;
    if (onOpen) setTimeout(onOpen, 0); // após render do body
  }

  function close() {
    document.getElementById('modal-overlay').setAttribute('hidden', '');
    _onConfirm = null;
  }

  // Eventos do modal
  document.getElementById('modal-ok').addEventListener('click', async () => {
    if (_onConfirm) {
      const result = await _onConfirm();
      if (result === false) return; // mantém modal aberto (erro de validação)
    }
    close();
  });

  document.getElementById('modal-cancel').addEventListener('click', close);
  document.getElementById('modal-x').addEventListener('click', close);
  document.getElementById('modal-overlay').addEventListener('click', e => {
    if (e.target === document.getElementById('modal-overlay')) close();
  });

  return { open, close };
})();

/* ════════════════════════════════════════════════
   TABS
════════════════════════════════════════════════ */
const Tabs = (() => {
  const loaders = {
    overview: () => TabOverview.load(),
    wifi:     () => TabWifi.load(),
    dhcp:     () => TabDhcp.load(),
    firewall: () => TabFirewall.load(),
    system:   () => TabSystem.load(),
  };

  let active = 'overview';

  function switchTo(tabId) {
    active = tabId;

    // Atualiza botões
    document.querySelectorAll('.tab-btn').forEach(b =>
      b.classList.toggle('active', b.dataset.tab === tabId));

    // Atualiza painéis: remove active de todos, ativa o correto
    document.querySelectorAll('.tab-pane').forEach(p => {
      if (p.id === `tab-${tabId}`) {
        p.classList.add('active');
      } else {
        p.classList.remove('active');
      }
    });

    // Carrega conteúdo
    if (loaders[tabId]) loaders[tabId]();
  }

  document.querySelectorAll('.tab-btn').forEach(btn => {
    btn.addEventListener('click', () => switchTo(btn.dataset.tab));
  });

  return { switchTo, active: () => active };
})();

/* ════════════════════════════════════════════════
   AUTENTICAÇÃO
════════════════════════════════════════════════ */
function showLogin() {
  document.getElementById('login-screen').removeAttribute('hidden');
  document.getElementById('app-screen').setAttribute('hidden', '');
}

function showApp(hostname) {
  localStorage.setItem('mwrt_hostname', hostname);
  document.getElementById('login-screen').setAttribute('hidden', '');
  document.getElementById('app-screen').removeAttribute('hidden');
  document.getElementById('hname-badge').textContent = hostname;
  loadSysBar();
  Tabs.switchTo('overview');
}

/* Formulário de login */
document.getElementById('login-form').addEventListener('submit', async e => {
  e.preventDefault();
  const btn    = document.getElementById('login-btn');
  const errBox = document.getElementById('login-err');
  const user   = document.getElementById('inp-user').value.trim();
  const pass   = document.getElementById('inp-pass').value;

  btn.querySelector('.btn-label').hidden  = true;
  btn.querySelector('.spinner').hidden    = false;
  btn.disabled = true;
  errBox.hidden = true;

  try {
    const data = await API.login(user, pass);
    if (data.ok) {
      localStorage.setItem('mwrt_token', data.token);
      showApp(data.hostname || 'MarinovWRT');
    } else {
      errBox.textContent = data.error || 'Credenciais inválidas.';
      errBox.hidden = false;
    }
  } catch {
    errBox.textContent = 'Não foi possível conectar ao roteador.';
    errBox.hidden = false;
  } finally {
    btn.querySelector('.btn-label').hidden = false;
    btn.querySelector('.spinner').hidden   = true;
    btn.disabled = false;
  }
});

/* Logout */
document.getElementById('logout-btn').addEventListener('click', async () => {
  await API.logout().catch(() => {});
  localStorage.removeItem('mwrt_token');
  localStorage.removeItem('mwrt_hostname');
  showLogin();
});

/* ════════════════════════════════════════════════
   STATUS BAR (topbar)
════════════════════════════════════════════════ */
async function loadSysBar() {
  try {
    const d = await API.status();
    if (!d.ok) return;
    document.getElementById('sys-bar').textContent =
      `Uptime: ${d.uptime}  |  Load: ${d.load}  |  RAM: ${d.mem_used_mb}/${d.mem_total_mb} MB`;
    document.getElementById('hname-badge').textContent = d.hostname;
  } catch { /* silencioso */ }
}

/* ════════════════════════════════════════════════
   REBOOT OVERLAY (HTML embutido no body)
════════════════════════════════════════════════ */
document.body.insertAdjacentHTML('beforeend', `
  <div id="reboot-overlay" hidden>
    <div class="rb-icon"><img src="assets/icons/update.png" height="200px"></div>
    <h2>Reiniciando roteador...</h2>
    <div class="rb-sec" id="rb-sec">120s</div>
    <p>A página será recarregada automaticamente.</p>
  </div>`);

/* ════════════════════════════════════════════════
   INICIALIZAÇÃO
════════════════════════════════════════════════ */
(async function init() {
  const token    = localStorage.getItem('mwrt_token');
  const hostname = localStorage.getItem('mwrt_hostname') || 'MarinovWRT';

  if (!token) { showLogin(); return; }

  // Valida token existente
  try {
    const d = await API.status();
    if (d && d.ok) {
      showApp(d.hostname || hostname);
    } else {
      localStorage.removeItem('mwrt_token');
      showLogin();
    }
  } catch {
    localStorage.removeItem('mwrt_token');
    showLogin();
  }
})();