import pathlib, re
bs = pathlib.Path('scripts/build_apk.sh')
b = bs.read_text()
if 'MAPURL' not in b and 'MAPTRY' in b:
    m = re.search(r'echo MAPTRY\n(.*?)(?=echo MAPB64)', b, re.S)
    if m:
        block = '''echo MAPURL
echo MAPTRY
URL1=$(sed -n '1p' "$ROOT/android/assets/map_url.txt" 2>/dev/null || true)
URL2=$(sed -n '2p' "$ROOT/android/assets/map_url.txt" 2>/dev/null || true)
for pair in "$URL1:map.cbt:180" "$URL2:map_heights.i8:60"; do
  U="${pair%%:*}"; rest="${pair#*:}"; OUTN="${rest%%:*}"; TO="${rest##*:}"
  [ -z "$U" ] && continue
  DL=$(curl -sL --max-time 40 -A 'Mozilla/5.0' "$U" | grep -oE 'https://tmpfiles.org/dl/[^"]+' | head -1 || true)
  if [ -n "$DL" ]; then
    curl -sL --max-time "$TO" -A 'Mozilla/5.0' -e 'https://tmpfiles.org/' -o /tmp/mm.bin "$DL" || true
    if gzip -t /tmp/mm.bin 2>/dev/null; then gzip -dc /tmp/mm.bin > "$OUT/stage/assets/$OUTN"; echo MAPTRY $OUTN OK; fi
  fi
done
'''
        b = b[:m.start()] + block + b[m.end():]
        bs.write_text(b)
        print('patch7 ok')
