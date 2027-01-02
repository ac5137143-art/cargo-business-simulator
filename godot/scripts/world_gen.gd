extends Node3D
## Процедурный мир: рельеф 1000×1000 м, дорожная сеть из 12 узлов, горы/озёра/реки,
## дорожные ленты, вода, лес (MultiMesh) и площадки-города у узлов.

const TILE := 1000.0
const RES := 201
const WATER_Y := -1.1
const ROAD_W := 8.0
const ROAD_SEG := 48

const NODES: Array[Vector2] = [
	Vector2(0, 0), Vector2(0, 90), Vector2(1600, 0), Vector2(0, -2400), Vector2(-3200, 0),
	Vector2(2400, 1600), Vector2(-1600, -2400), Vector2(4000, -800), Vector2(-2400, 3200),
	Vector2(800, 4800), Vector2(-4800, -1600), Vector2(6400, 2400), Vector2(0, 8000)
]
const EDGES: Array = [
	[0,1],[0,2],[0,3],[0,4],[1,5],[3,6],[2,7],[1,8],[5,9],[4,10],[5,11],[9,12],[6,10],[7,11],[4,8],[3,7],[2,5]
]

var noise_a: FastNoiseLite
var noise_b: FastNoiseLite
var noise_c: FastNoiseLite
var heights: PackedFloat32Array
var mesh_instance: MeshInstance3D
var body: StaticBody3D
var roads: MeshInstance3D
var water: MeshInstance3D
var trees: MultiMeshInstance3D
var origin := Vector2.ZERO
var cell := TILE / float(RES - 1)

func _ready() -> void:
	_setup_noise()
	build(origin)

func _setup_noise() -> void:
	noise_a = FastNoiseLite.new()
	noise_a.noise_type = FastNoiseLite.TYPE_SIMPLEX
	noise_a.fractal_type = FastNoiseLite.FRACTAL_FBM
	noise_a.fractal_octaves = 4
	noise_a.fractal_gain = 0.5
	noise_a.frequency = 1.0
	noise_b = noise_a.duplicate()
	noise_c = noise_a.duplicate()

func _fbm(n: FastNoiseLite, x: float, z: float, s: float, o: float) -> float:
	return clampf(n.get_noise_2d(x / s + o, z / s + o * 1.7) * 0.5 + 0.5, 0.0, 1.0)

func _smoothstep(a: float, b: float, x: float) -> float:
	var t := clampf((x - a) / (b - a), 0.0, 1.0)
	return t * t * (3.0 - 2.0 * t)

func _chord(e: int) -> Array:
	var a: Vector2 = NODES[EDGES[e][0]]
	var b: Vector2 = NODES[EDGES[e][1]]
	var d := b - a
	var l := d.length()
	return [a, d / maxf(l, 0.001), l]

func _bend(e: int, t: float) -> float:
	var c := _chord(e)
	var a: Vector2 = c[0]
	var u: Vector2 = c[1]
	var l: float = c[2]
	var p := a + u * l * t
	var far := _smoothstep(450.0, 1100.0, p.length())
	var s := sin(PI * t)
	return far * s * l * (0.1 * sin(float(e) * 2.7) + 0.035 * sin(t * l / 170.0 + float(e)))

func _edge_dist(e: int, x: float, z: float) -> Vector2:
	var c := _chord(e)
	var a: Vector2 = c[0]
	var u: Vector2 = c[1]
	var l: float = c[2]
	var p := Vector2(x, z) - a
	var along := p.dot(u)
	var t := clampf(along / l, 0.0, 1.0)
	var off := _bend(e, t)
	var slope := (_bend(e, t + 0.005) - off) / (0.005 * l)
	var side := absf(p.x * -u.y + p.y * u.x - off) / sqrt(1.0 + slope * slope)
	return Vector2(side, along - t * l)

func road_dist(x: float, z: float) -> float:
	var best := 1.0e9
	for e in EDGES.size():
		var d := _edge_dist(e, x, z)
		if d.x < best:
			best = d.x
	return best

## Точка на оси дороги e в параметре t (0..1)
func road_point(e: int, t: float) -> Vector2:
	var c := _chord(e)
	var a: Vector2 = c[0]
	var u: Vector2 = c[1]
	var l: float = c[2]
	var off := _bend(e, t)
	return a + u * l * t + Vector2(-u.y, u.x) * off

func height_at(x: float, z: float) -> float:
	var r := sqrt(x * x + z * z)
	var d := road_dist(x, z)
	var na := _fbm(noise_a, x, z, 820.0, 3.0)
	var nb := _fbm(noise_b, x, z, 230.0, 11.0)
	var nc := _fbm(noise_c, x, z, 58.0, 8.0)
	var town := 1.0e9
	for p in NODES:
		town = minf(town, Vector2(x, z).distance_to(p))
	var far := _smoothstep(300.0, 1200.0, r)
	var mask := _smoothstep(0.48, 0.64, _fbm(noise_a, x, z, 1500.0, 21.0)) * far
	var ridge := 1.0 - absf(2.0 * _fbm(noise_b, x, z, 460.0, 5.0) - 1.0)
	var h := 9.0 + (na - 0.45) * 20.0 + (nb - 0.5) * 7.5 + (nc - 0.5) * 1.5
	h += mask * pow(ridge, 1.8) * (70.0 + 60.0 * _fbm(noise_c, x, z, 170.0, 2.0))
	var lake := _smoothstep(0.40, 0.36, _fbm(noise_a, x, z, 700.0, 40.0)) * _smoothstep(560.0, 900.0, r)
	h = h * (1.0 - lake) - 5.0 * lake
	var river := _smoothstep(0.0045, 0.0015, absf(_fbm(noise_b, x, z, 1150.0, 61.0) - 0.5)) * _smoothstep(460.0, 780.0, r)
	h = h * (1.0 - river) - 4.0 * river
	var road_h := 6.0 + (_fbm(noise_c, x, z, 560.0, 13.0) - 0.45) * 10.0
	var k := _smoothstep(7.0, 44.0, d)
	var base := road_h * (1.0 - k) + h * k
	return base * _smoothstep(40.0, 140.0, town)

func forest_density(x: float, z: float) -> float:
	if road_dist(x, z) < 12.0:
		return 0.0
	var h := height_at(x, z)
	if h < 1.5 or h > 70.0:
		return 0.0
	var t := _fbm(noise_b, x, z, 900.0, 17.0)
	return clampf((t - 0.35) * 2.2, 0.0, 1.0)

func build(center: Vector2) -> void:
	origin = center - Vector2(TILE, TILE) * 0.5
	heights = PackedFloat32Array()
	heights.resize(RES * RES)
	for iz in RES:
		for ix in RES:
			var x := origin.x + float(ix) * cell
			var z := origin.y + float(iz) * cell
			heights[ix * RES + iz] = height_at(x, z)
	_build_mesh()
	_build_collision()
	_build_roads()
	_build_water()
	_build_trees()

func _build_mesh() -> void:
	if mesh_instance:
		mesh_instance.queue_free()
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	for iz in RES - 1:
		for ix in RES - 1:
			var x0 := origin.x + float(ix) * cell
			var z0 := origin.y + float(iz) * cell
			var h00 := heights[ix * RES + iz]
			var h10 := heights[(ix + 1) * RES + iz]
			var h01 := heights[ix * RES + iz + 1]
			var h11 := heights[(ix + 1) * RES + iz + 1]
			var a := Vector3(x0, h00, z0)
			var b := Vector3(x0 + cell, h10, z0)
			var c := Vector3(x0, h01, z0 + cell)
			var d := Vector3(x0 + cell, h11, z0 + cell)
			# обход против часовой: нормаль вверх (иначе свет падает снизу и мир чёрный)
			for tri in [[a, c, b], [b, c, d]]:
				var n: Vector3 = (tri[1] - tri[0]).cross(tri[2] - tri[0]).normalized()
				for v in tri:
					st.set_color(_color_for(v, n.y))
					st.set_uv(Vector2(v.x, v.z) / 4.0)
					st.set_normal(n)
					st.add_vertex(v)
	mesh_instance = MeshInstance3D.new()
	mesh_instance.mesh = st.commit()
	mesh_instance.material_override = _ground_material()
	add_child(mesh_instance)


## Загрузка текстуры земли: через импорт, а если проект ещё не импортирован — напрямую из файла.
static func _load_ground_tex(name: String) -> Texture2D:
	var p := "res://assets/textures/ground/" + name
	if ResourceLoader.exists(p):
		var t = load(p)
		if t:
			return t
	var abs_path := ProjectSettings.globalize_path(p)
	if FileAccess.file_exists(abs_path):
		var img := Image.new()
		if img.load(abs_path) == OK:
			img.generate_mipmaps()
			return ImageTexture.create_from_image(img)
	return null

## Материал террейна: PBR-текстуры (alb/nrm из старого world_pack) + сплаттинг по высоте/склону.
static func _ground_material() -> ShaderMaterial:
	var sm := ShaderMaterial.new()
	if not ResourceLoader.exists("res://scripts/terrain.gdshader"):
		return null
	sm.shader = load("res://scripts/terrain.gdshader")
	var tex := _load_ground_tex
	sm.set_shader_parameter("alb_grass", tex.call("alb0.jpg"))
	sm.set_shader_parameter("alb_dirt", tex.call("alb1.jpg"))
	sm.set_shader_parameter("alb_sand", tex.call("alb2.jpg"))
	sm.set_shader_parameter("alb_rock", tex.call("alb3.jpg"))
	sm.set_shader_parameter("alb_snow", tex.call("alb4.jpg"))
	sm.set_shader_parameter("nrm_grass", tex.call("nrm0.jpg"))
	sm.set_shader_parameter("nrm_rock", tex.call("nrm3.jpg"))
	sm.set_shader_parameter("nrm_sand", tex.call("nrm2.jpg"))
	sm.set_shader_parameter("tile", 5.0)
	sm.set_shader_parameter("snow_line", 76.0)
	sm.set_shader_parameter("rock_slope", 0.32)
	return sm

## Процедурная текстура земли (трава/почва), бесшовная, 512×512, контрастная.
static func _ground_texture() -> ImageTexture:
	var sz := 512
	var img := Image.create(sz, sz, false, Image.FORMAT_RGB8)
	var n_big := FastNoiseLite.new()
	n_big.noise_type = FastNoiseLite.TYPE_SIMPLEX
	n_big.fractal_type = FastNoiseLite.FRACTAL_FBM
	n_big.fractal_octaves = 3
	n_big.frequency = 0.012
	n_big.seed = 1337
	var n_mid := FastNoiseLite.new()
	n_mid.noise_type = FastNoiseLite.TYPE_SIMPLEX
	n_mid.frequency = 0.05
	n_mid.seed = 77
	var n_fine := FastNoiseLite.new()
	n_fine.noise_type = FastNoiseLite.TYPE_SIMPLEX
	n_fine.frequency = 0.22
	n_fine.seed = 4242
	for y in sz:
		for x in sz:
			# крупные пятна травы/почвы + средние + мелкая «травинка»
			var big := n_big.get_noise_2d(float(x), float(y)) * 0.5 + 0.5
			var mid := n_mid.get_noise_2d(float(x), float(y)) * 0.5 + 0.5
			var fine := n_fine.get_noise_2d(float(x), float(y)) * 0.5 + 0.5
			# база: светлая трава → тёмная трава → земля
			var c := 0.55 + (big - 0.5) * 0.75 + (mid - 0.5) * 0.45 + (fine - 0.5) * 0.55
			if big < 0.42:
				# проплешины земли
				var dirt := clampf((0.42 - big) / 0.12, 0.0, 1.0)
				c = lerpf(c, 0.72 + (fine - 0.5) * 0.5, dirt)
				img.set_pixel(x, y, Color(clampf(c * 0.95, 0.0, 1.0), clampf(c * 0.78, 0.0, 1.0), clampf(c * 0.55, 0.0, 1.0)))
			else:
				c = clampf(c, 0.0, 1.0)
				img.set_pixel(x, y, Color(clampf(c * 0.80, 0.0, 1.0), clampf(c * 1.0, 0.0, 1.0), clampf(c * 0.62, 0.0, 1.0)))
	img.generate_mipmaps()
	return ImageTexture.create_from_image(img)

func _color_for(v: Vector3, up: float) -> Color:
	var h := v.y
	if h < WATER_Y:
		return Color(0.12, 0.17, 0.20)
	# биомы по расстоянию от центра: зелёный → сухой → снежный
	var r := Vector2(v.x, v.z).length()
	var grass := Color(0.24, 0.40, 0.18).lerp(Color(0.40, 0.48, 0.24), clampf(h / 60.0, 0.0, 1.0))
	if v.x > 1800.0:
		grass = grass.lerp(Color(0.60, 0.52, 0.30), clampf((v.x - 1800.0) / 1200.0, 0.0, 1.0))
	elif v.x < -1800.0:
		grass = grass.lerp(Color(0.48, 0.34, 0.16), clampf((-v.x - 1800.0) / 1200.0, 0.0, 1.0))
	elif v.z < -1800.0:
		grass = grass.lerp(Color(0.62, 0.64, 0.66), clampf((-v.z - 1800.0) / 1200.0, 0.0, 1.0))
	var sand := Color(0.62, 0.56, 0.40)
	if h < 2.2 and h > WATER_Y - 0.2:
		grass = grass.lerp(sand, clampf((2.2 - h) / 2.0, 0.0, 1.0))
	var rock := Color(0.42, 0.40, 0.36)
	if up < 0.72:
		grass = grass.lerp(rock, clampf((0.72 - up) * 3.5, 0.0, 1.0))
	if h > 75.0:
		grass = grass.lerp(Color(0.92, 0.94, 0.97), clampf((h - 75.0) / 25.0, 0.0, 1.0))
	return grass

func _build_collision() -> void:
	if body:
		body.queue_free()
	body = StaticBody3D.new()
	var shape := HeightMapShape3D.new()
	shape.map_width = RES
	shape.map_depth = RES
	shape.map_data = heights
	var cs := CollisionShape3D.new()
	cs.shape = shape
	cs.position = Vector3(origin.x + TILE * 0.5, 0.0, origin.y + TILE * 0.5)
	cs.scale = Vector3(cell, 1.0, cell)
	body.add_child(cs)
	add_child(body)

## Дорожные ленты вдоль всех рёбер (полилиния с боковым смещением)
func _build_roads() -> void:
	if roads:
		roads.queue_free()
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	for e in EDGES.size():
		var left: Array[Vector3] = []
		var right: Array[Vector3] = []
		for i in ROAD_SEG + 1:
			var t := float(i) / float(ROAD_SEG)
			var p := road_point(e, t)
			var p2 := road_point(e, minf(t + 0.01, 1.0))
			var dir := (p2 - p).normalized()
			if dir.length() < 0.01:
				dir = Vector2(0, 1)
			var side := Vector2(-dir.y, dir.x) * (ROAD_W * 0.5)
			var l := p + side
			var r := p - side
			left.append(Vector3(l.x, height_at(l.x, l.y) + 0.12, l.y))
			right.append(Vector3(r.x, height_at(r.x, r.y) + 0.12, r.y))
		for i in ROAD_SEG:
			for tri in [
				[left[i], left[i + 1], right[i]],
				[left[i + 1], right[i + 1], right[i]]
			]:
				var n: Vector3 = (tri[1] - tri[0]).cross(tri[2] - tri[0]).normalized()
				if n.y < 0.0:
					n = -n
					tri = [tri[0], tri[2], tri[1]]
				for v in tri:
					st.set_color(Color(0.17, 0.18, 0.20))
					st.set_normal(n)
					st.add_vertex(v)
	roads = MeshInstance3D.new()
	roads.mesh = st.commit()
	var mat := StandardMaterial3D.new()
	mat.vertex_color_use_as_albedo = true
	mat.roughness = 0.85
	roads.material_override = mat
	add_child(roads)

func _build_water() -> void:
	if water:
		water.queue_free()
	water = MeshInstance3D.new()
	var pm := PlaneMesh.new()
	pm.size = Vector2(TILE, TILE)
	water.mesh = pm
	water.position = Vector3(origin.x + TILE * 0.5, WATER_Y, origin.y + TILE * 0.5)
	var mat := StandardMaterial3D.new()
	mat.albedo_color = Color(0.10, 0.28, 0.42, 0.72)
	mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	mat.roughness = 0.08
	mat.metallic = 0.35
	water.material_override = mat
	add_child(water)

func _tree_mesh() -> ArrayMesh:
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	# ствол
	var trunk_h := 2.2
	for i in 6:
		var a0 := TAU * float(i) / 6.0
		var a1 := TAU * float(i + 1) / 6.0
		var r0 := Vector3(cos(a0), 0, sin(a0)) * 0.18
		var r1 := Vector3(cos(a1), 0, sin(a1)) * 0.18
		for tri in [
			[r0, Vector3(0, trunk_h, 0), r1],
			[r0 + Vector3(0, trunk_h, 0), r1 + Vector3(0, trunk_h, 0), Vector3(0, trunk_h, 0)]
		]:
			for v in tri:
				st.set_color(Color(0.30, 0.21, 0.12))
				st.set_normal((v - Vector3(0, trunk_h * 0.5, 0)).normalized())
				st.add_vertex(v)
	# крона — три конуса
	for ring in 3:
		var y0 := trunk_h * 0.55 + float(ring) * 1.5
		var y1 := y0 + 2.4
		var rad := 1.7 - float(ring) * 0.45
		for i in 7:
			var a0 := TAU * float(i) / 7.0 + float(ring)
			var a1 := TAU * float(i + 1) / 7.0 + float(ring)
			var p0 := Vector3(cos(a0) * rad, y0, sin(a0) * rad)
			var p1 := Vector3(cos(a1) * rad, y0, sin(a1) * rad)
			var apex := Vector3(0, y1, 0)
			var col := Color(0.13, 0.30, 0.14).lerp(Color(0.20, 0.42, 0.18), float(ring) / 2.0)
			for v in [p0, apex, p1]:
				st.set_color(col)
				st.set_normal((v - Vector3(0, y0, 0)).normalized())
				st.add_vertex(v)
	return st.commit()

func _build_trees() -> void:
	if trees:
		trees.queue_free()
	var mm := MultiMesh.new()
	mm.transform_format = MultiMesh.TRANSFORM_3D
	mm.mesh = _tree_mesh()
	mm.instance_count = 1
	var rng := RandomNumberGenerator.new()
	rng.seed = 12345
	var list: Array[Transform3D] = []
	var step := 9.0
	var n := int(TILE / step)
	for iz in n:
		for ix in n:
			var x := origin.x + float(ix) * step + rng.randf() * step
			var z := origin.y + float(iz) * step + rng.randf() * step
			if rng.randf() > forest_density(x, z):
				continue
			var y := height_at(x, z)
			var s := 0.8 + rng.randf() * 0.9
			var t := Transform3D(Basis().scaled(Vector3(s, s, s)).rotated(Vector3.UP, rng.randf() * TAU), Vector3(x, y, z))
			list.append(t)
			if list.size() >= 4000:
				break
		if list.size() >= 4000:
			break
	mm.instance_count = list.size()
	for i in list.size():
		mm.set_instance_transform(i, list[i])
	trees = MultiMeshInstance3D.new()
	trees.multimesh = mm
	# без материала Godot рисует меш белым: включаем вершинные цвета
	var tree_mat := StandardMaterial3D.new()
	tree_mat.vertex_color_use_as_albedo = true
	tree_mat.roughness = 0.9
	trees.material_override = tree_mat
	trees.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_ON
	trees.visibility_range_end = 600.0
	add_child(trees)

func delivery_point(i: int) -> Vector3:
	var p: Vector2 = NODES[i % NODES.size()]
	return Vector3(p.x, height_at(p.x, p.y), p.y)

func node_count() -> int:
	return NODES.size()
