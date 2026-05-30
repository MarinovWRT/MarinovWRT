#!/bin/sh

# ==============================================================================
# 1. CONFIGURAÇÃO DE WI-FI (SSID MarinovWRT + Ativar tudo)
# ==============================================================================

uci set system.@system[0].hostname='MarinovWRT'
uci commit system
# Aplica a alteração do hostname imediatamente
/etc/init.d/system reload

# --- NOVO: Configura o Banner do SSH ---
echo "MarinovWRT 1.0" > /etc/banner
# ---------------------------------------

# Configura as Interfaces (SSID e Habilita)
for iface in $(uci show wireless | grep "=wifi-iface" | cut -d"." -f2 | cut -d"=" -f1); do
    uci set wireless.${iface}.ssid='MarinovWRT'
    uci set wireless.${iface}.disabled='0'
done

# Configura os Dispositivos Físicos (Habilita os rádios)
for dev in $(uci show wireless | grep "=wifi-device" | cut -d"." -f2 | cut -d"=" -f1); do
    uci set wireless.${dev}.disabled='0'
done

# Salva e aplica wireless
uci commit wireless
wifi reload

# ==============================================================================
# 2. CONFIGURAÇÃO SSH (Porta 2007)
# ==============================================================================

uci set dropbear.@dropbear[0].Port='2007'
uci commit dropbear
/etc/init.d/dropbear reload

# ==============================================================================
# 3. CONFIGURAÇÃO DA PÁGINA WEB (Com delay de 90s em Background)
# ==============================================================================

# Executa em subshell () e em background & para não travar o boot do roteador
(
    # Aguarda o LuCI terminar de criar seus arquivos (cgi-bin, luci-static, etc)
    sleep 90

    # Agora sim, limpeza nuclear
    rm -rf /www
    mkdir -p /www /www/cgi-bin

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o arquivo index.html
    cat << 'EOF' > /www/index.html
<!DOCTYPE html>
<html lang="pt-BR">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>MarinovWRT</title>
    <link rel="stylesheet" href="style.css">
</head>
<body>

  <!-- ═══════════════════════════════════════════
       TELA DE LOGIN
  ════════════════════════════════════════════ -->
  <div id="login-screen" class="screen">
    <div class="login-wrap">
      <div class="login-card">
        <div class="login-brand">
          <svg class="brand-hex" viewBox="0 0 60 60" fill="none">
            <polygon points="30,4 54,17 54,43 30,56 6,43 6,17"
              fill="none" stroke="currentColor" stroke-width="2.5"/>
            <polygon points="30,14 46,23 46,41 30,50 14,41 14,23"
              fill="currentColor" opacity=".12"/>
            <text x="30" y="36" text-anchor="middle"
              font-size="18" font-weight="700" fill="currentColor">⬡</text>
          </svg>
          <div>
            <h1>MarinovWRT</h1>
            <p>Painel de Controle</p>
          </div>
        </div>

        <form id="login-form" autocomplete="on" novalidate>
          <div class="field">
            <label for="inp-user">Usuário</label>
            <input type="text" id="inp-user" value="root"
              required autocomplete="username" spellcheck="false">
          </div>
          <div class="field">
            <label for="inp-pass">Senha</label>
            <input type="password" id="inp-pass"
              autocomplete="current-password" placeholder="(deixe vazio se sem senha)">
          </div>
          <div id="login-err" class="msg-error" hidden></div>
          <button type="submit" id="login-btn" class="btn-primary w-full">
            <span class="btn-label">Entrar</span>
            <span class="spinner" hidden></span>
          </button>
        </form>
      </div>
      <footer class="login-foot">
        Desenvolvido por <strong>Gabriel Marinov Baraglio</strong> &nbsp;·&nbsp;
        <a href="https://gitlab.com/GMB8281/" target="_blank">GitLab</a>
      </footer>
    </div>
  </div>

  <!-- ═══════════════════════════════════════════
       APP SHELL (pós-login)
  ════════════════════════════════════════════ -->
  <div id="app-screen" class="screen" hidden>

    <header class="topbar">
      <div class="topbar-l">
        <span class="topbar-logo">MarinovWRT</span>
        <span id="hname-badge" class="hname-badge"></span>
      </div>
      <div class="topbar-r">
        <span id="sys-bar" class="sys-bar"></span>
        <button id="logout-btn" class="btn-ghost">⏻ Sair</button>
      </div>
    </header>

    <nav class="tab-nav" role="tablist">
      <button class="tab-btn active" data-tab="wifi"     role="tab">📶 Wi-Fi</button>
      <button class="tab-btn"        data-tab="dhcp"     role="tab">💻 DHCP</button>
      <button class="tab-btn"        data-tab="firewall" role="tab">🔒 Firewall</button>
      <button class="tab-btn"        data-tab="system"   role="tab">⚙️ Sistema</button>
    </nav>

    <main class="app-main">

      <section id="tab-wifi"     class="tab-pane active" role="tabpanel"></section>
      <section id="tab-dhcp"     class="tab-pane"        role="tabpanel"></section>
      <section id="tab-firewall" class="tab-pane"        role="tabpanel"></section>
      <section id="tab-system"   class="tab-pane"        role="tabpanel"></section>

    </main>
  </div>

  <!-- ═══════════════════════════════════════════
       MODAL
  ════════════════════════════════════════════ -->
  <div id="modal-overlay" class="modal-overlay" hidden role="dialog" aria-modal="true">
    <div class="modal-box">
      <div class="modal-head">
        <h3 id="modal-title"></h3>
        <button class="modal-x" id="modal-x" aria-label="Fechar">✕</button>
      </div>
      <div class="modal-body" id="modal-body"></div>
      <div class="modal-foot" id="modal-foot">
        <button class="btn-secondary" id="modal-cancel">Cancelar</button>
        <button class="btn-primary"   id="modal-ok">Confirmar</button>
      </div>
    </div>
  </div>

  <!-- TOAST -->
  <div id="toast" class="toast" hidden role="status" aria-live="polite"></div>

  <!-- Scripts — ordem importa -->
  <script src="api.js"></script>
  <script src="tab-wifi.js"></script>
  <script src="tab-dhcp.js"></script>
  <script src="tab-firewall.js"></script>
  <script src="tab-system.js"></script>
  <script src="app.js"></script>
</body>
</html>
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o arquivo style.css
    cat << 'EOF' > /www/style.css
/* ═══════════════════════════════════════════════════════════
   MarinovWRT — style.css
   Paleta: azul naval #1a2e5a + ciano #3ec6e0 + branco
   Fonte display: "DM Sans" (Google Fonts), fallback system
═══════════════════════════════════════════════════════════ */

@import url('https://fonts.googleapis.com/css2?family=DM+Sans:wght@400;500;600;700&family=JetBrains+Mono:wght@400;600&display=swap');

*, *::before, *::after { box-sizing: border-box; margin: 0; padding: 0; }

:root {
  --navy:      #1a2e5a;
  --navy-mid:  #243f7a;
  --navy-lite: #2e52a0;
  --cyan:      #3ec6e0;
  --cyan-dim:  #2aa8c0;
  --green:     #22c55e;
  --red:       #ef4444;
  --amber:     #f59e0b;
  --surface:   #ffffff;
  --surface-2: #f1f5fb;
  --surface-3: #e4eaf6;
  --border:    #d0d9ee;
  --text:      #111827;
  --muted:     #6b7280;
  --radius:    12px;
  --radius-lg: 18px;
  --shadow:    0 2px 12px rgba(26,46,90,.09);
  --shadow-lg: 0 8px 32px rgba(26,46,90,.18);
  --font:      'DM Sans', -apple-system, BlinkMacSystemFont, sans-serif;
  --mono:      'JetBrains Mono', 'Fira Code', monospace;
}

html { scroll-behavior: smooth; }

body {
  font-family: var(--font);
  background: var(--surface-2);
  color: var(--text);
  font-size: 15px;
  line-height: 1.55;
  min-height: 100vh;
}

/* ── SCREENS ── */
.screen { display: none; }
.screen:not([hidden]) { display: flex; flex-direction: column; min-height: 100vh; }

/* ══════════════════════════════════════════════
   LOGIN
══════════════════════════════════════════════ */
#login-screen {
  background: linear-gradient(135deg, var(--navy) 0%, var(--navy-mid) 55%, #4a6fa5 100%);
  justify-content: center;
  align-items: center;
  padding: 24px;
}

.login-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 20px;
  width: 100%;
  max-width: 420px;
}

.login-card {
  background: var(--surface);
  border-radius: 22px;
  padding: 44px 40px;
  width: 100%;
  box-shadow: var(--shadow-lg);
}

.login-brand {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 36px;
}

.brand-hex {
  width: 52px; height: 52px;
  color: var(--navy);
  flex-shrink: 0;
}

.login-brand h1 {
  font-size: 1.65rem;
  font-weight: 700;
  color: var(--navy);
  letter-spacing: -.5px;
  line-height: 1.1;
}

.login-brand p {
  font-size: .82rem;
  color: var(--muted);
  margin-top: 2px;
}

.field { margin-bottom: 16px; }

.field label {
  display: block;
  font-size: .78rem;
  font-weight: 700;
  text-transform: uppercase;
  letter-spacing: .06em;
  color: var(--muted);
  margin-bottom: 6px;
}

.field input {
  width: 100%;
  padding: 11px 14px;
  border: 1.5px solid var(--border);
  border-radius: var(--radius);
  font-size: .97rem;
  font-family: var(--font);
  color: var(--text);
  background: var(--surface-2);
  outline: none;
  transition: border-color .18s, box-shadow .18s;
}

.field input:focus {
  border-color: var(--cyan);
  box-shadow: 0 0 0 3px rgba(62,198,224,.18);
}

.login-foot {
  color: rgba(255,255,255,.7);
  font-size: .83rem;
  text-align: center;
}
.login-foot a { color: rgba(255,255,255,.9); }

/* ══════════════════════════════════════════════
   BOTÕES
══════════════════════════════════════════════ */
button { cursor: pointer; font-family: var(--font); border: none; }

.btn-primary {
  display: inline-flex; align-items: center; justify-content: center; gap: 8px;
  background: linear-gradient(135deg, var(--navy) 0%, var(--navy-lite) 100%);
  color: #fff;
  border-radius: var(--radius);
  padding: 11px 22px;
  font-size: .95rem; font-weight: 600;
  transition: opacity .18s, transform .1s, box-shadow .18s;
  box-shadow: 0 2px 8px rgba(26,46,90,.25);
}
.btn-primary:hover { opacity: .92; box-shadow: 0 4px 16px rgba(26,46,90,.3); }
.btn-primary:active { transform: scale(.98); }
.btn-primary:disabled { opacity: .45; cursor: default; pointer-events: none; }

.btn-secondary {
  background: var(--surface-2); color: var(--text);
  border: 1.5px solid var(--border);
  border-radius: var(--radius);
  padding: 10px 20px;
  font-size: .9rem; font-weight: 500;
  transition: background .15s;
}
.btn-secondary:hover { background: var(--border); }

.btn-outline {
  background: transparent; color: var(--navy-mid);
  border: 1.5px solid var(--navy-mid);
  border-radius: var(--radius);
  padding: 7px 16px;
  font-size: .83rem; font-weight: 600;
  transition: background .15s;
}
.btn-outline:hover { background: rgba(36,63,122,.07); }

.btn-danger {
  background: var(--red); color: #fff;
  border-radius: var(--radius);
  padding: 9px 18px;
  font-size: .88rem; font-weight: 600;
  transition: opacity .15s;
}
.btn-danger:hover { opacity: .85; }

.btn-ghost {
  background: rgba(255,255,255,.12); color: rgba(255,255,255,.88);
  border: 1px solid rgba(255,255,255,.25);
  border-radius: var(--radius);
  padding: 7px 14px;
  font-size: .83rem; font-weight: 500;
  transition: background .15s;
}
.btn-ghost:hover { background: rgba(255,255,255,.2); color: #fff; }

.btn-icon {
  background: none; border: none; padding: 6px 8px;
  border-radius: 8px; color: var(--muted);
  font-size: 1.05rem; line-height: 1;
  transition: background .14s, color .14s;
}
.btn-icon:hover { background: var(--surface-3); color: var(--red); }

.btn-sm { padding: 6px 13px; font-size: .82rem; }
.w-full { width: 100%; }

/* Spinner */
.spinner {
  width: 16px; height: 16px;
  border: 2.5px solid rgba(255,255,255,.35);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin .65s linear infinite;
  display: inline-block;
}
@keyframes spin { to { transform: rotate(360deg); } }

/* ══════════════════════════════════════════════
   TOPBAR
══════════════════════════════════════════════ */
.topbar {
  background: linear-gradient(90deg, var(--navy) 0%, var(--navy-mid) 100%);
  display: flex; align-items: center; justify-content: space-between;
  padding: 0 24px; height: 56px;
  box-shadow: 0 2px 10px rgba(0,0,0,.18);
  position: sticky; top: 0; z-index: 100;
}

.topbar-l, .topbar-r { display: flex; align-items: center; gap: 12px; }

.topbar-logo {
  color: #fff; font-size: 1.1rem; font-weight: 700; letter-spacing: -.3px;
}

.hname-badge {
  background: rgba(62,198,224,.25); color: var(--cyan);
  font-size: .72rem; font-weight: 600; letter-spacing: .03em;
  padding: 3px 10px; border-radius: 20px;
}

.sys-bar { color: rgba(255,255,255,.6); font-size: .75rem; }

/* ══════════════════════════════════════════════
   TABS
══════════════════════════════════════════════ */
.tab-nav {
  background: var(--surface);
  display: flex;
  border-bottom: 2px solid var(--border);
  overflow-x: auto;
  padding: 0 16px;
  position: sticky; top: 56px; z-index: 90;
  box-shadow: var(--shadow);
  gap: 2px;
}

.tab-btn {
  background: none; border: none; border-bottom: 3px solid transparent;
  padding: 14px 18px; margin-bottom: -2px;
  font-size: .88rem; font-weight: 600; color: var(--muted);
  white-space: nowrap;
  transition: color .14s, border-color .14s, background .14s;
  border-radius: var(--radius) var(--radius) 0 0;
}
.tab-btn:hover:not(.active) { color: var(--navy); background: var(--surface-2); }
.tab-btn.active { color: var(--navy-mid); border-bottom-color: var(--cyan); }

/* ══════════════════════════════════════════════
   CONTEÚDO PRINCIPAL
══════════════════════════════════════════════ */
.app-main {
  flex: 1;
  padding: 24px;
  max-width: 920px;
  width: 100%;
  margin: 0 auto;
}

.tab-pane { display: none; }
.tab-pane.active { display: block; animation: fade-in .2s ease; }

@keyframes fade-in {
  from { opacity: 0; transform: translateY(6px); }
  to   { opacity: 1; transform: translateY(0); }
}

/* ══════════════════════════════════════════════
   SECTION HEADER (título + ação)
══════════════════════════════════════════════ */
.sec-head {
  display: flex; align-items: center; justify-content: space-between;
  flex-wrap: wrap; gap: 10px; margin-bottom: 20px;
}
.sec-head h2 {
  font-size: 1.15rem; font-weight: 700; color: var(--navy);
}
.sub-label {
  font-size: .73rem; font-weight: 700; text-transform: uppercase;
  letter-spacing: .07em; color: var(--navy-mid);
  margin-bottom: 10px; margin-top: 6px;
}

/* ══════════════════════════════════════════════
   CARDS GENÉRICOS
══════════════════════════════════════════════ */
.card {
  background: var(--surface);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border);
  box-shadow: var(--shadow);
  margin-bottom: 14px;
}

/* ══════════════════════════════════════════════
   RADIO CARD (Wi-Fi)
══════════════════════════════════════════════ */
.radio-card {
  background: var(--surface);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border);
  box-shadow: var(--shadow);
  margin-bottom: 20px;
  overflow: hidden;
}

.radio-head {
  display: flex; align-items: center; justify-content: space-between;
  padding: 16px 20px; flex-wrap: wrap; gap: 10px;
  background: linear-gradient(90deg, var(--navy) 0%, var(--navy-mid) 100%);
  color: #fff;
}
.radio-title { font-size: .97rem; font-weight: 700; }
.radio-meta  { font-size: .76rem; opacity: .72; margin-top: 2px; }
.radio-acts  { display: flex; align-items: center; gap: 10px; }
.radio-state { font-size: .78rem; opacity: .8; }

/* Toggle switch */
.sw { position: relative; display: inline-block; width: 40px; height: 22px; }
.sw input { opacity: 0; width: 0; height: 0; }
.sw-track {
  position: absolute; inset: 0; border-radius: 22px;
  background: rgba(255,255,255,.25); cursor: pointer;
  transition: background .2s;
}
.sw-track::before {
  content: ''; position: absolute;
  width: 16px; height: 16px; left: 3px; bottom: 3px;
  background: #fff; border-radius: 50%;
  transition: transform .2s;
}
.sw input:checked + .sw-track { background: var(--green); }
.sw input:checked + .sw-track::before { transform: translateX(18px); }

/* SSIDs list */
.ssid-list { padding: 14px 20px; display: flex; flex-direction: column; gap: 10px; }

.ssid-card {
  background: var(--surface-2);
  border-radius: 10px; padding: 13px 16px;
  border: 1px solid var(--border);
  display: flex; align-items: center; justify-content: space-between;
  gap: 10px; flex-wrap: wrap;
}
.ssid-info { flex: 1; min-width: 0; }
.ssid-name {
  font-weight: 700; font-size: .93rem;
  overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
}
.badges { display: flex; gap: 5px; flex-wrap: wrap; margin-top: 5px; }

.badge {
  font-size: .68rem; font-weight: 700; padding: 2px 7px;
  border-radius: 20px; text-transform: uppercase; letter-spacing: .03em;
}
.b-enc    { background: #dbeafe; color: #1d4ed8; }
.b-hidden { background: #fef9c3; color: #92400e; }
.b-iso    { background: #ede9fe; color: #6d28d9; }
.b-on     { background: #dcfce7; color: #15803d; }
.b-off    { background: #fee2e2; color: #b91c1c; }

/* ══════════════════════════════════════════════
   TABELAS
══════════════════════════════════════════════ */
.tbl-wrap {
  background: var(--surface);
  border-radius: var(--radius-lg);
  border: 1px solid var(--border);
  box-shadow: var(--shadow);
  overflow: hidden;
  margin-bottom: 20px;
}

table.tbl { width: 100%; border-collapse: collapse; font-size: .88rem; }
table.tbl th {
  text-align: left; padding: 10px 14px;
  background: var(--surface-2); color: var(--muted);
  font-size: .73rem; font-weight: 700;
  text-transform: uppercase; letter-spacing: .05em;
  border-bottom: 2px solid var(--border);
}
table.tbl td {
  padding: 11px 14px;
  border-bottom: 1px solid var(--surface-3);
  word-break: break-all;
}
table.tbl tr:last-child td { border-bottom: none; }
table.tbl tr:hover td { background: var(--surface-2); }
table.tbl code {
  font-family: var(--mono); font-size: .82rem;
  background: var(--surface-3); padding: 2px 6px; border-radius: 5px;
}

/* ══════════════════════════════════════════════
   SISTEMA (sys-grid)
══════════════════════════════════════════════ */
.sys-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 14px; margin-bottom: 24px;
}
.sys-stat {
  background: var(--surface);
  border-radius: var(--radius-lg); border: 1px solid var(--border);
  box-shadow: var(--shadow);
  padding: 20px 16px; text-align: center;
}
.sys-val {
  font-size: 1.45rem; font-weight: 700; color: var(--navy);
  line-height: 1.2; margin-bottom: 4px;
}
.sys-lbl {
  font-size: .73rem; color: var(--muted);
  text-transform: uppercase; letter-spacing: .05em;
}

.danger-zone {
  background: #fff5f5; border: 1.5px solid #fca5a5;
  border-radius: var(--radius-lg); padding: 20px 22px; margin-top: 20px;
}
.danger-zone h3 { font-size: .93rem; font-weight: 700; color: var(--red); margin-bottom: 6px; }
.danger-zone p  { font-size: .85rem; color: var(--muted); margin-bottom: 14px; }

/* ══════════════════════════════════════════════
   MODAL
══════════════════════════════════════════════ */
.modal-overlay {
  position: fixed; inset: 0; background: rgba(0,0,0,.45);
  display: flex; align-items: center; justify-content: center;
  z-index: 500; padding: 20px;
  backdrop-filter: blur(3px);
}
.modal-overlay[hidden] { display: none; }

.modal-box {
  background: var(--surface); border-radius: 20px;
  width: 100%; max-width: 480px;
  box-shadow: var(--shadow-lg);
  animation: pop-in .17s ease;
}
@keyframes pop-in {
  from { transform: scale(.94); opacity: 0; }
  to   { transform: scale(1);   opacity: 1; }
}

.modal-head {
  display: flex; align-items: center; justify-content: space-between;
  padding: 18px 22px; border-bottom: 1px solid var(--border);
}
.modal-head h3 { font-size: 1rem; font-weight: 700; color: var(--navy); }

.modal-x {
  background: none; border: none; font-size: 1rem; color: var(--muted);
  padding: 4px 8px; border-radius: 7px;
  transition: background .13s;
}
.modal-x:hover { background: var(--surface-2); }

.modal-body { padding: 20px 22px; }

.modal-foot {
  display: flex; justify-content: flex-end; gap: 10px;
  padding: 14px 22px; border-top: 1px solid var(--border);
  background: var(--surface-2);
  border-radius: 0 0 20px 20px;
}

/* Campos de formulário (dentro de modal e geral) */
.fg { margin-bottom: 14px; }
.fg label {
  display: block; font-size: .75rem; font-weight: 700;
  text-transform: uppercase; letter-spacing: .05em;
  color: var(--muted); margin-bottom: 5px;
}
.fg input, .fg select, .fg textarea {
  width: 100%; padding: 10px 13px;
  border: 1.5px solid var(--border); border-radius: var(--radius);
  font-size: .93rem; font-family: var(--font); color: var(--text);
  background: var(--surface-2); outline: none;
  transition: border-color .18s, box-shadow .18s;
}
.fg input:focus, .fg select:focus {
  border-color: var(--cyan);
  box-shadow: 0 0 0 3px rgba(62,198,224,.15);
}

/* Validação de senha */
.fg input.inp-valid   { border-color: var(--green); }
.fg input.inp-invalid { border-color: var(--red); }
.fg input.inp-invalid:focus { box-shadow: 0 0 0 3px rgba(239,68,68,.15); }
.inp-hint {
  font-size: .75rem; margin-top: 5px;
  color: var(--muted); transition: color .15s;
}
.inp-hint.hint-ok  { color: var(--green); }
.inp-hint.hint-err { color: var(--red); }

.fg-check {
  display: flex; align-items: center; gap: 8px;
  font-size: .88rem; margin-bottom: 10px; cursor: pointer;
}
.fg-check input[type=checkbox] {
  width: 15px; height: 15px; accent-color: var(--navy-mid);
  cursor: pointer;
}

.form-err {
  color: var(--red); font-size: .82rem; margin-top: 8px;
  padding: 8px 12px; background: #fff5f5;
  border-radius: 8px; border: 1px solid #fca5a5;
}

/* ══════════════════════════════════════════════
   MENSAGENS DE ESTADO (loading / empty)
══════════════════════════════════════════════ */
.msg-loading, .msg-empty {
  text-align: center; color: var(--muted);
  padding: 52px 0; font-size: .92rem;
}
.msg-empty-icon { font-size: 2.4rem; display: block; margin-bottom: 10px; }

.msg-error {
  background: #fff5f5; border: 1px solid #fca5a5;
  color: var(--red); padding: 10px 14px;
  border-radius: var(--radius); font-size: .88rem; margin-bottom: 14px;
}

/* ══════════════════════════════════════════════
   TOAST
══════════════════════════════════════════════ */
.toast {
  position: fixed; bottom: 28px; left: 50%;
  transform: translateX(-50%);
  background: #1a2035; color: #fff;
  padding: 11px 24px; border-radius: 30px;
  font-size: .88rem; font-weight: 500; z-index: 999;
  box-shadow: 0 4px 20px rgba(0,0,0,.25);
  white-space: nowrap;
  animation: toast-up .22s ease;
}
.toast[hidden] { display: none; }
.toast.t-ok  { background: var(--green); }
.toast.t-err { background: var(--red); }

@keyframes toast-up {
  from { opacity: 0; transform: translateX(-50%) translateY(12px); }
  to   { opacity: 1; transform: translateX(-50%) translateY(0); }
}

/* ══════════════════════════════════════════════
   REBOOT OVERLAY
══════════════════════════════════════════════ */
#reboot-overlay {
  position: fixed; inset: 0;
  background: linear-gradient(135deg, var(--navy) 0%, var(--navy-mid) 100%);
  display: flex; flex-direction: column; align-items: center; justify-content: center;
  z-index: 9999; color: #fff; text-align: center; padding: 24px;
}
#reboot-overlay[hidden] { display: none; }
#reboot-overlay .rb-icon { font-size: 3.5rem; margin-bottom: 16px;
  animation: rb-spin 2s linear infinite; }
@keyframes rb-spin { to { transform: rotate(360deg); } }
#reboot-overlay h2 { font-size: 1.5rem; font-weight: 700; margin-bottom: 8px; }
#reboot-overlay .rb-sec { font-size: 3rem; font-weight: 700; font-variant-numeric: tabular-nums;
  color: var(--cyan); margin: 6px 0; }
#reboot-overlay p { color: rgba(255,255,255,.65); font-size: .88rem; }

/* ══════════════════════════════════════════════
   RESPONSIVO
══════════════════════════════════════════════ */
@media (max-width: 600px) {
  .login-card { padding: 32px 22px; }
  .app-main { padding: 14px; }
  .topbar { padding: 0 14px; height: 50px; }
  .sys-bar { display: none; }
  .tab-btn { padding: 11px 12px; font-size: .8rem; }
  .ssid-card { flex-direction: column; align-items: flex-start; }
  .radio-head { flex-direction: column; align-items: flex-start; }
  .modal-box { border-radius: 16px; }
  .toast { width: 90%; white-space: normal; text-align: center; }
  table.tbl th, table.tbl td { padding: 9px 10px; }
}

/* ══════════════════════════════════════════════
   SETTINGS FORM (editor de SSID e Rádio)
══════════════════════════════════════════════ */
.settings-form {
  display: flex; flex-direction: column; gap: 14px;
  max-width: 600px;
  margin: 0 auto;
}

.sf-card {
  background: var(--surface);
  border-radius: var(--radius);
  border: 1px solid var(--border);
  padding: 14px 16px;
  box-shadow: var(--shadow);
}

.sf-switch-row {
  display: flex; align-items: center; justify-content: space-between; gap: 12px;
}

.sf-title  { font-weight: 700; font-size: .92rem; }
.sf-sub    { font-size: .8rem; color: var(--muted); margin-top: 2px; }
.sf-divider { border: none; border-top: 1px solid var(--border); margin: 4px 0; }

.sf-subsection {
  background: var(--surface-2);
  border-radius: var(--radius);
  border: 1px solid var(--border);
  padding: 14px 16px;
  display: flex; flex-direction: column; gap: 12px;
}

/* Switch escuro (para usar dentro de cards brancos) */
.sw-dark { position: relative; display: inline-block; width: 44px; height: 24px; flex-shrink: 0; }
.sw-dark input { opacity: 0; width: 0; height: 0; }
.sw-dark-track {
  position: absolute; inset: 0; border-radius: 24px;
  background: var(--border); cursor: pointer; transition: background .2s;
}
.sw-dark-track::before {
  content: ''; position: absolute;
  width: 18px; height: 18px; left: 3px; bottom: 3px;
  background: #fff; border-radius: 50%;
  transition: transform .2s;
  box-shadow: 0 1px 4px rgba(0,0,0,.2);
}
.sw-dark input:checked + .sw-dark-track { background: var(--navy-mid); }
.sw-dark input:checked + .sw-dark-track::before { transform: translateX(20px); }

/* Cabeçalho com botão de voltar */
.back-header {
  display: flex; align-items: center; gap: 14px;
  max-width: 600px;
  margin: 0 auto 20px auto;
  padding-bottom: 16px;
  border-bottom: 2px solid var(--border);
}
.btn-back {
  background: var(--surface); border: 1.5px solid var(--border);
  border-radius: var(--radius); padding: 8px 14px;
  font-size: .85rem; font-weight: 600; color: var(--navy-mid);
  white-space: nowrap;
  transition: background .14s;
}
.btn-back:hover { background: var(--surface-3); }
.back-titles { flex: 1; min-width: 0; }
.back-title  { font-size: 1.05rem; font-weight: 700; color: var(--navy); }
.back-sub    { font-size: .8rem; color: var(--muted); margin-top: 1px; }

/* Wrapper com botão de olho para senha */
.pw-wrap { position: relative; }
.pw-wrap input { padding-right: 44px; }
.pw-eye {
  position: absolute; right: 10px; top: 50%; transform: translateY(-50%);
  background: none; border: none; cursor: pointer; font-size: 1rem;
  color: var(--muted); padding: 4px; line-height: 1;
}
.pw-eye:hover { color: var(--navy); }

/* Garante que [hidden] nao seja sobrescrito por display de outras classes (ex: .spinner) */
[hidden] { display: none !important; }
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o arquivo api.js
    cat << 'EOF' > /www/api.js
/* ═══════════════════════════════════════════════════
   api.js — camada de comunicação com o CGI backend
═══════════════════════════════════════════════════ */

'use strict';

const API = (() => {
  const BASE = '/cgi-bin/mwrt';

  function token() { return localStorage.getItem('mwrt_token') || ''; }

  async function post(params) {
    const res = await fetch(BASE, {
      method: 'POST',
      body: new URLSearchParams(params),
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  }

  async function get(params) {
    const qs = new URLSearchParams({ ...params, token: token() });
    const res = await fetch(`${BASE}?${qs}`);
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  }

  return {
    /* Auth */
    login:           (user, pass) => post({ action: 'login', user, pass }),
    logout:          ()           => post({ action: 'logout', token: token() }),
    status:          ()           => get({ action: 'status' }),

    /* Wi-Fi — lista */
    wifiList:        ()           => get({ action: 'wifi_list' }),
    /* Wi-Fi — ler config completa de um SSID (inclui senha) */
    wifiGetSsid:     (section)    => get({ action: 'wifi_get_ssid', section }),
    /* Wi-Fi — interfaces UCI disponíveis */
    wifiGetNetworks: ()           => get({ action: 'wifi_get_networks' }),
    /* Wi-Fi — salvar SSID */
    wifiSaveSSID:    p => post({ action: 'wifi_save_ssid',    token: token(), ...p }),
    /* Wi-Fi — excluir SSID */
    wifiDelSsid:     p => post({ action: 'wifi_del_ssid',     token: token(), ...p }),
    /* Wi-Fi — toggle rádio */
    wifiToggleRadio: p => post({ action: 'wifi_toggle_radio', token: token(), ...p }),

    /* Rádio */
    radioGetConfig:  (radio, iface) => get({ action: 'radio_get_config', radio, iface: iface || 'N/A' }),
    radioSave:       p => post({ action: 'radio_save', token: token(), ...p }),

    /* DHCP */
    dhcpList:        ()           => get({ action: 'dhcp_list' }),
    dhcpAddStatic:   p => post({ action: 'dhcp_add_static',   token: token(), ...p }),
    dhcpDelStatic:   p => post({ action: 'dhcp_del_static',   token: token(), ...p }),

    /* Firewall */
    fwList:          ()           => get({ action: 'fw_list' }),
    fwAdd:           p => post({ action: 'fw_add', token: token(), ...p }),
    fwDel:           p => post({ action: 'fw_del', token: token(), ...p }),

    /* Sistema */
    reboot:          ()           => post({ action: 'reboot', token: token() }),
  };
})();
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o arquivo app.js
    cat << 'EOF' > /www/app.js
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
    wifi:     () => TabWifi.load(),
    dhcp:     () => TabDhcp.load(),
    firewall: () => TabFirewall.load(),
    system:   () => TabSystem.load(),
  };

  let active = 'wifi';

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
  Tabs.switchTo('wifi');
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
    <div class="rb-icon">🔄</div>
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
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o arquivo tab-wifi.js
    cat << 'EOF' > /www/tab-wifi.js
/* ═══════════════════════════════════════════════════
   tab-wifi.js — aba Wi-Fi
   Navegação: Lista → Editor de SSID | Editor de Rádio
   Fidelidade ao WifiActivity.kt + RadioSettingsScreen
═══════════════════════════════════════════════════ */

'use strict';

const TabWifi = (() => {

  /* ── estado de navegação interna ── */
  const Nav = {
    view: 'list',         // 'list' | 'ssid' | 'radio'
    ssidSection: null,    // ex: "wireless.default_radio0"
    ssidName: null,
    radioName: null,      // ex: "radio0"
    radioIface: null,     // primeira interface (para WMM)
    radioBand: null,
  };

  function el() { return document.getElementById('tab-wifi'); }

  /* ── navegação ── */
  function goList()  { Nav.view = 'list';  renderView(); }
  function goSsid(section, name) {
    Nav.view = 'ssid'; Nav.ssidSection = section; Nav.ssidName = name;
    renderView();
  }
  function goRadio(radioName, iface, band) {
    Nav.view = 'radio'; Nav.radioName = radioName;
    Nav.radioIface = iface; Nav.radioBand = band;
    renderView();
  }

  async function renderView() {
    switch (Nav.view) {
      case 'list':  await renderList();  break;
      case 'ssid':  await renderSsid();  break;
      case 'radio': await renderRadio(); break;
    }
  }

  /* ────────────────────────────────────────────────
     LISTA: rádios + SSIDs
  ──────────────────────────────────────────────── */
  async function renderList() {
    el().innerHTML = `
      <div class="sec-head">
        <h2>Redes Wi-Fi</h2>
        <button class="btn-outline btn-sm" id="wifi-refresh">↺ Atualizar</button>
      </div>
      <div class="msg-loading">Carregando interfaces Wi-Fi...</div>`;

    try {
      const data = await API.wifiList();
      if (!data.ok) throw new Error(data.error);
      renderListContent(data.radios || []);
    } catch (e) {
      el().innerHTML = `<div class="msg-empty">Erro: ${h(e.message)}</div>`;
    }
  }

  function renderListContent(radios) {
    if (!radios.length) {
      el().innerHTML = `
        <div class="sec-head"><h2>Redes Wi-Fi</h2>
          <button class="btn-outline btn-sm" id="wifi-refresh">↺ Atualizar</button></div>
        <div class="msg-empty"><span class="msg-empty-icon">📡</span>Nenhum rádio encontrado.</div>`;
      el().querySelector('#wifi-refresh').addEventListener('click', () => renderList());
      return;
    }

    el().innerHTML = `
      <div class="sec-head">
        <h2>Redes Wi-Fi</h2>
        <button class="btn-outline btn-sm" id="wifi-refresh">↺ Atualizar</button>
      </div>
      ${radios.map(renderRadioGroup).join('')}`;

    el().querySelector('#wifi-refresh').addEventListener('click', () => renderList());

    /* toggle de rádio */
    el().querySelectorAll('.js-radio-toggle').forEach(cb => {
      cb.addEventListener('change', async function () {
        const radio = this.dataset.radio;
        const dis   = this.checked ? '0' : '1';
        try {
          await API.wifiToggleRadio({ radio, disabled: dis });
          Toast.show(`Rádio ${radio} ${dis === '1' ? 'desligado' : 'ligado'}`, 'ok');
          setTimeout(() => renderList(), 3200);
        } catch {
          Toast.show('Erro ao alterar rádio', 'err');
          this.checked = !this.checked;
        }
      });
    });

    /* editar rádio */
    el().querySelectorAll('.js-edit-radio').forEach(btn => {
      btn.addEventListener('click', () => {
        goRadio(btn.dataset.radio, btn.dataset.iface, btn.dataset.band);
      });
    });

    /* editar SSID */
    el().querySelectorAll('.js-edit-ssid').forEach(btn => {
      btn.addEventListener('click', () => goSsid(btn.dataset.section, btn.dataset.ssid));
    });
  }

  function bandLabel(b) {
    return b === '2g' ? '2.4 GHz' : b === '5g' ? '5 GHz' : b === '6g' ? '6 GHz' : b;
  }

  function encLabel(enc) {
    if (!enc || enc === 'none')   return 'Aberta';
    if (enc === 'psk2+sae' || enc === 'sae-mixed') return 'WPA2+WPA3';
    if (enc.startsWith('sae'))    return 'WPA3';
    if (enc.startsWith('psk2') || enc === 'psk+ccmp') return 'WPA2';
    if (enc.startsWith('psk'))    return 'WPA';
    return enc.toUpperCase();
  }

  function renderRadioGroup(radio) {
    const firstIface = (radio.interfaces || [])[0]?.section?.replace('wireless.', '') || 'N/A';
    return `
      <div class="radio-card">
        <div class="radio-head">
          <div>
            <div class="radio-title">📡 ${h(radio.name.toUpperCase())} — ${bandLabel(radio.band)}</div>
            <div class="radio-meta">Canal: ${h(radio.channel || 'auto')} &nbsp;|&nbsp; ${h(radio.htmode || '')}
              ${radio.country ? '&nbsp;|&nbsp; ' + h(radio.country) : ''}</div>
          </div>
          <div class="radio-acts">
            <button class="btn-ghost btn-sm js-edit-radio"
              data-radio="${h(radio.name)}"
              data-iface="${h(firstIface)}"
              data-band="${h(radio.band)}">⚙ Configurar Rádio</button>
            <label class="sw" title="Ligar/Desligar rádio">
              <input type="checkbox" class="js-radio-toggle"
                data-radio="${h(radio.name)}" ${radio.disabled ? '' : 'checked'}>
              <span class="sw-track"></span>
            </label>
          </div>
        </div>
        <div class="ssid-list">
          ${(radio.interfaces || []).length === 0
            ? '<div class="msg-empty" style="padding:14px 0">Nenhum SSID neste rádio.</div>'
            : (radio.interfaces || []).map(iface => renderSsidRow(iface)).join('')}
        </div>
      </div>`;
  }

  function renderSsidRow(iface) {
    const enc = encLabel(iface.encryption);
    const badges = [
      `<span class="badge b-enc">${h(enc)}</span>`,
      iface.hidden  ? `<span class="badge b-hidden">Oculta</span>`   : '',
      iface.isolate ? `<span class="badge b-iso">Isolada</span>`     : '',
      iface.up      ? `<span class="badge b-on">Ativa</span>`
                    : `<span class="badge b-off">Inativa</span>`,
    ].filter(Boolean).join('');

    return `
      <div class="ssid-card">
        <div class="ssid-info">
          <div class="ssid-name">${h(iface.ssid) || '(sem nome)'}</div>
          <div class="badges">${badges}</div>
        </div>
        <button class="btn-outline btn-sm js-edit-ssid"
          data-section="${h(iface.section)}"
          data-ssid="${h(iface.ssid)}">✏️ Editar</button>
      </div>`;
  }

  /* ────────────────────────────────────────────────
     EDITOR DE SSID — fiel ao SsidSettingsScreen.kt
  ──────────────────────────────────────────────── */
  async function renderSsid() {
    el().innerHTML = `
      ${backHeader(Nav.ssidName || 'SSID', 'Configurações de Rede')}
      <div class="msg-loading">Lendo configuração...</div>`;
    bindBack();

    let cfg, nets;
    try {
      const [r1, r2] = await Promise.all([
        API.wifiGetSsid(Nav.ssidSection),
        API.wifiGetNetworks(),
      ]);
      if (!r1.ok) throw new Error(r1.error);
      cfg  = r1;
      nets = r2.ok ? r2.networks : ['lan', 'wan'];
    } catch (e) {
      el().querySelector('.msg-loading').textContent = 'Erro ao carregar: ' + e.message;
      return;
    }

    /* monta o formulário */
    const encMap = {
      'Sem Senha (Aberto)':        'none',
      'WPA2-PSK':                  'psk2',
      'WPA3-SAE':                  'sae',
      'WPA2-PSK / WPA3-SAE (Misto)': 'sae-mixed',
      'WPA-PSK':                   'psk',
    };
    const encRev = Object.fromEntries(Object.entries(encMap).map(([k,v])=>[v,k]));
    const currentEncLabel = encRev[cfg.encryption] || cfg.encryption;
    const isOpen = cfg.encryption === 'none' || !cfg.encryption;

    const netOptions = nets.map(n =>
      `<option value="${h(n)}" ${n === cfg.network ? 'selected' : ''}>${h(n)}</option>`
    ).join('');

    el().innerHTML = `
      ${backHeader(Nav.ssidName || 'SSID', 'Configurações de Rede')}

      <div class="settings-form">

        <!-- Ativar/Desativar rede -->
        <div class="sf-card sf-switch-row">
          <div>
            <div class="sf-title">Rede ativa</div>
            <div class="sf-sub" id="net-state-lbl">${cfg.disabled ? 'Rede desativada' : 'Rede habilitada'}</div>
          </div>
          <label class="sw-dark">
            <input type="checkbox" id="sf-enabled" ${cfg.disabled ? '' : 'checked'}>
            <span class="sw-dark-track"></span>
          </label>
        </div>

        <hr class="sf-divider">

        <!-- Nome SSID -->
        <div class="fg">
          <label>Nome da Rede (SSID)</label>
          <input type="text" id="sf-ssid" value="${h(cfg.ssid)}" maxlength="32"
            placeholder="Nome da rede">
          <div class="inp-hint" id="sf-ssid-hint"></div>
        </div>

        <!-- Interface UCI -->
        <div class="fg">
          <label>Interface de rede</label>
          <select id="sf-network">${netOptions}</select>
        </div>

        <!-- Seção visível apenas quando rede está habilitada -->
        <div id="sf-enabled-section" ${cfg.disabled ? 'hidden' : ''}>

          <!-- Segurança -->
          <div class="fg">
            <label>Segurança</label>
            <select id="sf-enc">
              ${Object.entries(encMap).map(([label, val]) =>
                `<option value="${val}" ${val === cfg.encryption ? 'selected' : ''}>${label}</option>`
              ).join('')}
            </select>
          </div>

          <!-- Senha — SEMPRE pre-preenchida com a senha atual -->
          <div class="fg" id="sf-key-group" ${isOpen ? 'hidden' : ''}>
            <label>Senha Wi-Fi</label>
            <div class="pw-wrap">
              <input type="password" id="sf-key" value="${h(cfg.key)}"
                autocomplete="new-password" maxlength="63">
              <button type="button" class="pw-eye" id="sf-eye" title="Mostrar/ocultar">👁</button>
            </div>
            <div class="inp-hint" id="sf-key-hint"></div>
          </div>

          <hr class="sf-divider">

          <!-- Switches de opções -->
          <div class="sf-card sf-switch-row" id="sf-hidden-row">
            <div>
              <div class="sf-title">Rede oculta</div>
              <div class="sf-sub">Não transmite o nome da rede (SSID)</div>
            </div>
            <label class="sw-dark">
              <input type="checkbox" id="sf-hidden" ${cfg.hidden ? 'checked' : ''}>
              <span class="sw-dark-track"></span>
            </label>
          </div>

          <div class="sf-card sf-switch-row" id="sf-isolate-row">
            <div>
              <div class="sf-title">Isolamento de clientes</div>
              <div class="sf-sub">Impede comunicação entre dispositivos na rede</div>
            </div>
            <label class="sw-dark">
              <input type="checkbox" id="sf-isolate" ${cfg.isolate ? 'checked' : ''}>
              <span class="sw-dark-track"></span>
            </label>
          </div>

          <hr class="sf-divider">

          <!-- 802.11r Fast Roaming -->
          <div class="sf-card sf-switch-row">
            <div>
              <div class="sf-title">802.11r — Fast Roaming</div>
              <div class="sf-sub">Transição rápida entre pontos de acesso</div>
            </div>
            <label class="sw-dark">
              <input type="checkbox" id="sf-80211r" ${cfg.ieee80211r ? 'checked' : ''}>
              <span class="sw-dark-track"></span>
            </label>
          </div>

          <!-- Opções 802.11r (sub-seção) -->
          <div id="sf-80211r-section" class="sf-subsection" ${cfg.ieee80211r ? '' : 'hidden'}>
            <div class="fg">
              <label>NAS ID</label>
              <input type="text" id="sf-nasid" value="${h(cfg.nasid)}" placeholder="ex: 000000000001">
            </div>
            <div class="fg">
              <label>Mobility Domain (4 hex)</label>
              <input type="text" id="sf-mobdom" value="${h(cfg.mobility_domain)}"
                maxlength="4" placeholder="ex: 4f57">
              <div class="inp-hint" id="sf-mobdom-hint"></div>
            </div>
            <div class="sf-card sf-switch-row">
              <div>
                <div class="sf-title">FT over DS</div>
                <div class="sf-sub">Fast Transition via Distribution System</div>
              </div>
              <label class="sw-dark">
                <input type="checkbox" id="sf-ftovds" ${cfg.ft_over_ds ? 'checked' : ''}>
                <span class="sw-dark-track"></span>
              </label>
            </div>
            <div class="sf-card sf-switch-row">
              <div>
                <div class="sf-title">802.11k — Neighbor Reports</div>
                <div class="sf-sub">Auxilia no roaming informando rádios vizinhos</div>
              </div>
              <label class="sw-dark">
                <input type="checkbox" id="sf-80211k" ${cfg.ieee80211k ? 'checked' : ''}>
                <span class="sw-dark-track"></span>
              </label>
            </div>
          </div>

        </div><!-- /sf-enabled-section -->

        <hr class="sf-divider">

        <!-- Ações -->
        <button class="btn-danger w-full" id="sf-delete-btn">🗑️ Excluir esta rede</button>
        <button class="btn-primary w-full" id="sf-save-btn" style="margin-top:10px">
          <span class="btn-label">Salvar Configurações</span>
          <span class="spinner" hidden></span>
        </button>
        <div id="sf-err" class="form-err" hidden></div>

      </div>`;

    bindBack();
    bindSsidForm(cfg);
  }

  function bindSsidForm(cfg) {
    const $ = id => document.getElementById(id);

    /* mostrar/ocultar senha */
    $('sf-eye').addEventListener('click', () => {
      const inp = $('sf-key');
      inp.type = inp.type === 'password' ? 'text' : 'password';
    });

    /* toggle: rede ativa/desativa */
    $('sf-enabled').addEventListener('change', function () {
      const on = this.checked;
      $('net-state-lbl').textContent = on ? 'Rede habilitada' : 'Rede desativada';
      $('sf-enabled-section').hidden = !on;
      updateSaveBtn();
    });

    /* toggle: criptografia → mostra/oculta campo de senha */
    $('sf-enc').addEventListener('change', function () {
      const open = this.value === 'none';
      $('sf-key-group').hidden = open;
      if (!open && $('sf-key').value === '') {
        // Só valida após o usuário tocar
      }
      updateSaveBtn();
    });

    /* validação da senha em tempo real */
    let keyTouched = false;
    $('sf-key').addEventListener('blur',  () => { keyTouched = true; validateKey(); });
    $('sf-key').addEventListener('input', () => { if (keyTouched) validateKey(); updateSaveBtn(); });

    function validateKey() {
      const enc = $('sf-enc').value;
      if (enc === 'none') { clearKeyHint(); return true; }
      const val = $('sf-key').value;
      const hint = $('sf-key-hint');
      if (val.length === 0) {
        $('sf-key').className = '';
        hint.textContent = 'Campo obrigatório';
        hint.className = 'inp-hint hint-err';
        return false;
      }
      if (val.length < 8) {
        $('sf-key').className = 'inp-invalid';
        hint.textContent = `✗ Mínimo 8 caracteres (${val.length}/8)`;
        hint.className = 'inp-hint hint-err';
        return false;
      }
      if (val.length > 63) {
        $('sf-key').className = 'inp-invalid';
        hint.textContent = `✗ Máximo 63 caracteres (${val.length}/63)`;
        hint.className = 'inp-hint hint-err';
        return false;
      }
      $('sf-key').className = 'inp-valid';
      hint.textContent = `✓ ${val.length} caracteres`;
      hint.className = 'inp-hint hint-ok';
      return true;
    }
    function clearKeyHint() {
      $('sf-key').className = '';
      $('sf-key-hint').textContent = '';
      $('sf-key-hint').className = 'inp-hint';
    }

    /* validação mobility domain */
    let mobTouched = false;
    const mobRe = /^[0-9A-Fa-f]{4}$/;
    $('sf-mobdom').addEventListener('blur',  () => { mobTouched = true; validateMob(); });
    $('sf-mobdom').addEventListener('input', () => { if (mobTouched) validateMob(); updateSaveBtn(); });

    function validateMob() {
      const val = $('sf-mobdom').value;
      const hint = $('sf-mobdom-hint');
      if (!val || mobRe.test(val)) {
        $('sf-mobdom').className = val ? 'inp-valid' : '';
        hint.textContent = '';
        hint.className = 'inp-hint';
        return true;
      }
      $('sf-mobdom').className = 'inp-invalid';
      hint.textContent = '✗ Deve ter exatamente 4 caracteres hexadecimais';
      hint.className = 'inp-hint hint-err';
      return false;
    }

    /* 802.11r toggle */
    $('sf-80211r').addEventListener('change', function () {
      $('sf-80211r-section').hidden = !this.checked;
      /* quando 802.11r ativo: oculta hidden e isolate (igual ao app) */
      const hasR = this.checked;
      if ($('sf-hidden-row'))  $('sf-hidden-row').hidden  = hasR;
      if ($('sf-isolate-row')) $('sf-isolate-row').hidden = hasR;
      updateSaveBtn();
    });
    /* estado inicial */
    if (cfg.ieee80211r) {
      if ($('sf-hidden-row'))  $('sf-hidden-row').hidden  = true;
      if ($('sf-isolate-row')) $('sf-isolate-row').hidden = true;
    }

    /* SSID não pode estar vazio */
    let ssidTouched = false;
    $('sf-ssid').addEventListener('blur',  () => { ssidTouched = true; updateSaveBtn(); });
    $('sf-ssid').addEventListener('input', () => { if (ssidTouched) updateSaveBtn(); });

    function updateSaveBtn() {
      const btn    = $('sf-save-btn');
      const disabled = !$('sf-enabled').checked;
      const ssidOk = $('sf-ssid').value.trim().length > 0;
      const enc    = $('sf-enc').value;
      const isOpen = enc === 'none';
      const key    = $('sf-key').value;
      const keyOk  = isOpen || (key.length >= 8 && key.length <= 63);
      const r80211r = $('sf-80211r').checked;
      const mob    = $('sf-mobdom').value;
      const mobOk  = !r80211r || mobRe.test(mob);

      /* regra idêntica ao Android:
         enabled = !isSaving && isSsidValid &&
                   (config.disabled || (isPasswordValid && (!ieee80211r || isMobilityDomainValid))) */
      const canSave = ssidOk && (disabled || (keyOk && mobOk));
      btn.disabled = !canSave;
    }
    updateSaveBtn();

    /* SALVAR */
    $('sf-save-btn').addEventListener('click', async () => {
      const btn   = $('sf-save-btn');
      const errEl = $('sf-err');
      errEl.hidden = true;

      /* força validação visual antes de submeter */
      keyTouched = true; mobTouched = true; ssidTouched = true;
      updateSaveBtn();
      if (btn.disabled) {
        errEl.textContent = 'Corrija os erros antes de salvar.';
        errEl.hidden = false;
        return;
      }

      btn.querySelector('.btn-label').hidden = true;
      btn.querySelector('.spinner').hidden   = false;
      btn.disabled = true;

      const params = {
        section:          Nav.ssidSection,
        ssid:             $('sf-ssid').value.trim(),
        network:          $('sf-network').value,
        encryption:       $('sf-enc').value,
        key:              $('sf-key').value,
        hidden:           $('sf-hidden').checked  ? '1' : '0',
        isolate:          $('sf-isolate').checked ? '1' : '0',
        disabled:         $('sf-enabled').checked ? '0' : '1',
        device:           cfg.device || '',
        ieee80211r:       $('sf-80211r').checked  ? '1' : '0',
        nasid:            $('sf-nasid')?.value  || '',
        mobility_domain:  $('sf-mobdom')?.value || '',
        ft_over_ds:       $('sf-ftovds')?.checked ? '1' : '0',
        ieee80211k:       $('sf-80211k')?.checked ? '1' : '0',
      };

      try {
        const res = await API.wifiSaveSSID(params);
        if (!res.ok) throw new Error(res.error || 'Erro desconhecido');
        Toast.show('Configuração salva! Aplicando Wi-Fi...', 'ok');
        setTimeout(() => goList(), 3500);
      } catch (e) {
        Toast.show('Erro ao salvar: ' + e.message, 'err');
      } finally {
        btn.querySelector('.btn-label').hidden = false;
        btn.querySelector('.spinner').hidden   = true;
        btn.disabled = false;
      }
    });

    /* DELETAR */
    $('sf-delete-btn').addEventListener('click', () => {
      Modal.open({
        title: 'Excluir Rede',
        body: `<p>Tem certeza que deseja excluir a rede <b>"${h(cfg.ssid)}"</b>?<br>
               Esta ação não pode ser desfeita.</p>`,
        confirmLabel: 'Excluir', confirmClass: 'btn-danger',
        onConfirm: async () => {
          try {
            await API.wifiDelSsid({ section: Nav.ssidSection });
            Toast.show('Rede excluída.', 'ok');
            setTimeout(() => goList(), 2500);
            return true;
          } catch {
            Toast.show('Erro ao excluir rede', 'err');
            return false;
          }
        },
      });
    });
  }

  /* ────────────────────────────────────────────────
     EDITOR DE RÁDIO — fiel ao RadioSettingsScreen.kt
  ──────────────────────────────────────────────── */
  async function renderRadio() {
    el().innerHTML = `
      ${backHeader(Nav.radioBand ? bandLabel(Nav.radioBand) : Nav.radioName, 'Configurações de Rádio')}
      <div class="msg-loading">Lendo configuração do rádio...</div>`;
    bindBack();

    let cfg;
    try {
      const res = await API.radioGetConfig(Nav.radioName, Nav.radioIface);
      if (!res.ok) throw new Error(res.error);
      cfg = res;
    } catch (e) {
      el().querySelector('.msg-loading').textContent = 'Erro: ' + e.message;
      return;
    }

    function buildOptions(list, current) {
      return list.map(v =>
        `<option value="${h(v)}" ${v === current ? 'selected' : ''}>${h(v)}</option>`
      ).join('');
    }

    el().innerHTML = `
      ${backHeader(Nav.radioBand ? bandLabel(Nav.radioBand) : Nav.radioName, 'Configurações de Rádio')}

      <div class="settings-form">

        <div class="fg">
          <label>Canal</label>
          <select id="rf-channel">${buildOptions(cfg.supported_channels, cfg.channel)}</select>
        </div>

        <div class="fg">
          <label>Largura de Canal (HT Mode)</label>
          <select id="rf-htmode">${buildOptions(cfg.supported_htmodes, cfg.htmode)}</select>
        </div>

        <div class="fg">
          <label>País / Regulatório</label>
          <select id="rf-country">
            <option value="" ${!cfg.country ? 'selected' : ''}>Driver Default</option>
            ${COUNTRY_LIST.map(c =>
              `<option value="${h(c.code)}" ${c.code === cfg.country ? 'selected' : ''}>${h(c.name)}</option>`
            ).join('')}
          </select>
        </div>

        <div class="sf-card sf-switch-row">
          <div>
            <div class="sf-title">WMM (Wi-Fi Multimedia)</div>
            <div class="sf-sub">Priorização de tráfego por tipo de mídia</div>
          </div>
          <label class="sw-dark">
            <input type="checkbox" id="rf-wmm" ${cfg.wmm ? 'checked' : ''}>
            <span class="sw-dark-track"></span>
          </label>
        </div>

        <hr class="sf-divider">

        <button class="btn-primary w-full" id="rf-save-btn">
          <span class="btn-label">Salvar Configurações do Rádio</span>
          <span class="spinner" hidden></span>
        </button>

      </div>`;

    bindBack();

    document.getElementById('rf-save-btn').addEventListener('click', async () => {
      const btn = document.getElementById('rf-save-btn');
      btn.querySelector('.btn-label').hidden = true;
      btn.querySelector('.spinner').hidden   = false;
      btn.disabled = true;

      const params = {
        radio:   Nav.radioName,
        iface:   Nav.radioIface || 'N/A',
        channel: document.getElementById('rf-channel').value,
        htmode:  document.getElementById('rf-htmode').value,
        country: document.getElementById('rf-country').value,
        wmm:     document.getElementById('rf-wmm').checked ? '1' : '0',
      };

      try {
        const res = await API.radioSave(params);
        if (!res.ok) throw new Error(res.error);
        Toast.show('Rádio salvo! Recarregando Wi-Fi...', 'ok');
        setTimeout(() => goList(), 3500);
      } catch (e) {
        Toast.show('Erro ao salvar rádio: ' + e.message, 'err');
      } finally {
        btn.querySelector('.btn-label').hidden = false;
        btn.querySelector('.spinner').hidden   = true;
        btn.disabled = false;
      }
    });
  }

  /* ── helpers de layout ── */
  function backHeader(title, sub) {
    return `
      <div class="back-header">
        <button class="btn-back js-back">← Voltar</button>
        <div class="back-titles">
          <div class="back-title">${h(title)}</div>
          <div class="back-sub">${h(sub)}</div>
        </div>
      </div>`;
  }

  function bindBack() {
    el().querySelectorAll('.js-back').forEach(b =>
      b.addEventListener('click', goList));
  }

  /* ── entry point ── */
  async function load() {
    Nav.view = 'list';
    await renderView();
  }

  return { load };
})();

/* ═══════════════════════════════════════════════════
   Lista de países (igual ao countryList do app Android)
═══════════════════════════════════════════════════ */
const COUNTRY_LIST = [
  {code:"00",name:"00 - World"},{code:"AD",name:"AD - Andorra"},{code:"AE",name:"AE - United Arab Emirates"},
  {code:"AF",name:"AF - Afghanistan"},{code:"AG",name:"AG - Antigua and Barbuda"},{code:"AI",name:"AI - Anguilla"},
  {code:"AL",name:"AL - Albania"},{code:"AM",name:"AM - Armenia"},{code:"AN",name:"AN - Netherlands Antilles"},
  {code:"AO",name:"AO - Angola"},{code:"AR",name:"AR - Argentina"},{code:"AT",name:"AT - Austria"},
  {code:"AU",name:"AU - Australia"},{code:"AZ",name:"AZ - Azerbaijan"},{code:"BA",name:"BA - Bosnia and Herzegovina"},
  {code:"BB",name:"BB - Barbados"},{code:"BD",name:"BD - Bangladesh"},{code:"BE",name:"BE - Belgium"},
  {code:"BG",name:"BG - Bulgaria"},{code:"BH",name:"BH - Bahrain"},{code:"BN",name:"BN - Brunei"},
  {code:"BO",name:"BO - Bolivia"},{code:"BR",name:"BR - Brazil"},{code:"BS",name:"BS - Bahamas"},
  {code:"BT",name:"BT - Bhutan"},{code:"BY",name:"BY - Belarus"},{code:"BZ",name:"BZ - Belize"},
  {code:"CA",name:"CA - Canada"},{code:"CH",name:"CH - Switzerland"},{code:"CL",name:"CL - Chile"},
  {code:"CN",name:"CN - China"},{code:"CO",name:"CO - Colombia"},{code:"CR",name:"CR - Costa Rica"},
  {code:"CU",name:"CU - Cuba"},{code:"CY",name:"CY - Cyprus"},{code:"CZ",name:"CZ - Czech Republic"},
  {code:"DE",name:"DE - Germany"},{code:"DK",name:"DK - Denmark"},{code:"DO",name:"DO - Dominican Republic"},
  {code:"DZ",name:"DZ - Algeria"},{code:"EC",name:"EC - Ecuador"},{code:"EE",name:"EE - Estonia"},
  {code:"EG",name:"EG - Egypt"},{code:"ES",name:"ES - Spain"},{code:"ET",name:"ET - Ethiopia"},
  {code:"FI",name:"FI - Finland"},{code:"FR",name:"FR - France"},{code:"GB",name:"GB - United Kingdom"},
  {code:"GE",name:"GE - Georgia"},{code:"GH",name:"GH - Ghana"},{code:"GR",name:"GR - Greece"},
  {code:"GT",name:"GT - Guatemala"},{code:"HK",name:"HK - Hong Kong"},{code:"HN",name:"HN - Honduras"},
  {code:"HR",name:"HR - Croatia"},{code:"HU",name:"HU - Hungary"},{code:"ID",name:"ID - Indonesia"},
  {code:"IE",name:"IE - Ireland"},{code:"IL",name:"IL - Israel"},{code:"IN",name:"IN - India"},
  {code:"IQ",name:"IQ - Iraq"},{code:"IR",name:"IR - Iran"},{code:"IS",name:"IS - Iceland"},
  {code:"IT",name:"IT - Italy"},{code:"JM",name:"JM - Jamaica"},{code:"JO",name:"JO - Jordan"},
  {code:"JP",name:"JP - Japan"},{code:"KE",name:"KE - Kenya"},{code:"KH",name:"KH - Cambodia"},
  {code:"KR",name:"KR - South Korea"},{code:"KW",name:"KW - Kuwait"},{code:"KZ",name:"KZ - Kazakhstan"},
  {code:"LB",name:"LB - Lebanon"},{code:"LK",name:"LK - Sri Lanka"},{code:"LT",name:"LT - Lithuania"},
  {code:"LU",name:"LU - Luxembourg"},{code:"LV",name:"LV - Latvia"},{code:"LY",name:"LY - Libya"},
  {code:"MA",name:"MA - Morocco"},{code:"MD",name:"MD - Moldova"},{code:"ME",name:"ME - Montenegro"},
  {code:"MK",name:"MK - Macedonia"},{code:"MN",name:"MN - Mongolia"},{code:"MO",name:"MO - Macao"},
  {code:"MT",name:"MT - Malta"},{code:"MX",name:"MX - Mexico"},{code:"MY",name:"MY - Malaysia"},
  {code:"MZ",name:"MZ - Mozambique"},{code:"NA",name:"NA - Namibia"},{code:"NG",name:"NG - Nigeria"},
  {code:"NI",name:"NI - Nicaragua"},{code:"NL",name:"NL - Netherlands"},{code:"NO",name:"NO - Norway"},
  {code:"NP",name:"NP - Nepal"},{code:"NZ",name:"NZ - New Zealand"},{code:"OM",name:"OM - Oman"},
  {code:"PA",name:"PA - Panama"},{code:"PE",name:"PE - Peru"},{code:"PH",name:"PH - Philippines"},
  {code:"PK",name:"PK - Pakistan"},{code:"PL",name:"PL - Poland"},{code:"PT",name:"PT - Portugal"},
  {code:"PY",name:"PY - Paraguay"},{code:"QA",name:"QA - Qatar"},{code:"RO",name:"RO - Romania"},
  {code:"RS",name:"RS - Serbia"},{code:"RU",name:"RU - Russian Federation"},{code:"SA",name:"SA - Saudi Arabia"},
  {code:"SE",name:"SE - Sweden"},{code:"SG",name:"SG - Singapore"},{code:"SI",name:"SI - Slovenia"},
  {code:"SK",name:"SK - Slovakia"},{code:"SN",name:"SN - Senegal"},{code:"SV",name:"SV - El Salvador"},
  {code:"SY",name:"SY - Syrian Arab Republic"},{code:"TH",name:"TH - Thailand"},{code:"TN",name:"TN - Tunisia"},
  {code:"TR",name:"TR - Turkey"},{code:"TT",name:"TT - Trinidad and Tobago"},{code:"TW",name:"TW - Taiwan"},
  {code:"TZ",name:"TZ - Tanzania"},{code:"UA",name:"UA - Ukraine"},{code:"UG",name:"UG - Uganda"},
  {code:"US",name:"US - United States"},{code:"UY",name:"UY - Uruguay"},{code:"UZ",name:"UZ - Uzbekistan"},
  {code:"VE",name:"VE - Venezuela"},{code:"VN",name:"VN - Viet Nam"},{code:"YE",name:"YE - Yemen"},
  {code:"ZA",name:"ZA - South Africa"},{code:"ZM",name:"ZM - Zambia"},{code:"ZW",name:"ZW - Zimbabwe"},
];
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o arquivo tab-dhcp.js
    cat << 'EOF' > /www/tab-dhcp.js
/* ═══════════════════════════════════════════════════
   tab-dhcp.js — aba DHCP
═══════════════════════════════════════════════════ */

'use strict';

const TabDhcp = (() => {

  let _cache = null;

  function render(data) {
    const el = document.getElementById('tab-dhcp');
    const clients = data.clients || [];
    const statics = data.static  || [];

    el.innerHTML = `
      <div class="sec-head">
        <h2>Clientes DHCP</h2>
        <button class="btn-outline btn-sm" id="dhcp-refresh">↺ Atualizar</button>
      </div>

      <!-- Leases estáticos -->
      <div class="sec-head" style="margin-top:0">
        <p class="sub-label">IPs Estáticos (${statics.length})</p>
        <button class="btn-primary btn-sm" id="dhcp-add-btn">+ Adicionar</button>
      </div>

      <div class="tbl-wrap">
        ${statics.length === 0
          ? '<div class="msg-empty" style="padding:24px">Nenhum IP estático configurado.</div>'
          : `<table class="tbl">
              <thead><tr><th>Nome</th><th>MAC</th><th>IP Fixo</th><th></th></tr></thead>
              <tbody>
                ${statics.map(s => `
                  <tr>
                    <td>${h(s.name) || '—'}</td>
                    <td><code>${h(s.mac)}</code></td>
                    <td><code>${h(s.ip)}</code></td>
                    <td style="width:48px">
                      <button class="btn-icon js-del-static"
                        data-section="${h(s.section)}" title="Excluir">🗑️</button>
                    </td>
                  </tr>`).join('')}
              </tbody>
            </table>`}
      </div>

      <!-- Clientes ativos -->
      <p class="sub-label">Clientes Ativos (${clients.length})</p>
      <div class="tbl-wrap">
        ${clients.length === 0
          ? '<div class="msg-empty" style="padding:24px">Nenhum cliente ativo no momento.</div>'
          : `<table class="tbl">
              <thead><tr><th>Hostname</th><th>IP</th><th>MAC</th></tr></thead>
              <tbody>
                ${clients.map(c => `
                  <tr>
                    <td>${h(c.hostname)}</td>
                    <td><code>${h(c.ip)}</code></td>
                    <td><code>${h(c.mac)}</code></td>
                  </tr>`).join('')}
              </tbody>
            </table>`}
      </div>`;

    bindEvents(el, data);
  }

  function bindEvents(el, data) {
    el.querySelector('#dhcp-refresh')?.addEventListener('click', load);
    el.querySelector('#dhcp-add-btn')?.addEventListener('click', () => openAddModal(data));

    el.querySelectorAll('.js-del-static').forEach(btn => {
      btn.addEventListener('click', async () => {
        const section = btn.dataset.section;
        Modal.open({
          title: 'Excluir IP Estático',
          body: `<p>Remover o lease estático <b>${h(section)}</b>?</p>`,
          confirmLabel: 'Excluir', confirmClass: 'btn-danger',
          onConfirm: async () => {
            try {
              await API.dhcpDelStatic({ section });
              Toast.show('Lease removido com sucesso', 'ok');
              load();
              return true;
            } catch {
              Toast.show('Erro ao remover lease', 'err');
              return false;
            }
          },
        });
      });
    });
  }

  function openAddModal(data) {
    const clients = data.clients || [];
    const clientOpts = clients.map(c =>
      `<option value="${h(c.mac)}|${h(c.ip)}">${h(c.hostname)} — ${h(c.ip)} (${h(c.mac)})</option>`
    ).join('');

    Modal.open({
      title: 'Adicionar IP Estático',
      body: `
        ${clients.length > 0 ? `
        <div class="fg">
          <label>Preencher a partir de cliente ativo</label>
          <select id="m-picker">
            <option value="">— selecione —</option>
            ${clientOpts}
          </select>
        </div>` : ''}
        <div class="fg">
          <label>Nome / Hostname</label>
          <input type="text" id="m-sname" placeholder="ex: servidor">
        </div>
        <div class="fg">
          <label>Endereço MAC</label>
          <input type="text" id="m-smac" placeholder="AA:BB:CC:DD:EE:FF" maxlength="17">
        </div>
        <div class="fg">
          <label>IP Fixo</label>
          <input type="text" id="m-sip" placeholder="192.168.1.X">
        </div>
        <div id="m-form-err" class="form-err" hidden></div>`,
      confirmLabel: 'Adicionar',
      onOpen: () => {
        const picker = document.getElementById('m-picker');
        if (picker) {
          picker.addEventListener('change', () => {
            if (!picker.value) return;
            const [mac, ip] = picker.value.split('|');
            document.getElementById('m-smac').value = mac;
            document.getElementById('m-sip').value  = ip;
          });
        }
      },
      onConfirm: async () => {
        const mac  = document.getElementById('m-smac').value.trim().toUpperCase();
        const ip   = document.getElementById('m-sip').value.trim();
        const name = document.getElementById('m-sname').value.trim();
        const errEl= document.getElementById('m-form-err');
        errEl.hidden = true;

        const macRe = /^([0-9A-Fa-f]{2}[:\-]){5}([0-9A-Fa-f]{2})$/;
        if (!macRe.test(mac)) {
          errEl.textContent = 'MAC inválido — formato: AA:BB:CC:DD:EE:FF';
          errEl.hidden = false; return false;
        }
        if (!ip) {
          errEl.textContent = 'IP é obrigatório.';
          errEl.hidden = false; return false;
        }
        try {
          await API.dhcpAddStatic({ mac, ip, name });
          Toast.show('IP estático adicionado!', 'ok');
          load();
          return true;
        } catch {
          Toast.show('Erro ao adicionar lease', 'err');
          return false;
        }
      },
    });
  }

  async function load() {
    const el = document.getElementById('tab-dhcp');
    el.innerHTML = `
      <div class="sec-head"><h2>Clientes DHCP</h2></div>
      <div class="msg-loading">Carregando clientes DHCP...</div>`;
    try {
      const data = await API.dhcpList();
      if (!data.ok) throw new Error(data.error);
      _cache = data;
      render(data);
    } catch (e) {
      el.innerHTML = `<div class="msg-empty">Erro ao carregar DHCP: ${h(e.message)}</div>`;
    }
  }

  return { load };
})();
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o arquivo tab-firewall.js
    cat << 'EOF' > /www/tab-firewall.js
/* ═══════════════════════════════════════════════════
   tab-firewall.js — aba Firewall / Port Forwarding
═══════════════════════════════════════════════════ */

'use strict';

const TabFirewall = (() => {

  function render(rules) {
    const el = document.getElementById('tab-firewall');
    el.innerHTML = `
      <div class="sec-head">
        <h2>Encaminhamento de Portas</h2>
        <button class="btn-primary btn-sm" id="fw-add-btn">+ Adicionar Regra</button>
      </div>
      <div class="tbl-wrap">
        ${rules.length === 0
          ? `<div class="msg-empty" style="padding:36px">
               <span class="msg-empty-icon">🔒</span>
               Nenhuma regra de encaminhamento configurada.
             </div>`
          : `<table class="tbl">
               <thead>
                 <tr>
                   <th>Nome</th>
                   <th>Porta WAN</th>
                   <th>Destino (LAN)</th>
                   <th>Proto</th>
                   <th></th>
                 </tr>
               </thead>
               <tbody>
                 ${rules.map(r => `
                   <tr>
                     <td><b>${h(r.name)}</b></td>
                     <td><code>${h(r.src_dport)}</code></td>
                     <td><code>${h(r.dest_ip)}</code></td>
                     <td>${h(r.target)}</td>
                     <td style="width:48px">
                       <button class="btn-icon js-del-rule"
                         data-section="${h(r.section)}"
                         data-name="${h(r.name)}"
                         title="Excluir">🗑️</button>
                     </td>
                   </tr>`).join('')}
               </tbody>
             </table>`}
      </div>`;

    bindEvents(el);
  }

  function bindEvents(el) {
    el.querySelector('#fw-add-btn')?.addEventListener('click', openAddModal);

    el.querySelectorAll('.js-del-rule').forEach(btn => {
      btn.addEventListener('click', () => {
        Modal.open({
          title: 'Excluir Regra',
          body: `<p>Remover a regra <b>"${h(btn.dataset.name)}"</b>?<br>
                 <span style="color:var(--muted);font-size:.85rem">O firewall será reiniciado.</span></p>`,
          confirmLabel: 'Excluir', confirmClass: 'btn-danger',
          onConfirm: async () => {
            try {
              await API.fwDel({ section: btn.dataset.section });
              Toast.show('Regra removida. Firewall reiniciando...', 'ok');
              setTimeout(load, 2000);
              return true;
            } catch {
              Toast.show('Erro ao remover regra', 'err');
              return false;
            }
          },
        });
      });
    });
  }

  function openAddModal() {
    Modal.open({
      title: 'Adicionar Regra de Encaminhamento',
      body: `
        <div class="fg">
          <label>Nome da Regra</label>
          <input type="text" id="m-fw-name" placeholder="ex: Minecraft Server">
        </div>
        <div class="fg">
          <label>Porta WAN (origem) <span style="color:var(--red)">*</span></label>
          <input type="number" id="m-fw-port" placeholder="ex: 25565" min="1" max="65535">
        </div>
        <div class="fg">
          <label>IP Destino na LAN <span style="color:var(--red)">*</span></label>
          <input type="text" id="m-fw-destip" placeholder="ex: 192.168.1.100">
        </div>
        <div class="fg">
          <label>Porta Destino <small style="text-transform:none;font-weight:400">(opcional — padrão = Porta WAN)</small></label>
          <input type="number" id="m-fw-dport" placeholder="Deixe vazio para usar a mesma porta" min="1" max="65535">
        </div>
        <div class="fg">
          <label>Protocolo</label>
          <select id="m-fw-proto">
            <option value="tcp">TCP</option>
            <option value="udp">UDP</option>
            <option value="tcp udp">TCP + UDP</option>
          </select>
        </div>
        <div id="m-form-err" class="form-err" hidden></div>`,
      confirmLabel: 'Adicionar',
      onConfirm: async () => {
        const name   = document.getElementById('m-fw-name').value.trim();
        const port   = document.getElementById('m-fw-port').value.trim();
        const destip = document.getElementById('m-fw-destip').value.trim();
        const dport  = document.getElementById('m-fw-dport').value.trim();
        const proto  = document.getElementById('m-fw-proto').value;
        const errEl  = document.getElementById('m-form-err');
        errEl.hidden = true;

        if (!name || !port || !destip) {
          errEl.textContent = 'Nome, porta e IP de destino são obrigatórios.';
          errEl.hidden = false; return false;
        }
        const p = parseInt(port);
        if (isNaN(p) || p < 1 || p > 65535) {
          errEl.textContent = 'Porta WAN inválida (1–65535).';
          errEl.hidden = false; return false;
        }
        try {
          await API.fwAdd({ name, port, dest_ip: destip, dest_port: dport, proto });
          Toast.show('Regra adicionada! Firewall reiniciando...', 'ok');
          setTimeout(load, 2000);
          return true;
        } catch {
          Toast.show('Erro ao adicionar regra', 'err');
          return false;
        }
      },
    });
  }

  async function load() {
    const el = document.getElementById('tab-firewall');
    el.innerHTML = `
      <div class="sec-head"><h2>Encaminhamento de Portas</h2></div>
      <div class="msg-loading">Carregando regras de firewall...</div>`;
    try {
      const data = await API.fwList();
      if (!data.ok) throw new Error(data.error);
      render(data.rules || []);
    } catch (e) {
      el.innerHTML = `<div class="msg-empty">Erro ao carregar firewall: ${h(e.message)}</div>`;
    }
  }

  return { load };
})();
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o arquivo tab-system.js
    cat << 'EOF' > /www/tab-system.js
/* ═══════════════════════════════════════════════════
   tab-system.js — aba Sistema
═══════════════════════════════════════════════════ */

'use strict';

const TabSystem = (() => {

  function render(d) {
    const el = document.getElementById('tab-system');
    const memPct = d.mem_total_mb > 0
      ? Math.round((d.mem_used_mb / d.mem_total_mb) * 100) : 0;

    el.innerHTML = `
      <div class="sec-head"><h2>Informações do Sistema</h2>
        <button class="btn-outline btn-sm" id="sys-refresh">↺ Atualizar</button>
      </div>

      <div class="sys-grid">
        <div class="sys-stat">
          <div class="sys-val" style="font-size:1.1rem">🖥️ ${h(d.hostname)}</div>
          <div class="sys-lbl">Hostname</div>
        </div>
        <div class="sys-stat">
          <div class="sys-val">${h(d.uptime)}</div>
          <div class="sys-lbl">Uptime</div>
        </div>
        <div class="sys-stat">
          <div class="sys-val">${h(d.load)}</div>
          <div class="sys-lbl">Load Average</div>
        </div>
        <div class="sys-stat">
          <div class="sys-val">${d.mem_used_mb} <small style="font-size:1rem">/ ${d.mem_total_mb} MB</small></div>
          <div class="sys-lbl">RAM usada (${memPct}%)</div>
        </div>
      </div>

      <div class="danger-zone">
        <h3>⚠️ Reiniciar Roteador</h3>
        <p>O roteador será reiniciado. A conexão será interrompida por ~2 minutos.</p>
        <button class="btn-danger" id="reboot-btn">⏻ Reiniciar Agora</button>
      </div>`;

    el.querySelector('#sys-refresh')?.addEventListener('click', load);
    el.querySelector('#reboot-btn')?.addEventListener('click', () => {
      Modal.open({
        title: 'Confirmar Reinicialização',
        body: `<p>Deseja reiniciar o roteador agora?<br>
               A conexão será interrompida por aproximadamente <b>2 minutos</b>.</p>`,
        confirmLabel: 'Reiniciar', confirmClass: 'btn-danger',
        onConfirm: async () => {
          try {
            await API.reboot();
            startCountdown(120);
            return true;
          } catch {
            Toast.show('Erro ao enviar comando de reboot', 'err');
            return false;
          }
        },
      });
    });
  }

  function startCountdown(sec) {
    const overlay = document.getElementById('reboot-overlay');
    const secEl   = document.getElementById('rb-sec');
    overlay.removeAttribute('hidden');
    let t = sec;
    secEl.textContent = `${t}s`;
    const iv = setInterval(() => {
      t--;
      secEl.textContent = `${t}s`;
      if (t <= 0) { clearInterval(iv); location.reload(); }
    }, 1000);
  }

  async function load() {
    const el = document.getElementById('tab-system');
    el.innerHTML = `
      <div class="sec-head"><h2>Informações do Sistema</h2></div>
      <div class="msg-loading">Carregando informações...</div>`;
    try {
      const data = await API.status();
      if (!data.ok) throw new Error(data.error);
      render(data);
    } catch (e) {
      el.innerHTML = `<div class="msg-empty">Erro ao carregar sistema: ${h(e.message)}</div>`;
    }
  }

  return { load };
})();
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Cria o CGI backend /www/cgi-bin/mwrt
    cat << 'EOF' > /www/cgi-bin/mwrt
#!/bin/sh
# /www/cgi-bin/mwrt - MarinovWRT CGI Backend
# Compatível com OpenWRT (ash/busybox)

SESSION_DIR="/tmp/mwrt_sessions"
mkdir -p "$SESSION_DIR"
mkdir -p /www/cgi-bin

# ---- HELPERS ----

json_header() {
    printf "Content-Type: application/json\r\nCache-Control: no-cache\r\nAccess-Control-Allow-Origin: *\r\n\r\n"
}

ok_json() {
    json_header
    printf '{"ok":true%s}\n' "$1"
}

err_json() {
    json_header
    printf '{"ok":false,"error":"%s"}\n' "$1"
}

urldecode() {
    printf '%b' "$(printf '%s' "$1" | sed 's/+/ /g; s/%\([0-9A-Fa-f][0-9A-Fa-f]\)/\\x\1/g')"
}

get_param() {
    local key="$1" str="$2"
    local raw
    raw=$(printf '%s' "$str" | tr '&' '\n' | grep "^${key}=" | head -1 | cut -d'=' -f2-)
    urldecode "$raw"
}

json_esc() {
    printf '%s' "$1" | sed 's/\\/\\\\/g; s/"/\\"/g; s/	/\\t/g'
}

gen_token() {
    cat /dev/urandom 2>/dev/null | tr -dc 'a-f0-9' | head -c 32
}

check_token() {
    local token="$1"
    [ -z "$token" ] && return 1
    [ -f "$SESSION_DIR/$token" ] && return 0
    return 1
}

bool_val() {
    [ "$1" = "1" ] && printf 'true' || printf 'false'
}

# ---- AUTENTICAÇÃO ----

check_password() {
    local user="$1" pass="$2"
    local shadow_entry algo salt computed

    shadow_entry=$(awk -F: -v u="$user" '$1==u{print $2}' /etc/shadow 2>/dev/null)

    [ -z "$shadow_entry" ] && return 0

    if [ "$shadow_entry" = "!" ] || [ "$shadow_entry" = "*" ]; then
        [ -z "$pass" ] && return 0
        return 1
    fi

    if printf '%s' "$shadow_entry" | grep -q '^\$'; then
        algo=$(printf '%s' "$shadow_entry" | cut -d'$' -f2)
        salt=$(printf '%s' "$shadow_entry" | cut -d'$' -f3)
        case "$algo" in
            1) computed=$(openssl passwd -1 -salt "$salt" "$pass" 2>/dev/null) ;;
            5) computed=$(openssl passwd -5 -salt "$salt" "$pass" 2>/dev/null) ;;
            6) computed=$(openssl passwd -6 -salt "$salt" "$pass" 2>/dev/null) ;;
            *) return 1 ;;
        esac
        [ "$computed" = "$shadow_entry" ] && return 0
        return 1
    fi

    computed=$(openssl passwd -crypt -salt "$(printf '%s' "$shadow_entry" | cut -c1-2)" "$pass" 2>/dev/null)
    [ "$computed" = "$shadow_entry" ] && return 0
    return 1
}

# ---- PARSE DA REQUISIÇÃO ----

METHOD="${REQUEST_METHOD:-GET}"
QS="${QUERY_STRING:-}"
POST_DATA=""

if [ "$METHOD" = "POST" ]; then
    if [ -n "$CONTENT_LENGTH" ] && [ "$CONTENT_LENGTH" -gt 0 ] 2>/dev/null; then
        POST_DATA=$(dd bs="$CONTENT_LENGTH" count=1 2>/dev/null)
    else
        POST_DATA=$(cat)
    fi
fi

ACTION=$(get_param "action" "$QS")
[ -z "$ACTION" ] && ACTION=$(get_param "action" "$POST_DATA")

TOKEN=$(get_param "token" "$QS")
[ -z "$TOKEN" ] && TOKEN=$(get_param "token" "$POST_DATA")

# ---- DISPATCH ----

case "$ACTION" in

# ==============================================================
# AUTH: LOGIN
# ==============================================================
login)
    USER=$(get_param "user" "$POST_DATA")
    PASS=$(get_param "pass" "$POST_DATA")
    if check_password "$USER" "$PASS"; then
        TOK=$(gen_token)
        touch "$SESSION_DIR/$TOK"
        HNAME=$(cat /proc/sys/kernel/hostname 2>/dev/null | tr -d '\n')
        ok_json ",\"token\":\"$TOK\",\"hostname\":\"$(json_esc "$HNAME")\""
    else
        err_json "Credenciais inválidas"
    fi
    ;;

# ==============================================================
# AUTH: LOGOUT
# ==============================================================
logout)
    check_token "$TOKEN" && rm -f "$SESSION_DIR/$TOKEN"
    ok_json ""
    ;;

# ==============================================================
# STATUS DO SISTEMA
# ==============================================================
status)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    HNAME=$(cat /proc/sys/kernel/hostname 2>/dev/null | tr -d '\n')
    UPTIME_SEC=$(awk '{print int($1)}' /proc/uptime 2>/dev/null)
    DAYS=$((UPTIME_SEC / 86400))
    HRS=$(( (UPTIME_SEC % 86400) / 3600 ))
    MINS=$(( (UPTIME_SEC % 3600) / 60 ))
    UPTIME_STR="${DAYS}d ${HRS}h ${MINS}m"
    LOAD=$(cut -d' ' -f1-3 /proc/loadavg 2>/dev/null)
    MEMTOTAL=$(awk '/MemTotal/{print $2}' /proc/meminfo 2>/dev/null)
    MEMFREE=$(awk '/MemAvailable/{print $2}' /proc/meminfo 2>/dev/null)
    MEMUSED=$(( (MEMTOTAL - MEMFREE) / 1024 ))
    MEMTOTAL_MB=$((MEMTOTAL / 1024))
    json_header
    printf '{"ok":true,"hostname":"%s","uptime":"%s","load":"%s","mem_used_mb":%d,"mem_total_mb":%d}\n' \
        "$(json_esc "$HNAME")" "$(json_esc "$UPTIME_STR")" "$(json_esc "$LOAD")" \
        "$MEMUSED" "$MEMTOTAL_MB"
    ;;

# ==============================================================
# WI-FI: LISTAR RÁDIOS E SSIDs
# ==============================================================
wifi_list)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    WIRELESS=$(uci show wireless 2>/dev/null)
    RADIOS=$(printf '%s' "$WIRELESS" | grep "=wifi-device" | sed "s/wireless\.\([^=]*\)=wifi-device/\1/")
    json_header
    printf '{"ok":true,"radios":['
    FIRST_R=1
    for RADIO in $RADIOS; do
        [ "$FIRST_R" = "1" ] || printf ','
        FIRST_R=0
        BAND=$(uci get "wireless.$RADIO.band" 2>/dev/null)
        [ -z "$BAND" ] && {
            HWM=$(uci get "wireless.$RADIO.hwmode" 2>/dev/null)
            case "$HWM" in *a*) BAND="5g" ;; *) BAND="2g" ;; esac
        }
        CHANNEL=$(uci get "wireless.$RADIO.channel" 2>/dev/null || echo "auto")
        HTMODE=$(uci get "wireless.$RADIO.htmode"  2>/dev/null || echo "HT20")
        COUNTRY=$(uci get "wireless.$RADIO.country" 2>/dev/null || echo "")
        DIS=$(uci get "wireless.$RADIO.disabled" 2>/dev/null)
        printf '{"name":"%s","band":"%s","channel":"%s","htmode":"%s","country":"%s","disabled":%s,"interfaces":[' \
            "$(json_esc "$RADIO")" "$(json_esc "$BAND")" "$(json_esc "$CHANNEL")" \
            "$(json_esc "$HTMODE")" "$(json_esc "$COUNTRY")" "$(bool_val "$DIS")"
        IFACES=$(printf '%s' "$WIRELESS" | grep "wireless\.[^.]*\.device='${RADIO}'" | sed "s/wireless\.\([^.]*\)\.device=.*/\1/")
        FIRST_I=1
        for IFACE in $IFACES; do
            [ "$FIRST_I" = "1" ] || printf ','
            FIRST_I=0
            SSID=$(uci get "wireless.$IFACE.ssid"       2>/dev/null || echo "")
            ENC=$(uci get  "wireless.$IFACE.encryption" 2>/dev/null || echo "none")
            HIDDEN=$(uci get  "wireless.$IFACE.hidden"  2>/dev/null || echo "0")
            ISOLATE=$(uci get "wireless.$IFACE.isolate" 2>/dev/null || echo "0")
            IDIS=$(uci get    "wireless.$IFACE.disabled"2>/dev/null || echo "0")
            # up = radio enabled AND interface enabled
            if [ "$DIS" != "1" ] && [ "$IDIS" != "1" ]; then UP="true"; else UP="false"; fi
            printf '{"section":"wireless.%s","ssid":"%s","encryption":"%s","hidden":%s,"isolate":%s,"disabled":%s,"up":%s}' \
                "$(json_esc "$IFACE")" "$(json_esc "$SSID")" "$(json_esc "$ENC")" \
                "$(bool_val "$HIDDEN")" "$(bool_val "$ISOLATE")" "$(bool_val "$IDIS")" "$UP"
        done
        printf ']}'
    done
    printf ']}\n'
    ;;

# ==============================================================
# WI-FI: LER CONFIG COMPLETA DE UM SSID (inclui senha atual)
# ==============================================================
wifi_get_ssid)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    SECTION=$(get_param "section" "$QS")
    [ -z "$SECTION" ] && { err_json "section ausente"; exit 0; }
    # section = "wireless.wifinet0" → strip prefix
    IFACE=$(printf '%s' "$SECTION" | sed 's/^wireless\.//')

    SSID=$(uci get "wireless.$IFACE.ssid"             2>/dev/null || echo "")
    ENC=$(uci get  "wireless.$IFACE.encryption"       2>/dev/null || echo "none")
    KEY=$(uci get  "wireless.$IFACE.key"              2>/dev/null || echo "")
    HIDDEN=$(uci get   "wireless.$IFACE.hidden"       2>/dev/null || echo "0")
    ISOLATE=$(uci get  "wireless.$IFACE.isolate"      2>/dev/null || echo "0")
    IDIS=$(uci get     "wireless.$IFACE.disabled"     2>/dev/null || echo "0")
    NETWORK=$(uci get  "wireless.$IFACE.network"      2>/dev/null || echo "lan")
    DEVICE=$(uci get   "wireless.$IFACE.device"       2>/dev/null || echo "")
    R80211R=$(uci get  "wireless.$IFACE.ieee80211r"   2>/dev/null || echo "0")
    NASID=$(uci get    "wireless.$IFACE.nasid"        2>/dev/null || echo "")
    MOBDOM=$(uci get   "wireless.$IFACE.mobility_domain" 2>/dev/null || echo "")
    FTOVDS=$(uci get   "wireless.$IFACE.ft_over_ds"   2>/dev/null || echo "0")
    R80211K=$(uci get  "wireless.$IFACE.ieee80211k"   2>/dev/null || echo "0")

    # Se o rádio pai também estiver desabilitado, interface efetivamente desabilitada
    RADIO_DIS="0"
    [ -n "$DEVICE" ] && RADIO_DIS=$(uci get "wireless.$DEVICE.disabled" 2>/dev/null || echo "0")
    if [ "$IDIS" = "1" ] || [ "$RADIO_DIS" = "1" ]; then EFF_DIS="true"; else EFF_DIS="false"; fi

    json_header
    printf '{"ok":true,"ssid":"%s","encryption":"%s","key":"%s","hidden":%s,"isolate":%s,"disabled":%s,"network":"%s","device":"%s","ieee80211r":%s,"nasid":"%s","mobility_domain":"%s","ft_over_ds":%s,"ieee80211k":%s}\n' \
        "$(json_esc "$SSID")" "$(json_esc "$ENC")" "$(json_esc "$KEY")" \
        "$(bool_val "$HIDDEN")" "$(bool_val "$ISOLATE")" "$EFF_DIS" \
        "$(json_esc "$NETWORK")" "$(json_esc "$DEVICE")" \
        "$(bool_val "$R80211R")" "$(json_esc "$NASID")" "$(json_esc "$MOBDOM")" \
        "$(bool_val "$FTOVDS")" "$(bool_val "$R80211K")"
    ;;

# ==============================================================
# WI-FI: INTERFACES UCI DISPONÍVEIS (para selector de rede)
# ==============================================================
wifi_get_networks)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    NETS=$(uci show network 2>/dev/null | grep "=interface" | \
        sed "s/network\.\([^=]*\)=interface/\1/" | grep -v "^loopback$")
    json_header
    printf '{"ok":true,"networks":['
    FIRST=1
    for NET in $NETS; do
        [ -z "$NET" ] && continue
        [ "$FIRST" = "1" ] || printf ','
        FIRST=0
        printf '"%s"' "$(json_esc "$NET")"
    done
    # fallback
    [ "$FIRST" = "1" ] && printf '"lan","wan"'
    printf ']}\n'
    ;;

# ==============================================================
# WI-FI: SALVAR CONFIG DE SSID (fidelidade total ao app Android)
# ==============================================================
wifi_save_ssid)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }

    SECTION=$(get_param  "section"          "$POST_DATA")   # wireless.wifinet0
    SSID=$(get_param     "ssid"             "$POST_DATA")
    ENC=$(get_param      "encryption"       "$POST_DATA")
    KEY=$(get_param      "key"              "$POST_DATA")
    HIDDEN=$(get_param   "hidden"           "$POST_DATA")
    ISOLATE=$(get_param  "isolate"          "$POST_DATA")
    DISABLED=$(get_param "disabled"         "$POST_DATA")
    NETWORK=$(get_param  "network"          "$POST_DATA")
    DEVICE=$(get_param   "device"           "$POST_DATA")   # radio pai (para enable junto)
    R80211R=$(get_param  "ieee80211r"       "$POST_DATA")
    NASID=$(get_param    "nasid"            "$POST_DATA")
    MOBDOM=$(get_param   "mobility_domain"  "$POST_DATA")
    FTOVDS=$(get_param   "ft_over_ds"       "$POST_DATA")
    R80211K=$(get_param  "ieee80211k"       "$POST_DATA")

    [ -z "$SECTION" ] && { err_json "section ausente"; exit 0; }

    {
        uci set "${SECTION}.ssid=$SSID"
        uci set "${SECTION}.network=${NETWORK:-lan}"

        # Se habilitando a interface, habilita o rádio pai também (igual ao app Android)
        if [ "$DISABLED" != "1" ] && [ -n "$DEVICE" ]; then
            uci set "wireless.$DEVICE.disabled=0"
        fi

        uci set "${SECTION}.disabled=$([ "$DISABLED" = "1" ] && echo 1 || echo 0)"
        uci set "${SECTION}.encryption=$ENC"

        if [ "$ENC" = "none" ]; then
            uci -q delete "${SECTION}.key" 2>/dev/null || true
        else
            uci set "${SECTION}.key=$KEY"
        fi

        if [ "$R80211R" = "1" ]; then
            # 802.11r Fast Roaming — segue exatamente saveSsidConfig() do Android
            uci -q delete "${SECTION}.hidden"  2>/dev/null || true
            uci -q delete "${SECTION}.wmm"     2>/dev/null || true
            uci -q delete "${SECTION}.isolate" 2>/dev/null || true
            uci set "${SECTION}.ieee80211r=1"
            uci set "${SECTION}.ft_psk_generate_local=1"
            uci set "${SECTION}.nasid=$NASID"
            uci set "${SECTION}.mobility_domain=$MOBDOM"
            uci set "${SECTION}.ft_over_ds=$([ "$FTOVDS" = "1" ] && echo 1 || echo 0)"

            if [ "$R80211K" = "1" ]; then
                uci set "${SECTION}.ieee80211k=1"
                uci set "${SECTION}.wnm_sleep_mode=1"
                uci set "${SECTION}.wnm_sleep_mode_no_keys=1"
                uci set "${SECTION}.bss_transition=1"
                uci set "${SECTION}.proxy_arp=1"
                uci set "${SECTION}.rrm_neighbor_report=1"
                uci -q delete "${SECTION}.rrm_beacon_report" 2>/dev/null || true
                uci set "${SECTION}.time_advertisement=2"
            else
                uci set "${SECTION}.ieee80211k=0"
                uci -q delete "${SECTION}.wnm_sleep_mode"          2>/dev/null || true
                uci -q delete "${SECTION}.wnm_sleep_mode_no_keys"  2>/dev/null || true
                uci -q delete "${SECTION}.bss_transition"          2>/dev/null || true
                uci -q delete "${SECTION}.proxy_arp"               2>/dev/null || true
                uci -q delete "${SECTION}.time_advertisement"      2>/dev/null || true
                uci set "${SECTION}.rrm_neighbor_report=0"
                uci set "${SECTION}.rrm_beacon_report=0"
            fi
        else
            uci set "${SECTION}.hidden=$([ "$HIDDEN" = "1" ] && echo 1 || echo 0)"
            uci set "${SECTION}.isolate=$([ "$ISOLATE" = "1" ] && echo 1 || echo 0)"
            uci set "${SECTION}.ieee80211r=0"
            uci -q delete "${SECTION}.ieee80211r"          2>/dev/null || true
            uci -q delete "${SECTION}.ft_over_ds"          2>/dev/null || true
            uci -q delete "${SECTION}.ft_psk_generate_local" 2>/dev/null || true
            uci -q delete "${SECTION}.nasid"               2>/dev/null || true
            uci -q delete "${SECTION}.mobility_domain"     2>/dev/null || true
            uci set "${SECTION}.ieee80211k=0"
            uci -q delete "${SECTION}.wnm_sleep_mode"          2>/dev/null || true
            uci -q delete "${SECTION}.wnm_sleep_mode_no_keys"  2>/dev/null || true
            uci -q delete "${SECTION}.bss_transition"          2>/dev/null || true
            uci -q delete "${SECTION}.proxy_arp"               2>/dev/null || true
            uci -q delete "${SECTION}.time_advertisement"      2>/dev/null || true
            uci set "${SECTION}.rrm_neighbor_report=0"
            uci set "${SECTION}.rrm_beacon_report=0"
        fi

        uci commit wireless
        wifi reload &
    } 2>/dev/null

    ok_json ""
    ;;

# ==============================================================
# WI-FI: DELETAR SSID
# ==============================================================
wifi_del_ssid)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    SECTION=$(get_param "section" "$POST_DATA")
    [ -z "$SECTION" ] && { err_json "section ausente"; exit 0; }
    {
        uci del "$SECTION"
        uci commit wireless
        wifi reload &
    } 2>/dev/null
    ok_json ""
    ;;

# ==============================================================
# WI-FI: ATIVAR/DESATIVAR RÁDIO
# ==============================================================
wifi_toggle_radio)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    RADIO=$(get_param "radio"    "$POST_DATA")
    DIS=$(get_param   "disabled" "$POST_DATA")
    [ -z "$RADIO" ] && { err_json "radio ausente"; exit 0; }
    {
        uci set "wireless.$RADIO.disabled=$([ "$DIS" = "1" ] && echo 1 || echo 0)"
        uci commit wireless
        wifi reload &
    } 2>/dev/null
    ok_json ""
    ;;

# ==============================================================
# RÁDIO: LER CONFIGURAÇÃO (canal, htmode, país, wmm)
# ==============================================================
radio_get_config)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    RADIO=$(get_param "radio"  "$QS")
    IFACE=$(get_param "iface"  "$QS")   # primeira interface, para wmm
    [ -z "$RADIO" ] && { err_json "radio ausente"; exit 0; }

    CHANNEL=$(uci get "wireless.$RADIO.channel" 2>/dev/null || echo "auto")
    HTMODE=$(uci get  "wireless.$RADIO.htmode"  2>/dev/null || echo "HT20")
    COUNTRY=$(uci get "wireless.$RADIO.country" 2>/dev/null || echo "")
    BAND=$(uci get    "wireless.$RADIO.band"    2>/dev/null || echo "")
    [ -z "$BAND" ] && {
        HWM=$(uci get "wireless.$RADIO.hwmode" 2>/dev/null || echo "")
        case "$HWM" in *a*) BAND="5g" ;; *) BAND="2g" ;; esac
    }

    # WMM lido na primeira interface do rádio
    WMM_VAL="1"
    if [ -n "$IFACE" ] && [ "$IFACE" != "N/A" ]; then
        WMM_RAW=$(uci get "wireless.$IFACE.wmm" 2>/dev/null || echo "1")
        [ "$WMM_RAW" = "0" ] && WMM_VAL="0" || WMM_VAL="1"
    fi

    # Canais suportados via iw list (igual ao Kotlin getSupportedChannelsFromIwList)
    RADIO_NUM=$(printf '%s' "$RADIO" | tr -dc '0-9')
    CHANNELS_JSON='"auto"'
    IW_OUT=$(iw list 2>/dev/null)
    if [ -n "$IW_OUT" ]; then
        IN_PHY=0; IN_FREQ=0
        while IFS= read -r LINE; do
            case "$LINE" in
                *"Wiphy phy${RADIO_NUM}"*)  IN_PHY=1; IN_FREQ=0 ;;
                *"Wiphy phy"*)              [ "$IN_PHY" = "1" ] && break ;;
            esac
            [ "$IN_PHY" = "0" ] && continue
            case "$LINE" in
                *"Frequencies:"*) IN_FREQ=1; continue ;;
            esac
            if [ "$IN_FREQ" = "1" ]; then
                # linha: "* 2412 MHz [1] (20.0 dBm)"
                CH=$(printf '%s' "$LINE" | grep -oE '\[([0-9]+)\]' | tr -d '[]')
                if [ -n "$CH" ]; then
                    printf '%s' "$LINE" | grep -qi "disabled" && continue
                    CHANNELS_JSON="${CHANNELS_JSON},\"$CH\""
                fi
            fi
        done << EOF
$IW_OUT
EOF
    fi
    # Fallback se iw list não retornou canais
    if [ "$CHANNELS_JSON" = '"auto"' ]; then
        case "$BAND" in
            5g) CHANNELS_JSON='"auto","36","40","44","48","52","56","60","64","100","104","108","112","116","120","124","128","132","136","140","144","149","153","157","161","165"' ;;
            *)  CHANNELS_JSON='"auto","1","2","3","4","5","6","7","8","9","10","11","12","13"' ;;
        esac
    fi

    # HT modes via iwinfo (tenta) ou lista estática baseada na banda
    HTMODES_JSON=""
    PHYIFACE=""
    [ -n "$IFACE" ] && [ "$IFACE" != "N/A" ] && {
        # Tenta achar a interface virtual (phy0-ap0, etc.)
        PHYIFACE=$(ubus call network.wireless status 2>/dev/null | \
            grep -A3 "\"section\": \"$IFACE\"" | grep '"ifname"' | \
            sed 's/.*"ifname": "\([^"]*\)".*/\1/' | head -1)
    }
    [ -z "$PHYIFACE" ] && PHYIFACE="phy${RADIO_NUM}-ap0"

    IWINFO_HTMODES=$(iwinfo "$PHYIFACE" htmodelist 2>/dev/null | tr ' ' '\n' | \
        grep -v '^$' | sed 's/^/"/;s/$/"/' | tr '\n' ',')
    if [ -n "$IWINFO_HTMODES" ]; then
        IWINFO_HTMODES="${IWINFO_HTMODES%,}"
        HTMODES_JSON="$IWINFO_HTMODES"
    fi
    if [ -z "$HTMODES_JSON" ]; then
        case "$BAND" in
            5g|6g) HTMODES_JSON='"HT20","HT40+","HT40-","VHT20","VHT40","VHT80","VHT160"' ;;
            *)     HTMODES_JSON='"HT20","HT40+","HT40-"' ;;
        esac
    fi

    json_header
    printf '{"ok":true,"radio":"%s","band":"%s","channel":"%s","htmode":"%s","country":"%s","wmm":%s,"iface":"%s","supported_channels":[%s],"supported_htmodes":[%s]}\n' \
        "$(json_esc "$RADIO")" "$(json_esc "$BAND")" "$(json_esc "$CHANNEL")" \
        "$(json_esc "$HTMODE")" "$(json_esc "$COUNTRY")" "$(bool_val "$WMM_VAL")" \
        "$(json_esc "$IFACE")" "$CHANNELS_JSON" "$HTMODES_JSON"
    ;;

# ==============================================================
# RÁDIO: SALVAR CONFIGURAÇÃO
# ==============================================================
radio_save)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    RADIO=$(get_param   "radio"   "$POST_DATA")
    CHANNEL=$(get_param "channel" "$POST_DATA")
    HTMODE=$(get_param  "htmode"  "$POST_DATA")
    COUNTRY=$(get_param "country" "$POST_DATA")
    WMM=$(get_param     "wmm"     "$POST_DATA")
    IFACE=$(get_param   "iface"   "$POST_DATA")
    [ -z "$RADIO" ] && { err_json "radio ausente"; exit 0; }
    {
        uci set "wireless.$RADIO.channel=$CHANNEL"
        uci set "wireless.$RADIO.htmode=$HTMODE"
        if [ -z "$COUNTRY" ]; then
            uci -q delete "wireless.$RADIO.country" 2>/dev/null || true
        else
            uci set "wireless.$RADIO.country=$COUNTRY"
        fi
        if [ -n "$IFACE" ] && [ "$IFACE" != "N/A" ]; then
            uci set "wireless.$IFACE.wmm=$([ "$WMM" = "1" ] && echo 1 || echo 0)"
        fi
        uci commit wireless
        wifi reload &
    } 2>/dev/null
    ok_json ""
    ;;

# ==============================================================
# DHCP: CLIENTES ATIVOS + LEASES ESTÁTICOS
# ==============================================================
dhcp_list)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    json_header
    printf '{"ok":true,'
    printf '"clients":['
    FIRST=1
    while IFS=' ' read -r EXP MAC IP HN REST; do
        [ -z "$MAC" ] && continue
        [ "$FIRST" = "1" ] || printf ','
        FIRST=0
        [ "$HN" = "*" ] && HN="Desconhecido"
        printf '{"mac":"%s","ip":"%s","hostname":"%s"}' \
            "$(json_esc "$MAC")" "$(json_esc "$IP")" "$(json_esc "$HN")"
    done < /tmp/dhcp.leases 2>/dev/null
    printf '],'
    printf '"static":['
    STATIC_RAW=$(uci show dhcp 2>/dev/null | grep "@host\[")
    INDICES=$(printf '%s' "$STATIC_RAW" | grep "=dhcp-host" | \
        sed "s/dhcp\.\(@host\[[0-9]*\]\)=dhcp-host/\1/")
    FIRST=1
    for IDX in $INDICES; do
        MAC_S=$(uci get "dhcp.${IDX}.mac"  2>/dev/null || echo "")
        IP_S=$(uci get  "dhcp.${IDX}.ip"   2>/dev/null || echo "")
        NAME_S=$(uci get "dhcp.${IDX}.name" 2>/dev/null || echo "")
        [ -z "$IP_S" ] && continue
        [ "$FIRST" = "1" ] || printf ','
        FIRST=0
        printf '{"section":"dhcp.%s","mac":"%s","ip":"%s","name":"%s"}' \
            "$(json_esc "$IDX")" "$(json_esc "$MAC_S")" "$(json_esc "$IP_S")" "$(json_esc "$NAME_S")"
    done
    printf ']}\n'
    ;;

# ==============================================================
# DHCP: ADICIONAR LEASE ESTÁTICO
# ==============================================================
dhcp_add_static)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    MAC=$(get_param  "mac"  "$POST_DATA")
    IP=$(get_param   "ip"   "$POST_DATA")
    NAME=$(get_param "name" "$POST_DATA")
    [ -z "$MAC" ] || [ -z "$IP" ] && { err_json "MAC e IP são obrigatórios"; exit 0; }
    {
        uci add dhcp host
        uci set "dhcp.@host[-1].mac=$MAC"
        uci set "dhcp.@host[-1].ip=$IP"
        [ -n "$NAME" ] && uci set "dhcp.@host[-1].name=$NAME"
        uci set "dhcp.@host[-1].leasetime=infinite"
        uci commit dhcp
        /etc/init.d/dnsmasq restart &
    } 2>/dev/null
    ok_json ""
    ;;

# ==============================================================
# DHCP: DELETAR LEASE ESTÁTICO
# ==============================================================
dhcp_del_static)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    SECTION=$(get_param "section" "$POST_DATA")
    [ -z "$SECTION" ] && { err_json "Seção ausente"; exit 0; }
    {
        uci del "$SECTION"
        uci commit dhcp
        /etc/init.d/dnsmasq restart &
    } 2>/dev/null
    ok_json ""
    ;;

# ==============================================================
# FIREWALL: LISTAR PORT FORWARDING
# ==============================================================
fw_list)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    RAW=$(uci show firewall 2>/dev/null | grep "@redirect\[")
    INDICES=$(printf '%s' "$RAW" | grep "=redirect" | \
        sed "s/firewall\.\(@redirect\[[0-9]*\]\)=redirect/\1/")
    json_header
    printf '{"ok":true,"rules":['
    FIRST=1
    for IDX in $INDICES; do
        NAME=$(uci get  "firewall.${IDX}.name"      2>/dev/null || echo "")
        SRC=$(uci get   "firewall.${IDX}.src"       2>/dev/null || echo "wan")
        SPORT=$(uci get "firewall.${IDX}.src_dport" 2>/dev/null || echo "")
        DIP=$(uci get   "firewall.${IDX}.dest_ip"   2>/dev/null || echo "")
        TARGET=$(uci get "firewall.${IDX}.target"   2>/dev/null || echo "DNAT")
        [ -z "$SPORT" ] && [ -z "$DIP" ] && continue
        [ "$FIRST" = "1" ] || printf ','
        FIRST=0
        printf '{"section":"firewall.%s","name":"%s","src":"%s","src_dport":"%s","dest_ip":"%s","target":"%s"}' \
            "$(json_esc "$IDX")" "$(json_esc "$NAME")" "$(json_esc "$SRC")" \
            "$(json_esc "$SPORT")" "$(json_esc "$DIP")" "$(json_esc "$TARGET")"
    done
    printf ']}\n'
    ;;

# ==============================================================
# FIREWALL: ADICIONAR REGRA
# ==============================================================
fw_add)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    NAME=$(get_param   "name"      "$POST_DATA")
    PORT=$(get_param   "port"      "$POST_DATA")
    DESTIP=$(get_param "dest_ip"   "$POST_DATA")
    DPORT=$(get_param  "dest_port" "$POST_DATA")
    PROTO=$(get_param  "proto"     "$POST_DATA")
    [ -z "$PROTO" ] && PROTO="tcp"
    [ -z "$NAME" ] || [ -z "$PORT" ] || [ -z "$DESTIP" ] && { err_json "Campos obrigatórios ausentes"; exit 0; }
    {
        uci add firewall redirect
        uci set "firewall.@redirect[-1].name=$NAME"
        uci set "firewall.@redirect[-1].src=wan"
        uci set "firewall.@redirect[-1].dest=lan"
        uci set "firewall.@redirect[-1].target=DNAT"
        uci set "firewall.@redirect[-1].proto=$PROTO"
        uci set "firewall.@redirect[-1].src_dport=$PORT"
        uci set "firewall.@redirect[-1].dest_ip=$DESTIP"
        [ -n "$DPORT" ] && uci set "firewall.@redirect[-1].dest_port=$DPORT"
        uci commit firewall
        /etc/init.d/firewall restart &
    } 2>/dev/null
    ok_json ""
    ;;

# ==============================================================
# FIREWALL: DELETAR REGRA
# ==============================================================
fw_del)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    SECTION=$(get_param "section" "$POST_DATA")
    [ -z "$SECTION" ] && { err_json "Seção ausente"; exit 0; }
    {
        uci del "$SECTION"
        uci commit firewall
        /etc/init.d/firewall restart &
    } 2>/dev/null
    ok_json ""
    ;;

# ==============================================================
# SISTEMA: REBOOT
# ==============================================================
reboot)
    check_token "$TOKEN" || { err_json "Não autenticado"; exit 0; }
    ok_json ""
    (sleep 2; /sbin/reboot) &
    ;;

*)
    err_json "Ação desconhecida: $ACTION"
    ;;

esac
EOF

    # ──────────────────────────────────────────────────────────────────────────
    # Ajusta permissões do CGI
    chmod +x /www/cgi-bin/mwrt

    # ──────────────────────────────────────────────────────────────────────────
    # Configura uhttpd para usar /cgi-bin (se necessário)
    CGI=$(uci get uhttpd.main.cgi_prefix 2>/dev/null)
    if [ "$CGI" != "/cgi-bin" ]; then
        uci set uhttpd.main.cgi_prefix="/cgi-bin"
        uci commit uhttpd
    fi

    # Reinicia o servidor web uhttpd para aplicar a mudança de pasta/index
    /etc/init.d/uhttpd restart
) &

exit 0
