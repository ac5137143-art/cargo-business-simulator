import pathlib

sr = pathlib.Path('android/src/com/cbs/game/SceneRenderer.java')
print('HOST freeCam present:', 'freeCam' in sr.read_text())

bs = pathlib.Path('scripts/build_apk.sh')
b = bs.read_text()
if 'PATCHCHECK' not in b:
    b = b.replace('find "$ROOT/android/src" -name \'*.java\' > "$OUT/sources.list"',
                  'grep -c freeCam "$ROOT/android/src/com/cbs/game/SceneRenderer.java" || echo PATCHCHECK no freeCam\nfind "$ROOT/android/src" -name \'*.java\' > "$OUT/sources.list"', 1)
    bs.write_text(b)
    print('patch8 ok')
