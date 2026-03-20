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

  function bandLabel(b) {
    return b === '2g' ? '2.4 GHz' : b === '5g' ? '5 GHz' : b === '6g' ? '6 GHz' : b;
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
