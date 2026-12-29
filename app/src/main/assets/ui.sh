#!/bin/sh
# Apariencia de la pantalla principal. Uso: sh ui ayuda
D=$(dirname "$0")
case "$1" in
  color) case "$2" in fondo|tarjeta|boton|texto) ;; *) echo "Usa: fondo, tarjeta, boton o texto"; exit 1;; esac
    printf '%s' "$3" | grep -Eq '^#[0-9a-fA-F]{6}$' || { echo "Color no valido (ej. #ff0000)"; exit 1; }
    echo "$3" > "$D/$2";;
  columnas) case "$2" in [1-6]) echo "$2" > "$D/columnas";; *) echo "De 1 a 6"; exit 1;; esac;;
  forma) case "$2" in redondeado|cuadrado|circulo) echo "$2" > "$D/forma";; *) echo "redondeado, cuadrado o circulo"; exit 1;; esac;;
  tamano) case "$2" in [4-8][0-9]|90) echo "$2" > "$D/tamano";; *) echo "De 40 a 90"; exit 1;; esac;;
  reset) rm -f "$D/fondo" "$D/tarjeta" "$D/boton" "$D/texto" "$D/columnas" "$D/forma" "$D/tamano";;
  *) echo "ui color fondo|tarjeta|boton|texto #RRGGBB"
     echo "ui columnas 1-6 | forma redondeado|cuadrado|circulo | tamano 40-90 | reset"; exit 0;;
esac && echo "Listo. Vuelve a la app."
