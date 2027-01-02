extends Node3D
## Главная сцена: мир, машина, камера, погрузка/доставка, HUD.

const WorldGen := preload("res://scripts/world_gen.gd")
const Vehicle := preload("res://scripts/vehicle.gd")

var world: Node3D
var truck: RigidBody3D
var cam: Camera3D
var hud: Label
var money := 0.0
var cam_yaw := 0.0
var cam_pitch := 0.28
var cam_dist := 9.0
var first_person := false
var fp_pitch := 0.10
var touch_id := -1
var last_touch := Vector2.ZERO

func _ready() -> void:
	world = WorldGen.new()
	add_child(world)
	_spawn_truck()
	_spawn_camera()
	_spawn_hud()
	_spawn_sun()

func _spawn_sun() -> void:
	var sun := DirectionalLight3D.new()
	sun.rotation_degrees = Vector3(-50.0, -35.0, 0.0)
	sun.shadow_enabled = true
	sun.light_energy = 1.15
	add_child(sun)
	var env := WorldEnvironment.new()
	var e := Environment.new()
	e.background_mode = Environment.BG_SKY
	var sky := Sky.new()
	sky.sky_material = ProceduralSkyMaterial.new()
	e.sky = sky
	e.tonemap_mode = Environment.TONE_MAPPER_ACES
	e.glow_enabled = true
	env.environment = e
	add_child(env)

func _spawn_truck() -> void:
	truck = Vehicle.new()
	truck.name = "Truck"
	add_child(truck)
	truck.position = Vector3(0.0, world.height_at(0.0, 0.0) + 1.2, 0.0)
	# коллизия кузова
	var cs := CollisionShape3D.new()
	var box := BoxShape3D.new()
	box.size = Vector3(1.8, 0.9, 4.4)
	cs.shape = box
	cs.position = Vector3(0.0, 0.05, 0.0)
	truck.add_child(cs)
	# модель (GLB импортируется Godot в .import; грузим сцену безопасно)
	var path := "res://assets/models/pickup-truck-a34bf2.glb"
	if ResourceLoader.exists(path):
		var glb := load(path)
		if glb:
			var m: Node3D = glb.instantiate()
			truck.add_child(m)
			m.rotation_degrees = Vector3(0.0, 180.0, 0.0)
	else:
		print("model not imported yet: ", path)
	# колёса-визуал
	for i in truck._wheel_nodes.size():
		var wn: Node3D = truck._wheel_nodes[i]
		var mi := MeshInstance3D.new()
		var cyl := CylinderMesh.new()
		cyl.top_radius = 0.36
		cyl.bottom_radius = 0.36
		cyl.height = 0.25
		mi.mesh = cyl
		mi.name = "Mesh"
		mi.rotation_degrees = Vector3(0.0, 0.0, 90.0)
		wn.add_child(mi)

func _spawn_camera() -> void:
	cam = Camera3D.new()
	cam.fov = 70.0
	cam.far = 1200.0
	add_child(cam)
	cam.current = true

func _spawn_hud() -> void:
	var layer := CanvasLayer.new()
	add_child(layer)
	hud = Label.new()
	hud.position = Vector2(18, 14)
	hud.add_theme_font_size_override("font_size", 16)
	layer.add_child(hud)

func _process(delta: float) -> void:
	_poll_keys()
	_camera(delta)
	_hud()

func _poll_keys() -> void:
	# клавиатура (для отладки на десктопе)
	var kb := Input.get_vector("ui_left", "ui_right", "ui_down", "ui_up")
	if kb != Vector2.ZERO:
		truck.steer = kb.x
		truck.throttle = -kb.y
	else:
		truck.steer = 0.0
		truck.throttle = 0.0

func _unhandled_input(event: InputEvent) -> void:
	if event is InputEventScreenTouch:
		var st := event as InputEventScreenTouch
		if st.pressed:
			touch_id = st.index
			last_touch = st.position
		elif st.index == touch_id:
			touch_id = -1
	elif event is InputEventScreenDrag:
		var sd := event as InputEventScreenDrag
		if sd.index == touch_id:
			var d: Vector2 = sd.position - last_touch
			last_touch = sd.position
			cam_yaw -= d.x * 0.005
			if first_person:
				fp_pitch = clampf(fp_pitch + d.y * 0.004, -1.15, 1.15)
			else:
				cam_pitch = clampf(cam_pitch + d.y * 0.004, 0.05, 1.3)
	elif event is InputEventKey:
		var k := event as InputEventKey
		if k.pressed and not k.echo and k.keycode == KEY_F:
			first_person = not first_person

func _camera(delta: float) -> void:
	if not truck or not cam:
		return
	var tpos := truck.global_position
	var fwd: Vector3 = -truck.global_transform.basis.z
	var flat := Vector3(fwd.x, 0.0, fwd.z)
	var want_head: Vector3 = flat.normalized() if flat.length() > 0.001 else Vector3(0, 0, 1)
	if first_person:
		var yaw := atan2(want_head.x, want_head.z) + cam_yaw
		var pitch := fp_pitch
		var eye := tpos + Vector3(0.0, 1.35, 0.0) + fwd * 0.3
		cam.global_position = eye
		var dir := Vector3(sin(yaw) * cos(pitch), -sin(pitch), cos(yaw) * cos(pitch))
		cam.look_at(eye + dir * 10.0, Vector3.UP)
		return
	var yaw2 := atan2(want_head.x, want_head.z) + cam_yaw
	var level := cos(cam_pitch)
	var want := tpos + Vector3(-sin(yaw2) * level * cam_dist, 2.4 + sin(cam_pitch) * cam_dist, -cos(yaw2) * level * cam_dist)
	want.y = maxf(want.y, world.height_at(want.x, want.z) + 1.2)
	cam.global_position = cam.global_position.lerp(want, clampf(1.0 - exp(-8.0 * delta), 0.0, 1.0))
	cam.look_at(tpos + Vector3(0.0, 1.3, 0.0), Vector3.UP)

func _hud() -> void:
	if hud and truck:
		var kmh := truck.linear_velocity.length() * 3.6
		hud.text = "Скорость: %.0f км/ч   Деньги: $%.0f   [F — вид от первого лица]" % [kmh, money]
