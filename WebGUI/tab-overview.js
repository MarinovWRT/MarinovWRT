/* ═══════════════════════════════════════════════════
   tab-overview.js — aba Visão Geral (Dashboard)
   Cards: WAN (Status), Wi-Fi (Senhas), Dispositivos (DHCP)
═══════════════════════════════════════════════════ */

'use strict';

const TabOverview = (() => {

  function el() { return document.getElementById('tab-overview'); }

  async function load() {
    el().innerHTML = `
      <div class="sec-head">
        <h2>Visão Geral do Roteador</h2>
        <button class="btn-outline btn-sm" id="ov-refresh">↺ Atualizar</button>
      </div>
      <div class="msg-loading" id="ov-loading">Carregando informações do sistema...</div>
      <div id="ov-content" style="display: none; flex-direction: column; gap: 20px; padding-bottom: 30px;"></div>
    `;

    document.getElementById('ov-refresh').addEventListener('click', load);

    try {
      // 1. Inicia o carregamento das informações base
      const [netRes, wifiRes, dhcpRes] = await Promise.all([
        API.networkStatus(),
        API.wifiList(),
        API.dhcpList()
      ]);

      // 2. Busca de senhas Wi-Fi:
      // Pega o primeiro SSID de cada rádio e faz uma request individual pra pegar a senha real
      const wifiDetails = [];
      if (wifiRes.ok && wifiRes.radios) {
        const ssidPromises = [];
        for (const r of wifiRes.radios) {
          if (r.interfaces && r.interfaces.length > 0) {
            const mainIface = r.interfaces[0];
            const p = API.wifiGetSsid(mainIface.section).then(details => ({
              radioName: r.name,
              band: r.band,
              ...mainIface,
              key: details.ok ? details.key : '',
              encryptionFull: details.ok ? details.encryption : mainIface.encryption
            })).catch(() => null);
            ssidPromises.push(p);
          }
        }
        
        const resolvedSsids = await Promise.all(ssidPromises);
        resolvedSsids.forEach(s => { if (s) wifiDetails.push(s); });
      }

      // 3. Oculta loading e renderiza conteúdo
      document.getElementById('ov-loading').style.display = 'none';
      const content = document.getElementById('ov-content');
      content.style.display = 'flex';
      
      content.innerHTML = `
        ${renderWanCard(netRes)}
        ${renderWifiCard(wifiDetails)}
        ${renderDhcpCard(dhcpRes)}
      `;

    } catch (e) {
      document.getElementById('ov-loading').innerHTML = `Erro ao carregar visão geral: ${h(e.message)}`;
    }
  }

  /* ── 1. Cartão de Informações WAN ── */
  function renderWanCard(net) {
    if (!net || !net.ok) return `<div class="msg-empty">Erro ao ler status da WAN.</div>`;

    const statusIcon = net.internet ? '🟢' : '🔴';
    const statusText = net.internet ? 'Online' : 'Offline / Sem Internet';
    
    return `
      <div class="sf-card">
        <div class="sf-title" style="margin-bottom: 12px; font-size: 1.1rem;">
          🌐 Conexão com a Internet (WAN)
        </div>
        
        <div style="display: flex; align-items: center; gap: 8px; margin-bottom: 16px;">
          <span style="font-size: 1.2rem;">${statusIcon}</span>
          <strong style="font-size: 1.1rem; color: ${net.internet ? '#10b981' : '#ef4444'};">${statusText}</strong>
        </div>

        <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 16px;">
          <div>
            <div class="sf-sub">IPv4</div>
            <div style="margin-top: 4px;">
              <div><b>IP:</b> ${net.wan.up && net.wan.ip ? h(net.wan.ip) : '<i>Desconectado</i>'}</div>
              ${net.wan.up && net.wan.ip ? `
                <div><b>Gateway:</b> ${h(net.wan.gw || 'N/A')}</div>
                <div><b>DNS:</b> ${h(net.wan.dns || 'N/A')}</div>
              ` : ''}
            </div>
          </div>
          
          <div>
            <div class="sf-sub">IPv6</div>
            <div style="margin-top: 4px;">
              <div><b>IP:</b> ${net.wan6.up && net.wan6.ip ? h(net.wan6.ip) : '<i>Desconectado</i>'}</div>
              ${net.wan6.up && net.wan6.ip ? `
                <div><b>Gateway:</b> ${h(net.wan6.gw || 'N/A')}</div>
                <div><b>DNS:</b> ${h(net.wan6.dns || 'N/A')}</div>
              ` : ''}
            </div>
          </div>
        </div>
      </div>
    `;
  }

  /* ── 2. Cartão de Resumo do Wi-Fi ── */
  function renderWifiCard(networks) {
    if (!networks || networks.length === 0) {
      return `
        <div class="sf-card">
          <div class="sf-title">📡 Redes Wi-Fi</div>
          <div class="msg-empty" style="padding:10px 0;">Nenhuma rede Wi-Fi configurada.</div>
        </div>
      `;
    }

    const bandLabel = (b) => b === '2g' ? '2.4 GHz' : b === '5g' ? '5 GHz' : b === '6g' ? '6 GHz' : b;
    const isEncrypted = (enc) => enc && enc !== 'none';

    let html = `
      <div class="sf-card">
        <div class="sf-title" style="margin-bottom: 12px; font-size: 1.1rem;">
          📡 Redes Wi-Fi (Principais)
        </div>
        <div style="display: grid; grid-template-columns: repeat(auto-fit, minmax(250px, 1fr)); gap: 16px;">
    `;

    networks.forEach((net, index) => {
      const isSecured = isEncrypted(net.encryptionFull);
      const encText = isSecured ? 'Com Senha' : 'Aberta (Sem Senha)';
      
      html += `
        <div style="background: var(--bg-body); padding: 12px; border-radius: 8px; border: 1px solid var(--border);">
          <div class="sf-sub" style="font-weight: bold; margin-bottom: 6px;">Banda: ${bandLabel(net.band)}</div>
          <div style="margin-bottom: 4px;"><b>SSID:</b> ${h(net.ssid || '(sem nome)')}</div>
          <div style="margin-bottom: 8px;"><b>Status:</b> ${net.up ? '<span class="badge b-on">Ativa</span>' : '<span class="badge b-off">Inativa</span>'}</div>
          
          <div style="font-size: 0.9rem;">
            <b>Segurança:</b> ${h(encText)}
            ${isSecured ? `
              <div style="margin-top: 4px;"><b>Senha:</b> ${h(net.key)}</div>
            ` : ''}
          </div>
        </div>
      `;
    });

    html += `</div></div>`;
    return html;
  }

  /* ── 3. Cartão de Dispositivos Conectados (DHCP) ── */
  function renderDhcpCard(dhcp) {
    const clients = (dhcp && dhcp.ok && dhcp.clients) ? dhcp.clients : [];
    
    if (clients.length === 0) {
      return `
        <div class="sf-card">
          <div class="sf-title" style="margin-bottom: 12px; font-size: 1.1rem;">💻 Dispositivos Conectados</div>
          <div class="msg-empty" style="padding:10px 0;">Nenhum dispositivo conectado no momento.</div>
        </div>
      `;
    }

    let rows = clients.map(c => `
      <tr>
        <td style="padding: 8px 0;"><b>${h(c.hostname)}</b></td>
        <td style="padding: 8px 0;">${h(c.ip)}</td>
        <td style="padding: 8px 0; color: var(--fg-muted); font-size: 0.85em;">${h(c.mac.toUpperCase())}</td>
      </tr>
    `).join('');

    return `
      <div class="sf-card">
        <div class="sf-title" style="margin-bottom: 12px; font-size: 1.1rem;">
          💻 Dispositivos Conectados (${clients.length})
        </div>
        <div style="overflow-x: auto;">
          <table style="width: 100%; text-align: left; border-collapse: collapse; font-size: 0.95rem;">
            <thead>
              <tr style="border-bottom: 1px solid var(--border);">
                <th style="padding-bottom: 8px; font-weight: normal; color: var(--fg-muted);">Hostname</th>
                <th style="padding-bottom: 8px; font-weight: normal; color: var(--fg-muted);">Endereço IP</th>
                <th style="padding-bottom: 8px; font-weight: normal; color: var(--fg-muted);">MAC Address</th>
              </tr>
            </thead>
            <tbody>
              ${rows}
            </tbody>
          </table>
        </div>
      </div>
    `;
  }

  return { load };
})();