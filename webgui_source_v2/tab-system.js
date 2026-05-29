'use strict';

const TabSystem = (() => {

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
        <!-- Hostname (editável) -->
        <div class="info-row">
          <div class="info-label">Hostname</div>
          <div class="info-value">
            <span id="hostname-display" class="editable-hostname" title="Clique para editar o hostname">${h(d.hostname)}</span>
            <button class="btn-icon" id="edit-hostname-btn" title="Editar hostname" style="margin-left: 6px; font-size: 0.9rem;">✏️</button>
          </div>
        </div>

        <!-- Versão do MarinovWRT -->
        <div class="info-row">
          <div class="info-label">Versão do MarinovWRT</div>
          <div class="info-value">2.0</div>
        </div>

        <!-- Uptime -->
        <div class="info-row">
          <div class="info-label">Uptime</div>
          <div class="info-value">${h(d.uptime)}</div>
        </div>

        <!-- Load Average -->
        <div class="info-row">
          <div class="info-label">Load Average</div>
          <div class="info-value">${h(d.load)}</div>
        </div>

        <!-- RAM usada -->
        <div class="info-row">
          <div class="info-label">RAM usada</div>
          <div class="info-value">${d.mem_used_mb} MB / ${d.mem_total_mb} MB (${memPct}%)</div>
        </div>
      </div>

      <!-- FIRMWARE UPDATE -->
      <div class="danger-zone" style="margin-top: 24px; margin-bottom: 20px;">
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
      </div>`;

    // Eventos
    el.querySelector('#sys-refresh')?.addEventListener('click', load);

    // Hostname editável
    el.querySelector('#edit-hostname-btn')?.addEventListener('click', () => openHostnameModal(d.hostname));
    el.querySelector('#hostname-display')?.addEventListener('click', () => openHostnameModal(d.hostname));

    // Reboot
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

  function startCountdown(sec, title, subtitle) {
    const overlay = document.getElementById('reboot-overlay');
    overlay.querySelector('h2').textContent = title;
    overlay.querySelector('p').textContent = subtitle;
    const secEl = document.getElementById('rb-sec');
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