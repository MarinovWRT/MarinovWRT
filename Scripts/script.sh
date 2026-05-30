#!/bin/bash
# deploy.sh — envia arquivos do MarinovWRT via SSH + cat
# Compatível com OpenWRT (não precisa de scp/sftp/base64)
# Uso: coloque na mesma pasta dos arquivos e execute: bash deploy.sh

set -e

ROUTER="192.168.1.1"
PORT="2007"
USER="root"
SSH="ssh -p $PORT -o StrictHostKeyChecking=no -o BatchMode=no"

DIR="$(cd "$(dirname "$0")" && pwd)"

echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "  MarinovWRT — Deploy para $ROUTER:$PORT"
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"

# ── 1. Verifica arquivos essenciais ────────────
REQUIRED=(index.html style.css api.js app.js tab-wifi.js tab-dhcp.js tab-firewall.js tab-system.js tab-overview.js mwrt)
MISSING=()
for f in "${REQUIRED[@]}"; do
    [[ -f "$DIR/$f" ]] || MISSING+=("$f")
done
if [[ ${#MISSING[@]} -gt 0 ]]; then
    echo "❌ Arquivos não encontrados em $DIR:"
    for f in "${MISSING[@]}"; do echo "   • $f"; done
    exit 1
fi
echo "✔ Todos os arquivos essenciais encontrados em: $DIR"
echo ""

# ── Função: cat local | ssh "cat > remoto" ─────
upload() {
    local src="$1"
    local dst="$2"
    echo "   ↑ $(basename "$src") → $dst"
    cat "$src" | $SSH "$USER@$ROUTER" "cat > $dst"
}

# ── 2. Cria diretórios ──────────────────────────
echo "→ Criando diretórios no roteador..."
$SSH "$USER@$ROUTER" "mkdir -p /www/cgi-bin /www/assets/icons"

# ── 3. Envia arquivos web ───────────────────────
echo "→ Enviando arquivos web..."
for f in index.html style.css api.js app.js tab-wifi.js tab-dhcp.js tab-firewall.js tab-system.js tab-overview.js; do
    upload "$DIR/$f" "/www/$f"
done

# ── 4. Envia assets (ícones, imagens, etc.) ────
if [[ -d "$DIR/assets" ]]; then
    echo "→ Enviando assets..."
    while IFS= read -r -d '' file; do
        rel="${file#$DIR/}"                          # caminho relativo: assets/icons/update.png
        dest="/www/$rel"
        # Garante que o diretório destino existe
        dest_dir=$(dirname "$dest")
        $SSH "$USER@$ROUTER" "mkdir -p $dest_dir"
        echo "   ↑ $rel → $dest"
        cat "$file" | $SSH "$USER@$ROUTER" "cat > $dest"
    done < <(find "$DIR/assets" -type f -print0)
fi

# ── 5. Envia CGI ────────────────────────────────
echo "→ Enviando CGI backend..."
upload "$DIR/mwrt" "/www/cgi-bin/mwrt"

# ── 6. Permissões e uhttpd ──────────────────────
echo "→ Configurando permissões e uhttpd..."
$SSH "$USER@$ROUTER" '
    chmod +x /www/cgi-bin/mwrt
    CGI=$(uci get uhttpd.main.cgi_prefix 2>/dev/null)
    if [ "$CGI" != "/cgi-bin" ]; then
        uci set uhttpd.main.cgi_prefix="/cgi-bin"
        uci commit uhttpd
        echo "   ✔ cgi_prefix configurado"
    else
        echo "   ✔ cgi_prefix já OK"
    fi
    /etc/init.d/uhttpd restart
    echo "   ✔ uhttpd reiniciado"
'

# ── 7. Teste ────────────────────────────────────
echo "→ Testando CGI..."
RESULT=$($SSH "$USER@$ROUTER" \
    'wget -qO- "http://127.0.0.1/cgi-bin/mwrt?action=status" 2>/dev/null' || true)

if printf '%s' "$RESULT" | grep -q '"ok"'; then
    echo "   ✔ CGI respondendo corretamente"
    echo ""
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
    echo "  ✅ Deploy concluído!"
    echo "  Acesse: http://$ROUTER/"
    echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
else
    echo "  ⚠ CGI não respondeu. Verifique:"
    echo "    ssh -p $PORT $USER@$ROUTER 'ash -n /www/cgi-bin/mwrt'"
    echo "  Resposta raw: $RESULT"
fi