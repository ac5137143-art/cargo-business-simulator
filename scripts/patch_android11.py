import pathlib, re

bs = pathlib.Path('scripts/build_apk.sh')
b = bs.read_text()

if 'MAPPIPE' not in b:
    # вырезать старые блоки MAPURL/MAPTRY (до MAPB64)
    i = b.find('echo MAPURL')
    j = b.find('echo MAPB64')
    if i < 0:
        i = b.find('echo MAPTRY')
    new_block = '''echo MAPPIPE
U1=$(sed -n '1p' "$ROOT/android/assets/map_url.txt" 2>/dev/null | tr -d '\\r' || true)
U2=$(sed -n '2p' "$ROOT/android/assets/map_url.txt" 2>/dev/null | tr -d '\\r' || true)
echo "MAPPIPE u1=${U1:0:50} u2=${U2:0:50}"
for spec in "$U1|map.cbt|240" "$U2|map_heights.i8|90"; do
  U="${spec%%|*}"; rest="${spec#*|}"; NAME="${rest%%|*}"; TO="${rest##*|}"
  if [ -z "$U" ]; then echo "MAPPIPE $NAME no-url"; continue; fi
  PAGE=$(curl -sL --max-time 45 -A 'Mozilla/5.0' "$U" || true)
  DL=$(printf '%s' "$PAGE" | grep -oE 'https://tmpfiles([.]org)/dl/[^"]+' | head -1 || true)
  echo "MAPPIPE $NAME dl=${DL:0:55}"
  if [ -n "$DL" ]; then
    curl -sL --max-time "$TO" -A 'Mozilla/5.0' -e 'https://tmpfiles.org/' -o /tmp/mm.bin "$DL" || true
    if gzip -t /tmp/mm.bin 2>/dev/null; then
      gzip -dc /tmp/mm.bin > "$OUT/stage/assets/$NAME"
      echo "MAPPIPE $NAME OK size=$(wc -c <"$OUT/stage/assets/$NAME")"
    else
      echo "MAPPIPE $NAME bad-gzip size=$(wc -c </tmp/mm.bin)"
    fi
  fi
done
'''
    if i >= 0 and j > i:
        b = b[:i] + new_block + b[j:]
    else:
        b = b.replace('echo MAPB64', new_block + 'echo MAPB64', 1)
    # фолбэк-части только если карта не скачалась
    catline = 'cat "$ROOT"/android/assets/map.b64.part* | base64 -d | gzip -dc > "$OUT/stage/assets/map.cbt"'
    if catline in b and 'if [ ! -f "$OUT/stage/assets/map.cbt" ]; then' not in b:
        b = b.replace(catline, 'if [ ! -f "$OUT/stage/assets/map.cbt" ]; then ' + catline + '; fi', 1)
    hline = 'base64 -d "$ROOT/android/assets/map_h.b64" | gzip -dc > "$OUT/stage/assets/map_heights.i8"'
    if hline in b and 'if [ ! -f "$OUT/stage/assets/map_heights.i8" ]; then' not in b:
        b = b.replace(hline, 'if [ ! -f "$OUT/stage/assets/map_heights.i8" ]; then ' + hline + '; fi', 1)
    bs.write_text(b)
    print('patch11 ok')
else:
    print('patch11 already applied')
