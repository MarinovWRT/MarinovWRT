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
