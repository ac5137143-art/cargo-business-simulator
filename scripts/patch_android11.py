# Карта теперь процедурная (core/src/terrain.rs): убираем старые файлы карты из APK.
from pathlib import Path

p = Path(__file__).with_name('build_apk.sh')
s = p.read_text()
mark = '"$BT/aapt2" link'
s = s.replace(mark, 'rm -f "$OUT"/stage/assets/map*\n' + mark, 1)
p.write_text(s)
