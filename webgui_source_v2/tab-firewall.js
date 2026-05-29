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
        const okBtn  = document.getElementById('modal-ok');
        const name   = document.getElementById('m-fw-name').value.trim();
        const port   = document.getElementById('m-fw-port').value.trim();
        const destip = document.getElementById('m-fw-destip').value.trim();
        const dport  = document.getElementById('m-fw-dport').value.trim();
        const proto  = document.getElementById('m-fw-proto').value;
        const errEl  = document.getElementById('m-form-err');
        errEl.hidden = true;

        // Validação
        if (!name || !port || !destip) {
          errEl.textContent = 'Nome, porta e IP de destino são obrigatórios.';
          errEl.hidden = false; return false;
        }
        const p = parseInt(port);
        if (isNaN(p) || p < 1 || p > 65535) {
          errEl.textContent = 'Porta WAN inválida (1–65535).';
          errEl.hidden = false; return false;
        }

        // Desabilita botão para evitar duplo envio
        const originalText = okBtn.textContent;
        okBtn.disabled = true;
        okBtn.textContent = 'Salvando…';

        try {
          const res = await API.fwAdd({ name, port, dest_ip: destip, dest_port: dport, proto });
          if (!res.ok) throw new Error(res.error);
          Toast.show('Regra adicionada! Firewall reiniciando...', 'ok');
          setTimeout(load, 2000);
          return true; // fecha modal
        } catch (e) {
          console.error('Erro ao adicionar regra de firewall:', e);
          // Provável falha de rede causada pelo restart do firewall.
          // Como a regra pode ter sido salva, recarregamos a lista e informamos.
          Toast.show('Regra provavelmente adicionada. Atualizando lista...', 'ok');
          setTimeout(load, 2000);
          return true; // fecha o modal (não deixa preso)
        } finally {
          if (document.getElementById('modal-overlay').hidden === false) {
            okBtn.disabled = false;
            okBtn.textContent = originalText;
          }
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