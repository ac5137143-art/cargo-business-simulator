import make_models
import make_bike
import upgrade_java
import upgrade_terrain
import upgrade_fix
import upgrade_orders
import upgrade_big
import upgrade_stream
import upgrade_career
import upgrade_forest
import upgrade_extras

# MeshCol takes only the two arrays
upgrade_java.sub('SceneRenderer.java', 'new MeshCol(Arrays.copyOf(b.f, b.fn), b.fn, Arrays.copyOf(b.ix, b.in), b.in);', 'new MeshCol(Arrays.copyOf(b.f, b.fn), Arrays.copyOf(b.ix, b.in));')
import upgrade_world
import upgrade_gen
import upgrade_bike
