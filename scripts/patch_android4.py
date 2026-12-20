import pathlib, re
bs = pathlib.Path('scripts/build_apk.sh')
b = bs.read_text()
if 'MAPDL' not in b:
    m = re.search(r'if \[ ! -f "\$OUT/stage/assets/map\.cbt" \]; then.*?\nfi\n', b, re.S)
    if m:
        b = b[:m.start()] + b[m.end():]
    anchor = 'ls -l "$OUT/stage/assets/"'
    ins = '''echo "MAPDL start"
rm -f "$OUT/stage/assets/map.cbt" "$OUT/stage/assets/map_heights.f32"
for pair in "wBAQsrNEbGs9/map.cbt.gz:map.cbt" "wuANsKNpbj4G/map_heights.gz:map_heights.f32"; do
  PAGE="${pair%%:*}"; OUTN="${pair##*:}"
  CODE=$(curl -sL -A 'Mozilla/5.0' -o /tmp/mp.html -w '%{http_code}' "https://tmpfiles.org/$PAGE")
  SZ=$(wc -c </tmp/mp.html)
  DL=$(grep -oE 'https://tmpfiles\\.org/dl/[^"]+' /tmp/mp.html | head -1)
  echo "MAPDL $OUTN page http=$CODE size=$SZ dl=${DL:0:60}"
  if [ -n "$DL" ]; then
    C2=$(curl -sL -A 'Mozilla/5.0' -e 'https://tmpfiles.org/' -o /tmp/m.bin -w '%{http_code}' "$DL")
    echo "MAPDL $OUTN file http=$C2 size=$(wc -c </tmp/m.bin)"
    gzip -dc /tmp/m.bin > "$OUT/stage/assets/$OUTN" 2>/dev/null || rm -f "$OUT/stage/assets/$OUTN"
  fi
done
if [ ! -f "$OUT/stage/assets/map.cbt" ]; then echo "MAPDL FAILED"; exit 1; fi
'''
    b = b.replace(anchor, ins + anchor, 1)
    bs.write_text(b)
    print('patch4 build_apk ok')
