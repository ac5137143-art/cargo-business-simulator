extends Node3D
## Главная сцена: мир, машина, груз, погрузка/доставка, камера, HUD.

const WorldGen := preload("res://scripts/world_gen.gd")
const Vehicle := preload("res://scripts/vehicle.gd")
const Cargo := preload("res://scripts/cargo.gd")
const GameState := preload("res://scripts/game_state.gd")
const TouchControls := preload("res://scripts/touch_controls.gd")

var world: Node3D
var truck: RigidBody3D
var cam: Camera3D
var hud: Label
var state: Node
var touch: CanvasLayer
var cargo_nodes: Array = []
var cam_yaw := 0.0
var cam_pitch := 0.28
var cam_dist := 9.0
var first_person := false
var fp_pitch := 0.10
var touch_id := -1
var last_touch := Vector2.ZERO
var dig_mode := 0
var cranes: Array = []

const CARGO_SPECS := [
	["furniture", Vector3(0.8, 0.8, 1.2), 110.0, 450.0],
	["appliance", Vector3(0.75, 0.85, 0.75), 85.0, 600.0],
	["glass", Vector3(1.2, 0.25, 0.8), 45.0, 75.0],
]

func _ready() -> void:
	state = GameState.new()
	add_child(state)
	world = WorldGen.new()
	add_child(world)
	_spawn_sun()
	_spawn_truck()
	_spawn_cargo()
	_spawn_camera()
	_spawn_hud()
	_spawn_touch()
	state.reset_job()
	state.set_message("Погрузи 3 ящика и доставь в зелёную зону")

func _spawn_sun() -> void:
	var sun := DirectionalLight3D.new()
	sun.rotation_degrees = Vector3(-50.0, -35.0, 0.0)
	sun.shadow_enabled = true
	sun.light_energy = 1.15
	sun.directional_shadow_max_distance = 120.0
	add_child(sun)
	var env := WorldEnvironment.new()
	var e := Environment.new()
	e.background_mode = Environment.BG_SKY
	var sky := Sky.new()
	var skym := ProceduralSkyMaterial.new()
	skym.sky_top_color = Color(0.28, 0.47, 0.78)
	skym.sky_horizon_color = Color(0.72, 0.80, 0.90)
	skym.ground_bottom_color = Color(0.20, 0.22, 0.24)
	skym.ground_horizon_color = Color(0.72, 0.80, 0.90)
	sky.sky_material = skym
	e.sky = sky
	e.tonemap_mode = Environment.TONE_MAPPER_ACES
	e.glow_enabled = true
	e.glow_intensity = 0.4
	e.fog_enabled = true
	e.fog_light_color = Color(0.72, 0.80, 0.90)
	e.fog_density = 0.0006
	env.environment = e
	add_child(env)

func _spawn_truck() -> void:
	truck = Vehicle.new()
	truck.name = "Truck"
	add_child(truck)
	truck.position = Vector3(0.0, world.height_at(0.0, 0.0) + 0.6, 0.0)
	var cs := CollisionShape3D.new()
	var box := BoxShape3D.new()
	box.size = Vector3(1.8, 0.95, 4.3)
	cs.shape = box
	# кузов висит над землёй: колёса (низ = y 0) касаются земли, а коробка — выше
	cs.position = Vector3(0.0, 0.62, 0.0)
	truck.add_child(cs)
	var path := "res://assets/models/pickup-truck-a34bf2.glb"
	if ResourceLoader.exists(path):
		var glb := load(path)
		if glb:
			var m: Node3D = glb.instantiate()
			truck.add_child(m)
			# модель: перёд по +Z, у нас перёд -Z → разворот и масштаб под 4.6 м
			m.rotation_degrees = Vector3(0.0, 180.0, 0.0)
			var aabb := _node_aabb(m)
			if aabb.size.z > 0.01:
				var sc := 4.6 / aabb.size.z
				m.scale = Vector3(sc, sc, sc)
				m.position = Vector3(0.0, 0.0, 0.0)
			truck.bind_model(m)
	else:
		print("model not imported yet: ", path)

func _node_aabb(n: Node3D) -> AABB:
	var out := AABB()
	var first := true
	for c in n.find_children("*", "MeshInstance3D", true, false):
		var mi := c as MeshInstance3D
		var a: AABB = mi.get_aabb()
		out = a if first else out.merge(a)
		first = false
	return out

func _spawn_cargo() -> void:
	for c in cargo_nodes:
		if is_instance_valid(c):
			c.queue_free()
	cargo_nodes.clear()
	var xs := [-7.5, -5.0, -2.5]
	for i in CARGO_SPECS.size():
		var spec = CARGO_SPECS[i]
		var c := Cargo.new()
		c.kind = spec[0]
		c.dims = spec[1]
		c.mass_kg = spec[2]
		c.strength = spec[3]
		add_child(c)
		var x: float = xs[i]
		c.position = Vector3(x, world.height_at(x, -6.0) + spec[1].y * 0.5 + 0.2, -6.0)
		var cs := CollisionShape3D.new()
		var bs := BoxShape3D.new()
		bs.size = spec[1]
		cs.shape = bs
		c.add_child(cs)
		cargo_nodes.append(c)

func _spawn_camera() -> void:
	cam = Camera3D.new()
	cam.fov = 70.0
	cam.far = 1500.0
	add_child(cam)
	cam.current = true

func _spawn_touch() -> void:
	touch = TouchControls.new()
	add_child(touch)
	touch.steer_changed.connect(func(v): pass)
	touch.throttle_changed.connect(func(v): pass)
	touch.brake_changed.connect(func(v): pass)
	touch.view_toggled.connect(func(): first_person = not first_person)
	# подсказка на HUD исчезает при первом касании
	touch.steer_changed.connect(_touch_started)
	touch.throttle_changed.connect(_touch_started)

var touched := false
func _touch_started(_v) -> void:
	touched = true

func _spawn_hud() -> void:
	var layer := CanvasLayer.new()
	add_child(layer)
	hud = Label.new()
	hud.position = Vector2(18, 14)
	hud.add_theme_font_size_override("font_size", 16)
	hud.add_theme_color_override("font_outline_color", Color(0, 0, 0))
	hud.add_theme_constant_override("outline_size", 4)
	layer.add_child(hud)

func _process(delta: float) -> void:
	state.tick(delta)
	_poll_keys()
	_try_delivery()
	_camera(delta)
	_hud()

func _poll_keys() -> void:
	if not truck:
		return
	# клавиатура
	var kb := Input.get_vector("ui_left", "ui_right", "ui_down", "ui_up")
	# тач-управление имеет приоритет, если на него нажимали
	var t_steer: float = touch.steer if touch else 0.0
	var t_thr: float = touch.throttle if touch else 0.0
	var t_brk: float = touch.brake if touch else 0.0
	var steer_in: float = t_steer if absf(t_steer) > 0.01 else kb.x
	var thr_in: float = t_thr if t_thr > 0.01 else -kb.y
	if Input.is_key_pressed(KEY_SPACE):
		t_brk = 1.0
	truck.steer = steer_in
	truck.throttle = thr_in
	truck.brake = t_brk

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
		if k.pressed and not k.echo and k.keycode == KEY_V:
			first_person = not first_person

func _try_delivery() -> void:
	if not truck or state.job_done:
		return
	var d: Vector2 = state.POINTS[state.dest_idx]
	var pos := Vector2(truck.global_position.x, truck.global_position.z)
	if pos.distance_to(d) > state.DELIVERY_RADIUS:
		return
	# груз считается доставленным, если лежит в кузове (рядом с машиной)
	var loaded := 0
	var damage := 0.0
	for c in cargo_nodes:
		if not is_instance_valid(c):
			continue
		var dist: float = c.global_position.distance_to(truck.global_position)
		if dist < 3.2:
			loaded += 1
			damage += c.damage
	if loaded == 0:
		return
	damage /= float(loaded)
	state.complete_delivery(loaded, damage, truck.global_position)
	for c in cargo_nodes:
		if is_instance_valid(c) and c.global_position.distance_to(truck.global_position) < 3.2:
			c.queue_free()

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
		var d: Vector2 = state.POINTS[state.dest_idx]
		var dist: float = Vector2(truck.global_position.x, truck.global_position.z).distance_to(d)
		var msg: String = state.message_text if state.message_timer > 0.0 else ""
		var hint := "" if touched else "\nWASD/стрелки — ехать, V — вид, Space — тормоз; на телефоне: руль слева, педали справа, свайп — камера"
		hud.text = "%.0f км/ч   $%.0f   до зоны: %.0f м   лимит: %.0f с\n%s%s" % [kmh, state.money, dist, maxf(0.0, state.job_limit - state.job_time), msg, hint]
