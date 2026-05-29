/* ═══════════════════════════════════════════════════
   tab-system.js — aba Sistema + Firmware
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

      <!-- FIRMWARE UPDATE (inspirado no app Android) -->
      <div class="danger-zone" style="margin-bottom:20px;">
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

    // Refresh
    el.querySelector('#sys-refresh')?.addEventListener('click', load);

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

    // Firmware UI events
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
      console.log('[FW] Iniciando upload, keepSettings =', keepSettings);
      startBtn.disabled = true;
      progressContainer.hidden = false;
      fwError.style.display = 'none';
      try {
        console.log('[FW] Chamando firmwareUpload...');
        await API.firmwareUpload(selectedFile, keepSettings, (pct) => {
          console.log('[FW] Upload progress:', pct + '%');
          progressFill.style.width = pct + '%';
          progressText.textContent = pct + '%';
        });
        console.log('[FW] Upload concluído.');

        console.log('[FW] Chamando firmwareFlash...');
        const flashRes = await API.firmwareFlash(keepSettings);
        console.log('[FW] Resposta do flash:', flashRes);
        if (!flashRes.ok) {
          throw new Error(flashRes.error || 'Falha ao iniciar atualização');
        }
        console.log('[FW] Flash aceito, iniciando contador...');
        startCountdown(120, 'Atualizando firmware...', 'O roteador será reiniciado automaticamente.');
      } catch (e) {
        console.error('[FW] Erro:', e.message);
        fwError.textContent = 'Erro: ' + (e.message || 'Falha na atualização');
        fwError.style.display = 'block';
        startBtn.disabled = false;
        progressContainer.hidden = true;
        document.getElementById('reboot-overlay').setAttribute('hidden', '');
      }
    });
  }

  function startCountdown(sec, title = 'Reiniciando roteador...', subtitle = 'A página será recarregada automaticamente.') {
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