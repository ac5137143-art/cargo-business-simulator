import pathlib
wp = pathlib.Path('core/src/world.rs')
w = wp.read_text()
if 'half_extents()' not in w:
    w = w.replace('c.compute_aabb().half_extents;', 'c.compute_aabb().half_extents();')
    wp.write_text(w)
    print('patch5b ok')
