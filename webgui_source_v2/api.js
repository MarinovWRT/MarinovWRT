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
