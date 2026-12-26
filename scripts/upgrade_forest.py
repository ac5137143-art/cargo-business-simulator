import sys, zipfile
from pathlib import Path
from upgrade_java import sub, J, R

# own tree models, one kind per region; does nothing until forest_assets.zip is in the repo root
pack = Path(__file__).resolve().parent.parent / 'forest_assets.zip'
if pack.exists():
    zipfile.ZipFile(pack).extractall(sys.argv[1])
    sub(R, 'am.open("tree.cbt")', 'am.open("tree" + species + ".cbt")')
    sub(R, 'am.open("tree_atlas.png")', 'am.open("tree" + species + "_atlas.png")')
    p = J / R
    p.write_text(p.read_text().replace('loadTreeAssets();', 'species = ""; loadTreeAssets();'))
    sub(R, 'private void streamTo(float x, float z) {', 'private String species = "";\n\n    private void streamTo(float x, float z) {')
    sub(R, 'Native.vegInfo(vegBuf);\n        refreshScenery();', '''Native.vegInfo(vegBuf);
        float cx = tox + 500f, cz = toz + 500f;
        String next = cx > 1500f ? "_palm" : cx < -1500f ? "_birch" : cz < -1500f ? "_pine" : "";
        if (!next.equals(species)) { species = next; loadTreeAssets(); }
        refreshScenery();''')
