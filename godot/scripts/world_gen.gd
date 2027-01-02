extends Node3D
## Процедурный мир: рельеф 1000×1000 м, дорожная сеть из 12 узлов, горы/озёра/реки.
## Порт core/src/world_map.rs (формула проверена на старом движке).

const TILE := 1000.0
const RES := 201
const WATER_Y := -1.1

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
var origin := Vector2.ZERO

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
	var v := n.get_noise_2d(x / s + o, z / s + o * 1.7)
	return clampf(v * 0.5 + 0.5, 0.0, 1.0)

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

## Возвращает [расстояние до ближайшей дороги, продольная координата]
func road_dist(x: float, z: float) -> float:
	var best := 1.0e9
	for e in EDGES.size():
		var d := _edge_dist(e, x, z)
		if d.x < best:
			best = d.x
	return best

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

func build(center: Vector2) -> void:
	origin = center - Vector2(TILE, TILE) * 0.5
	var cell := TILE / float(RES - 1)
	heights = PackedFloat32Array()
	heights.resize(RES * RES)
	for iz in RES:
		for ix in RES:
			var x := origin.x + float(ix) * cell
			var z := origin.y + float(iz) * cell
			heights[ix * RES + iz] = height_at(x, z)
	_build_mesh(cell)
	_build_collision(cell)

func _build_mesh(cell: float) -> void:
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
			for tri in [[a, b, c], [b, d, c]]:
				var n: Vector3 = (tri[1] - tri[0]).cross(tri[2] - tri[0]).normalized()
				for v in tri:
					st.set_color(_color_for(v.y, n.y))
					st.set_normal(n)
					st.add_vertex(v)
	mesh_instance = MeshInstance3D.new()
	mesh_instance.mesh = st.commit()
	var mat := StandardMaterial3D.new()
	mat.vertex_color_use_as_albedo = true
	mat.roughness = 0.95
	mesh_instance.material_override = mat
	add_child(mesh_instance)

func _color_for(h: float, up: float) -> Color:
	if h < WATER_Y:
		return Color(0.20, 0.27, 0.30)
	var t := clampf(h / 90.0, 0.0, 1.0)
	var grass := Color(0.24, 0.40, 0.18).lerp(Color(0.42, 0.50, 0.26), t)
	if up < 0.78:
		return grass.lerp(Color(0.44, 0.40, 0.34), clampf((0.78 - up) * 4.0, 0.0, 1.0))
	if h > 68.0:
		return grass.lerp(Color(0.90, 0.92, 0.96), clampf((h - 68.0) / 20.0, 0.0, 1.0))
	return grass

func _build_collision(cell: float) -> void:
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

## Точка доставки по индексу (мировые координаты)
func delivery_point(i: int) -> Vector3:
	var p: Vector2 = NODES[i % NODES.size()]
	return Vector3(p.x, height_at(p.x, p.y), p.y)
