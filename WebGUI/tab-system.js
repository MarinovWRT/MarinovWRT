'use strict';

const TabSystem = (() => {

  const TIMEZONE_OPTIONS = [
    { label: 'UTC -12', zonename: 'Etc/GMT-12', timezone: '<+12>-12' },
    { label: 'UTC -11', zonename: 'Etc/GMT-11', timezone: '<+11>-11' },
    { label: 'UTC -10', zonename: 'Etc/GMT-10', timezone: '<+10>-10' },
    { label: 'UTC -9',  zonename: 'Etc/GMT-9',  timezone: '<+09>-9' },
    { label: 'UTC -8',  zonename: 'Etc/GMT-8',  timezone: '<+08>-8' },
    { label: 'UTC -7',  zonename: 'Etc/GMT-7',  timezone: '<+07>-7' },
    { label: 'UTC -6',  zonename: 'Etc/GMT-6',  timezone: '<+06>-6' },
    { label: 'UTC -5',  zonename: 'Etc/GMT-5',  timezone: '<+05>-5' },
    { label: 'UTC -4',  zonename: 'Etc/GMT-4',  timezone: '<+04>-4' },
    { label: 'UTC -3',  zonename: 'Etc/GMT-3',  timezone: '<+03>-3' },
    { label: 'UTC -2',  zonename: 'Etc/GMT-2',  timezone: '<+02>-2' },
    { label: 'UTC -1',  zonename: 'Etc/GMT-1',  timezone: '<+01>-1' },
    { label: 'UTC',     zonename: 'UTC',        timezone: '<+00>0' },
    { label: 'UTC +1',  zonename: 'Etc/GMT+1',  timezone: '<-01>1' },
    { label: 'UTC +2',  zonename: 'Etc/GMT+2',  timezone: '<-02>2' },
    { label: 'UTC +3',  zonename: 'Etc/GMT+3',  timezone: '<-03>3' },
    { label: 'UTC +4',  zonename: 'Etc/GMT+4',  timezone: '<-04>4' },
    { label: 'UTC +5',  zonename: 'Etc/GMT+5',  timezone: '<-05>5' },
    { label: 'UTC +6',  zonename: 'Etc/GMT+6',  timezone: '<-06>6' },
    { label: 'UTC +7',  zonename: 'Etc/GMT+7',  timezone: '<-07>7' },
    { label: 'UTC +8',  zonename: 'Etc/GMT+8',  timezone: '<-08>8' },
    { label: 'UTC +9',  zonename: 'Etc/GMT+9',  timezone: '<-09>9' },
    { label: 'UTC +10', zonename: 'Etc/GMT+10', timezone: '<-10>10' },
    { label: 'UTC +11', zonename: 'Etc/GMT+11', timezone: '<-11>11' },
    { label: 'UTC +12', zonename: 'Etc/GMT+12', timezone: '<-12>12' },
    { label: 'UTC +13', zonename: 'Etc/GMT+13', timezone: '<-13>13' },
    { label: 'UTC +14', zonename: 'Etc/GMT+14', timezone: '<-14>14' },
  ];

  function getTimezoneLabel(zonename) {
    const found = TIMEZONE_OPTIONS.find(opt => opt.zonename === zonename);
    return found ? found.label : zonename;
  }

  function render(d) {
    const el = document.getElementById('tab-system');
    const memPct = d.mem_total_mb > 0
      ? Math.round((d.mem_used_mb / d.mem_total_mb) * 100) : 0;

    el.innerHTML = `
      <div class="sec-head">
        <h2>Sobre o dispositivo</h2>
        <button class="btn-outline btn-sm" id="sys-refresh">↺ Atualizar</button>
      </div>

      <div class="info-list">
        <div class="info-row">
          <div class="info-label">Hostname</div>
          <div class="info-value">
            <span id="hostname-display" class="editable-hostname" title="Clique para editar o hostname">${h(d.hostname)}</span>
            <button class="btn-icon" id="edit-hostname-btn" title="Editar hostname" style="margin-left: 6px; font-size: 0.9rem;">✏️</button>
          </div>
        </div>

        <div class="info-row">
          <div class="info-label">Versão do MarinovWRT</div>
          <div class="info-value">2.0 (BETA)</div>
        </div>

        <div class="info-row">
          <div class="info-label">Data/hora</div>
          <div class="info-value">
            <span id="datetime-display" class="editable-hostname">Carregando...</span>
            <button class="btn-icon" id="datetime-config-btn" title="Configurar fuso horário e NTP" style="margin-left: 6px; font-size: 0.9rem;">⚙️</button>
          </div>
        </div>

        <div class="info-row">
          <div class="info-label">Uptime</div>
          <div class="info-value">${h(d.uptime)}</div>
        </div>

        <div class="info-row">
          <div class="info-label">Load Average</div>
          <div class="info-value">${h(d.load)}</div>
        </div>

        <div class="info-row">
          <div class="info-label">RAM usada</div>
          <div class="info-value">${d.mem_used_mb} MB / ${d.mem_total_mb} MB (${memPct}%)</div>
        </div>
      </div>
      <div class="danger-zone" style="margin-top: 24px; margin-bottom: 20px; border-color: var(--navy-mid);">
        <h3 style="color: var(--navy-mid);">🔑 Alterar Senha</h3>
        <p>Defina uma nova senha de acesso para o painel e para SSH.</p>
        <button class="btn-primary" id="change-pwd-btn">Alterar Senha</button>
      </div>

      <div class="danger-zone" style="margin-top: 24px; margin-bottom: 20px; border-color: var(--navy-mid);">
        <h3 style="color: var(--navy-mid);">⚙️ Configurações avançadas</h3>
        <p>Acesse a interface de administração padrão do OpenWRT (LuCI) para ajustes detalhados do sistema.</p>
        <button class="btn-primary" id="luci-btn">Abrir LuCI</button>
      </div>

      <div class="danger-zone" style="margin-bottom: 20px;">
        <h3>📦 Atualização de Firmware</h3>
        <p>Selecione o arquivo de firmware e escolha se deseja manter as configurações atuais.</p>

        <div class="firmware-upload-area">
          <input type="file" id="fw-file-input" accept=".bin,.img,.squashfs,.tar.gz" hidden>
          <button class="btn-outline" id="fw-select-btn">📁 Selecionar arquivo</button>
          <span id="fw-file-name" class="fw-file-name">Nenhum arquivo selecionado</span>
        </div>

        <label class="checkbox-label" style="margin: 12px 0; display: flex; align-items: center; gap: 8px;">
          <input type="checkbox" id="fw-keep-settings" checked>
          Manter configurações atuais
        </label>

        <div id="fw-progress-container" hidden style="margin: 12px 0;">
          <div class="progress-bar-bg">
            <div class="progress-bar-fill" id="fw-progress-fill" style="width:0%"></div>
          </div>
          <div class="progress-text" id="fw-progress-text">0%</div>
        </div>

        <button class="btn-primary" id="fw-start-btn" disabled>Iniciar Atualização</button>
        <span id="fw-error" class="msg-error" style="display:none;"></span>
      </div>

      <div class="danger-zone">
        <h3>⚠️ Reiniciar Roteador</h3>
        <p>O roteador será reiniciado. A conexão será interrompida por ~2 minutos.</p>
        <button class="btn-danger" id="reboot-btn">⏻ Reiniciar Agora</button>
      </div>

      <div class="danger-zone" style="border-color: #c0392b; background: #fff5f5;">
        <h3 style="color: #c0392b;">🔥 Redefinir para as configurações padrão</h3>
        <p>Todas as configurações serão apagadas. O roteador reiniciará como se fosse novo.</p>
        <button class="btn-danger" id="factory-reset-btn">Redefinir e Reiniciar</button>
      </div>`;

    // Eventos
    el.querySelector('#sys-refresh')?.addEventListener('click', load);

    el.querySelector('#edit-hostname-btn')?.addEventListener('click', () => openHostnameModal(d.hostname));
    el.querySelector('#change-pwd-btn')?.addEventListener('click', openChangePasswordModal);
    el.querySelector('#hostname-display')?.addEventListener('click', () => openHostnameModal(d.hostname));

    el.querySelector('#datetime-config-btn')?.addEventListener('click', openDateTimeModal);
    el.querySelector('#datetime-display')?.addEventListener('click', openDateTimeModal);

    el.querySelector('#luci-btn')?.addEventListener('click', () => {
      Modal.open({
        title: 'Abrir LuCI',
        body: `<p>Você será redirecionado para a interface de administração padrão do OpenWRT (LuCI).</p>
               <p style="color:var(--muted);font-size:.85rem">Algumas configurações podem exigir conhecimento avançado.</p>`,
        confirmLabel: 'Ir para LuCI',
        confirmClass: 'btn-primary',
        onConfirm: () => {
          window.location.href = '/cgi-bin/luci/';
          return true;
        },
      });
    });

    el.querySelector('#reboot-btn')?.addEventListener('click', () => {
      Modal.open({
        title: 'Confirmar Reinicialização',
        body: `<p>Deseja reiniciar o roteador agora?<br>
               A conexão será interrompida por aproximadamente <b>2 minutos</b>.</p>`,
        confirmLabel: 'Reiniciar', confirmClass: 'btn-danger',
        onConfirm: async () => {
          try {
            await API.reboot();
            startCountdown(120, 'Reiniciando roteador...', 'A página será recarregada automaticamente.');
            return true;
          } catch {
            Toast.show('Erro ao enviar comando de reboot', 'err');
            return false;
          }
        },
      });
    });

    el.querySelector('#factory-reset-btn')?.addEventListener('click', () => {
      Modal.open({
        title: 'Redefinir para Padrão de Fábrica',
        body: `<p><b>Tem certeza?</b></p>
               <p>Todas as configurações atuais serão perdidas permanentemente. O roteador será reiniciado em modo padrão.</p>
               <p style="color:var(--red); font-weight:600;">Esta ação não pode ser desfeita.</p>`,
        confirmLabel: 'Redefinir Tudo', confirmClass: 'btn-danger',
        onConfirm: async () => {
          try {
            await API.factoryReset();
            startCountdown(120, 'Redefinindo roteador...', 'O roteador reiniciará como novo.', 'red');
            return true;
          } catch {
            Toast.show('Erro ao iniciar reset de fábrica', 'err');
            return false;
          }
        },
      });
    });

    // Firmware
    const fileInput = el.querySelector('#fw-file-input');
    const selectBtn = el.querySelector('#fw-select-btn');
    const fileName  = el.querySelector('#fw-file-name');
    const startBtn  = el.querySelector('#fw-start-btn');
    const keepCheck = el.querySelector('#fw-keep-settings');
    const progressContainer = el.querySelector('#fw-progress-container');
    const progressFill     = el.querySelector('#fw-progress-fill');
    const progressText     = el.querySelector('#fw-progress-text');
    const fwError          = el.querySelector('#fw-error');

    let selectedFile = null;

    selectBtn.addEventListener('click', () => fileInput.click());

    fileInput.addEventListener('change', () => {
      if (fileInput.files.length > 0) {
        selectedFile = fileInput.files[0];
        fileName.textContent = selectedFile.name;
        startBtn.disabled = false;
        fwError.style.display = 'none';
      } else {
        selectedFile = null;
        fileName.textContent = 'Nenhum arquivo selecionado';
        startBtn.disabled = true;
      }
    });

    startBtn.addEventListener('click', async () => {
      if (!selectedFile) return;
      const keepSettings = keepCheck.checked;
      startBtn.disabled = true;
      progressContainer.hidden = false;
      fwError.style.display = 'none';
      try {
        await API.firmwareUpload(selectedFile, keepSettings, (pct) => {
          progressFill.style.width = pct + '%';
          progressText.textContent = pct + '%';
        });
        const flashRes = await API.firmwareFlash(keepSettings);
        if (!flashRes.ok) throw new Error(flashRes.error || 'Falha ao iniciar atualização');
        startCountdown(120, 'Atualizando firmware...', 'O roteador será reiniciado automaticamente.');
      } catch (e) {
        fwError.textContent = 'Erro: ' + (e.message || 'Falha na atualização');
        fwError.style.display = 'block';
        startBtn.disabled = false;
        progressContainer.hidden = true;
        document.getElementById('reboot-overlay').setAttribute('hidden', '');
      }
    });

    updateDateTimeDisplay();
  }

  async function updateDateTimeDisplay(forceZonename) {
    const span = document.getElementById('datetime-display');
    if (!span) return;
    try {
      const tz = await API.getTimezone();
      if (tz.ok) {
        const zonename = forceZonename || tz.zonename;
        const label = getTimezoneLabel(zonename);
        span.textContent = `${tz.datetime} (${label})`;
      } else {
        span.textContent = 'Erro ao obter';
      }
    } catch {
      span.textContent = 'Erro ao obter';
    }
  }

  async function openDateTimeModal() {
    let tzData, ntpData;
    try {
      tzData = await API.getTimezone();
      if (!tzData.ok) throw new Error(tzData.error);
      ntpData = await API.listNtpServers();
      if (!ntpData.ok) throw new Error(ntpData.error);
    } catch (e) {
      Toast.show('Erro ao carregar configurações: ' + e.message, 'err');
      return;
    }

    const currentZonename = tzData.zonename;
    const originalServers = [...(ntpData.servers || [])];
    let pendingServers = [...originalServers];

    let matched = false;
    let tzOptions = TIMEZONE_OPTIONS.map(opt => {
      const selected = (opt.zonename === currentZonename) ? ' selected' : '';
      if (opt.zonename === currentZonename) matched = true;
      return `<option value="${opt.zonename}|${opt.timezone}"${selected}>${opt.label}</option>`;
    }).join('');

    if (!matched && currentZonename) {
      tzOptions = `<option value="${currentZonename}|${h(tzData.timezone)}" selected>${h(currentZonename)} (atual)</option>` + tzOptions;
    }

    const renderNtpList = () => {
      const container = document.getElementById('ntp-list-container');
      if (!container) return;
      container.innerHTML = pendingServers.length === 0
        ? '<div style="color:var(--muted);font-size:.85rem">Nenhum servidor NTP configurado.</div>'
        : `<ul class="ntp-list">
            ${pendingServers.map(s => `
              <li>
                <code>${h(s)}</code>
                <button class="btn-icon js-del-ntp" data-server="${h(s)}" title="Remover">🗑️</button>
              </li>
            `).join('')}
          </ul>`;
    };

    Modal.open({
      title: 'Data/Hora e NTP',
      body: `
        <div class="fg">
          <label>Data/Hora atual</label>
          <div style="padding:8px;background:var(--surface-2);border-radius:var(--radius);">${h(tzData.datetime)}</div>
        </div>
        <div class="fg">
          <label>Fuso horário</label>
          <select id="m-tz-select">${tzOptions}</select>
        </div>
        <div class="fg">
          <label>Servidores NTP</label>
          <div id="ntp-list-container"></div>
          <div style="display:flex;gap:8px;margin-top:8px;">
            <input type="text" id="m-ntp-input" placeholder="ex: pool.ntp.org">
            <button class="btn-outline btn-sm" id="m-ntp-add">Adicionar</button>
          </div>
          <div id="m-ntp-err" class="form-err" hidden></div>
        </div>`,
      confirmLabel: 'Salvar configurações',
      confirmClass: 'btn-primary',
      onOpen: () => {
        renderNtpList();

        document.getElementById('m-ntp-add')?.addEventListener('click', () => {
          const input = document.getElementById('m-ntp-input');
          const errEl = document.getElementById('m-ntp-err');
          const server = input.value.trim();
          if (!server) {
            errEl.textContent = 'Digite um endereço de servidor.';
            errEl.hidden = false;
            return;
          }
          if (pendingServers.includes(server)) {
            errEl.textContent = 'Servidor já adicionado.';
            errEl.hidden = false;
            return;
          }
          pendingServers.push(server);
          input.value = '';
          errEl.hidden = true;
          renderNtpList();
        });

        document.getElementById('modal-body').addEventListener('click', (e) => {
          const btn = e.target.closest('.js-del-ntp');
          if (!btn) return;
          const server = btn.dataset.server;
          pendingServers = pendingServers.filter(s => s !== server);
          renderNtpList();
        });
      },
      onConfirm: async () => {
        const select = document.getElementById('m-tz-select');
        const [zonename, timezone] = select.value.split('|');
        const okBtn = document.getElementById('modal-ok');
        const originalText = okBtn.textContent;
        okBtn.disabled = true;
        okBtn.textContent = 'Salvando…';

        try {
          const tzRes = await API.setTimezone(zonename, timezone);
          if (!tzRes.ok) throw new Error(tzRes.error);

          const toAdd = pendingServers.filter(s => !originalServers.includes(s));
          const toRemove = originalServers.filter(s => !pendingServers.includes(s));

          for (const s of toRemove) {
            const res = await API.removeNtpServer(s);
            if (!res.ok) throw new Error(res.error);
          }
          for (const s of toAdd) {
            const res = await API.addNtpServer(s);
            if (!res.ok) throw new Error(res.error);
          }

          Toast.show('Configurações salvas', 'ok');
          updateDateTimeDisplay(zonename);
          return true;
        } catch (e) {
          Toast.show('Erro: ' + e.message, 'err');
          return false;
        } finally {
          if (document.getElementById('modal-overlay').hidden === false) {
            okBtn.disabled = false;
            okBtn.textContent = originalText;
          }
        }
      },
    });
  }

  function openHostnameModal(currentHostname) {
    Modal.open({
      title: 'Alterar Hostname',
      body: `
        <div class="fg">
          <label>Novo hostname</label>
          <input type="text" id="m-hostname" value="${h(currentHostname)}" maxlength="63" placeholder="ex: MeuRoteador">
          <div style="font-size:.75rem;color:var(--muted);margin-top:4px">Apenas letras, números, hífen e ponto. Máximo 63 caracteres.</div>
        </div>
        <div id="m-hostname-err" class="form-err" hidden></div>`,
      confirmLabel: 'Salvar',
      onConfirm: async () => {
        const input = document.getElementById('m-hostname');
        const errEl = document.getElementById('m-hostname-err');
        const okBtn = document.getElementById('modal-ok');
        const newHostname = input.value.trim();
        errEl.hidden = true;

        if (!newHostname) {
          errEl.textContent = 'O hostname não pode ficar vazio.';
          errEl.hidden = false;
          return false;
        }
        const valid = /^[a-zA-Z0-9][a-zA-Z0-9.-]{0,61}[a-zA-Z0-9]$/.test(newHostname);
        if (!valid) {
          errEl.textContent = 'Hostname inválido. Use apenas letras, números, hífen e ponto (não pode começar/terminar com hífen/ponto).';
          errEl.hidden = false;
          return false;
        }

        const originalText = okBtn.textContent;
        okBtn.disabled = true;
        okBtn.textContent = 'Salvando…';
        try {
          const res = await API.changeHostname(newHostname);
          if (!res.ok) throw new Error(res.error || 'Erro desconhecido');
          Toast.show('Hostname alterado com sucesso!', 'ok');
          setTimeout(() => location.reload(), 1500);
          return true;
        } catch (e) {
          errEl.textContent = e.message;
          errEl.hidden = false;
          okBtn.disabled = false;
          okBtn.textContent = originalText;
          return false;
        }
      },
    });
  }

  function openChangePasswordModal() {
    Modal.open({
      title: 'Alterar Senha',
      body: `
        <div class="fg">
          <label>Senha atual</label>
          <div class="pw-wrap">
            <input type="password" id="m-pwd-current" autocomplete="current-password" placeholder="Digite a senha atual">
            <button type="button" class="pw-eye" data-target="m-pwd-current">👁</button>
          </div>
        </div>
        <div class="fg">
          <label>Nova senha</label>
          <div class="pw-wrap">
            <input type="password" id="m-pwd-new" autocomplete="new-password" placeholder="Mínimo 8 caracteres">
            <button type="button" class="pw-eye" data-target="m-pwd-new">👁</button>
          </div>
          <div class="inp-hint" id="m-pwd-strength"></div>
        </div>
        <div class="fg">
          <label>Confirmar nova senha</label>
          <div class="pw-wrap">
            <input type="password" id="m-pwd-confirm" autocomplete="new-password" placeholder="Repita a nova senha">
            <button type="button" class="pw-eye" data-target="m-pwd-confirm">👁</button>
          </div>
          <div class="inp-hint" id="m-pwd-match"></div>
        </div>
        <div id="m-pwd-err" class="form-err" hidden></div>`,
      confirmLabel: 'Salvar',
      onOpen: () => {
        // Botões de olho
        document.querySelectorAll('.pw-eye[data-target]').forEach(btn => {
          btn.addEventListener('click', () => {
            const inp = document.getElementById(btn.dataset.target);
            if (!inp) return;
            inp.type = inp.type === 'password' ? 'text' : 'password';
            btn.textContent = inp.type === 'password' ? '👁' : '🙈';
          });
        });

        // Indicador de força da senha
        document.getElementById('m-pwd-new')?.addEventListener('input', () => {
          const val = document.getElementById('m-pwd-new').value;
          const hint = document.getElementById('m-pwd-strength');
          const inp  = document.getElementById('m-pwd-new');
          if (!val) {
            hint.textContent = ''; inp.className = ''; return;
          }
          const strong = val.length >= 12 && /[A-Z]/.test(val) && /[0-9]/.test(val) && /[^A-Za-z0-9]/.test(val);
          const medium = val.length >= 8;
          if (strong) {
            hint.textContent = '✔ Senha forte'; hint.className = 'inp-hint hint-ok';
            inp.className = 'inp-valid';
          } else if (medium) {
            hint.textContent = '~ Senha aceitável (adicione números e símbolos para fortalecer)';
            hint.className = 'inp-hint'; inp.className = '';
          } else {
            hint.textContent = '✖ Muito curta (mínimo 8 caracteres)';
            hint.className = 'inp-hint hint-err'; inp.className = 'inp-invalid';
          }
          // Atualiza match ao digitar nova senha também
          checkMatch();
        });

        // Indicador de correspondência
        function checkMatch() {
          const nw  = document.getElementById('m-pwd-new')?.value || '';
          const cf  = document.getElementById('m-pwd-confirm')?.value || '';
          const hint = document.getElementById('m-pwd-match');
          const inp  = document.getElementById('m-pwd-confirm');
          if (!cf) { hint.textContent = ''; inp.className = ''; return; }
          if (nw === cf) {
            hint.textContent = '✔ Senhas coincidem'; hint.className = 'inp-hint hint-ok';
            inp.className = 'inp-valid';
          } else {
            hint.textContent = '✖ Senhas não coincidem'; hint.className = 'inp-hint hint-err';
            inp.className = 'inp-invalid';
          }
        }
        document.getElementById('m-pwd-confirm')?.addEventListener('input', checkMatch);
      },
      onConfirm: async () => {
        const current = document.getElementById('m-pwd-current').value;
        const newPwd  = document.getElementById('m-pwd-new').value;
        const confirm = document.getElementById('m-pwd-confirm').value;
        const errEl   = document.getElementById('m-pwd-err');
        const okBtn   = document.getElementById('modal-ok');
        errEl.hidden  = true;

        if (!current) {
          errEl.textContent = 'Digite a senha atual.'; errEl.hidden = false; return false;
        }
        if (newPwd.length < 8) {
          errEl.textContent = 'A nova senha deve ter ao menos 8 caracteres.'; errEl.hidden = false; return false;
        }
        if (newPwd !== confirm) {
          errEl.textContent = 'As senhas não coincidem.'; errEl.hidden = false; return false;
        }

        const originalText = okBtn.textContent;
        okBtn.disabled = true; okBtn.textContent = 'Salvando…';
        try {
          const res = await API.changePassword(current, newPwd);
          if (!res.ok) throw new Error(res.error || 'Erro desconhecido');
          Toast.show('Senha alterada com sucesso!', 'ok');
          return true;
        } catch (e) {
          errEl.textContent = e.message; errEl.hidden = false;
          okBtn.disabled = false; okBtn.textContent = originalText;
          return false;
        }
      },
    });
  }

  function startCountdown(sec, title, subtitle, theme = 'normal') {
    const overlay = document.getElementById('reboot-overlay');
    overlay.querySelector('h2').textContent = title;
    overlay.querySelector('p').textContent = subtitle;
    const secEl = document.getElementById('rb-sec');
    overlay.removeAttribute('hidden');

    // Aplica tema vermelho se solicitado
    if (theme === 'red') {
      overlay.classList.add('reset-overlay');
    } else {
      overlay.classList.remove('reset-overlay');
    }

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
      <div class="sec-head"><h2>Sobre o dispositivo</h2></div>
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