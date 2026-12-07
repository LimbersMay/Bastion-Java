#!/usr/bin/env bash
# Cambia entre varias cuentas de Codex guardando copias de ~/.codex/auth.json.
#
#   codex-cuenta guardar <nombre>   guarda la sesión actual con ese nombre
#   codex-cuenta nueva <nombre>     cierra la sesión, entra con otra cuenta (navegador) y la guarda
#   codex-cuenta usar <nombre>      pasa a una cuenta guardada
#   codex-cuenta lista              cuentas guardadas (la activa, con *)
#   codex-cuenta estado             qué dice Codex de la sesión actual
#
# Al cambiar, la sesión que se deja se vuelve a guardar en su archivo: Codex renueva sus claves con el uso, y una
# copia vieja podría dejar de valer.
set -euo pipefail

CODEX="${CODEX:-$HOME/.local/bin/codex}"
DIR="$HOME/.codex"
AUTH="$DIR/auth.json"
CUENTAS="$DIR/cuentas"
ACTIVA="$CUENTAS/.activa"

mkdir -p "$CUENTAS"
chmod 700 "$CUENTAS"

error() { echo "codex-cuenta: $*" >&2; exit 1; }

nombre_valido() {
	[[ "${1:-}" =~ ^[A-Za-z0-9._-]+$ ]] || error "falta el nombre o tiene caracteres raros (usa letras, números, . _ -)"
}

activa() { [[ -f "$ACTIVA" ]] && cat "$ACTIVA" || true; }

# Una tarea de Codex trabajando (Astra desde Claude, o `codex exec`) puede reescribir auth.json a medias: mejor no
# cambiar entonces. Los procesos que siempre están abiertos (la extensión de VS Code, el puente del plugin) no cuentan.
sin_codex_en_marcha() {
	if pgrep -f 'codex-compan[i]on\.mjs (task|review)|codex [e]xec' >/dev/null; then
		error "hay una tarea de Codex trabajando; espera a que termine (pgrep -af codex)"
	fi
}

# Los procesos de Codex que siguen abiertos aún tienen la cuenta anterior en memoria.
avisar_procesos_abiertos() {
	# El puente del plugin de Codex de Claude: se cierra y el plugin abre otro solo en la siguiente llamada.
	if pgrep -f 'app-server-brok[e]r\.mjs' >/dev/null; then
		pkill -f 'app-server-brok[e]r\.mjs' || true
		pkill -f '@openai/codex/.*/codex app-serve[r]' || true
		echo "Cerrado el puente del plugin de Codex de Claude: usará la cuenta nueva en la siguiente llamada."
	fi
	if pgrep -f '\.vscode/extensions/openai\.chatg[p]t' >/dev/null; then
		echo "Ojo: la extensión de ChatGPT de VS Code sigue con la cuenta anterior. Recarga VS Code ya"
		echo "(Ctrl+Shift+P → «Developer: Reload Window»); si no, al renovar sus claves podría pisar la cuenta nueva."
	fi
}

guardar() {
	nombre_valido "$1"
	[[ -f "$AUTH" ]] || error "no hay sesión iniciada ($AUTH no existe)"
	install -m 600 "$AUTH" "$CUENTAS/$1.json"
	echo "$1" > "$ACTIVA"
	echo "Guardada la sesión actual como «$1»."
}

# Vuelve a guardar la sesión activa antes de dejarla (con sus claves renovadas).
guardar_la_que_se_deja() {
	local actual
	actual="$(activa)"
	if [[ -n "$actual" && -f "$AUTH" ]]; then
		install -m 600 "$AUTH" "$CUENTAS/$actual.json"
	elif [[ -f "$AUTH" ]]; then
		local copia="sin-nombre-$(date +%Y%m%d-%H%M%S)"
		install -m 600 "$AUTH" "$CUENTAS/$copia.json"
		echo "La sesión actual no tenía nombre: guardada como «$copia» por si acaso."
	fi
}

usar() {
	nombre_valido "$1"
	[[ -f "$CUENTAS/$1.json" ]] || error "no hay ninguna cuenta guardada como «$1» (mira: codex-cuenta lista)"
	sin_codex_en_marcha
	[[ "$(activa)" == "$1" ]] && { echo "Ya estás en «$1»."; return; }
	guardar_la_que_se_deja
	install -m 600 "$CUENTAS/$1.json" "$AUTH"
	echo "$1" > "$ACTIVA"
	echo "Ahora estás en «$1»."
	avisar_procesos_abiertos
	"$CODEX" login status || true
}

nueva() {
	nombre_valido "$1"
	[[ -f "$CUENTAS/$1.json" ]] && error "ya hay una cuenta «$1»; para pasar a ella: codex-cuenta usar $1"
	sin_codex_en_marcha
	guardar_la_que_se_deja
	rm -f "$ACTIVA"
	"$CODEX" logout || true
	echo "Se abrirá el navegador: entra con la otra cuenta."
	"$CODEX" login
	guardar "$1"
	avisar_procesos_abiertos
	"$CODEX" login status || true
}

lista() {
	local actual f n
	actual="$(activa)"
	shopt -s nullglob
	local hay=0
	for f in "$CUENTAS"/*.json; do
		n="$(basename "$f" .json)"
		if [[ "$n" == "$actual" ]]; then echo "* $n"; else echo "  $n"; fi
		hay=1
	done
	[[ $hay == 1 ]] || echo "No hay cuentas guardadas. Guarda la actual con: codex-cuenta guardar <nombre>"
}

case "${1:-}" in
	guardar) guardar "${2:-}" ;;
	nueva) nueva "${2:-}" ;;
	usar) usar "${2:-}" ;;
	lista) lista ;;
	estado) "$CODEX" login status ;;
	*) sed -n '2,11p' "$0" | sed 's/^# \{0,1\}//'; exit 1 ;;
esac
