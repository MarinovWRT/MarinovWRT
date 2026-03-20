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
