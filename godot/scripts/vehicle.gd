extends RigidBody3D
## Машина: собственный raycast-vehicle (подвеска на каждое колесо, шина с пределом сцепления).
## Работает на Jolt Physics (у Jolt в Godot нет VehicleBody3D).
## Локальные оси: вперёд = -Z (как у glTF-моделей), верх = +Y, право = +X.

@export var engine_force := 5200.0
@export var brake_force := 11000.0
@export var max_speed := 40.0
@export var steer_max := 0.52
@export var steer_speed := 2.6
@export var spring_k := 30000.0
@export var spring_damp := 2200.0
@export var rest_len := 0.45
@export var wheel_radius := 0.36
@export var wheel_grip := 1.0
@export var four_wheel_drive := false

var throttle := 0.0      # -1..1
var steer := 0.0         # -1..1
var brake := 0.0         # 0..1
var handbrake := false

var _steer_cur := 0.0
var _wheel_nodes: Array[Node3D] = []
var _wheel_rest: Array[Vector3] = []
var _wheel_spin: Array[float] = [0.0, 0.0, 0.0, 0.0]
var _wheel_contact: Array[bool] = [false, false, false, false]
var _wheel_load: Array[float] = [0.0, 0.0, 0.0, 0.0]
var _wheel_vel: Array[float] = [0.0, 0.0, 0.0, 0.0]
var _ray := PhysicsRayQueryParameters3D.new()

const WHEEL_POS := [
	Vector3(-0.82, -0.35, -1.45), Vector3(0.82, -0.35, -1.45),
	Vector3(-0.82, -0.35, 1.50), Vector3(0.82, -0.35, 1.50)
]

func _ready() -> void:
	center_of_mass_mode = RigidBody3D.CENTER_OF_MASS_MODE_CUSTOM
	center_of_mass = Vector3(0.0, -0.25, 0.05)
	contact_monitor = false
	can_sleep = false
	_ray.exclude = [get_rid()]
	_make_wheels()

func _make_wheels() -> void:
	for i in WHEEL_POS.size():
		var n := Node3D.new()
		n.name = "Wheel%d" % i
		add_child(n)
		_wheel_nodes.append(n)
		_wheel_rest.append(WHEEL_POS[i])

func _physics_process(delta: float) -> void:
	_drive(delta)
	_update_visuals(delta)

func _drive(delta: float) -> void:
	var fwd := -global_transform.basis.z
	var speed := linear_velocity.dot(fwd)
	# руль: плавно к цели, угол падает со скоростью
	var target_steer: float = steer * steer_max / (1.0 + absf(speed) * 0.045)
	_steer_cur = lerp(_steer_cur, target_steer, clampf(8.0 * delta, 0.0, 1.0))
	var space := get_world_3d().direct_space_state
	for i in WHEEL_POS.size():
		var local: Vector3 = WHEEL_POS[i]
		var origin: Vector3 = global_transform * local
		_ray.from = origin
		_ray.to = origin + Vector3.DOWN * (rest_len + wheel_radius + 0.15)
		var hit := space.intersect_ray(_ray)
		_wheel_contact[i] = not hit.is_empty()
		if not _wheel_contact[i]:
			_wheel_load[i] = 0.0
			_wheel_vel[i] = 0.0
			continue
		var hit_pos: Vector3 = hit.position
		var normal: Vector3 = hit.normal
		var dist: float = origin.distance_to(hit_pos)
		var compression := clampf(rest_len + wheel_radius - dist, 0.0, rest_len)
		var vel := linear_velocity + angular_velocity.cross(hit_pos - global_position)
		var v_up := vel.dot(normal)
		var load := clampf(spring_k * compression - spring_damp * v_up, 0.0, mass * 30.0)
		_wheel_load[i] = load
		apply_force(normal * load, hit_pos - global_position)
		# шина
		var front := i < 2
		var wheel_fwd := fwd.rotated(normal, _steer_cur if front else 0.0).normalized()
		var wheel_side := wheel_fwd.cross(normal).normalized()
		var v_f := vel.dot(wheel_fwd)
		var v_l := vel.dot(wheel_side)
		_wheel_vel[i] = v_f
		var drive_wheel := four_wheel_drive or not front
		var drive := throttle * engine_force if drive_wheel else 0.0
		if absf(speed) > max_speed and signf(drive) == signf(speed):
			drive = 0.0
		var b := brake
		if not front and handbrake:
			b = 1.0
		var brake_f := -signf(v_f) * brake_force * b * (0.6 if front else 1.0)
		if absf(v_f) < 0.3 and b > 0.0:
			brake_f = 0.0
		var long_f := drive + brake_f
		var grip_max := load * wheel_grip
		long_f = clampf(long_f, -grip_max * 1.2, grip_max * 1.2)
		var lat_f := -v_l * 6000.0
		lat_f = clampf(lat_f, -grip_max * 1.1, grip_max * 1.1)
		apply_force(wheel_fwd * long_f + wheel_side * lat_f, hit_pos - global_position)

func _update_visuals(delta: float) -> void:
	for i in _wheel_nodes.size():
		var n := _wheel_nodes[i]
		var p := _wheel_rest[i] + Vector3(0.0, -rest_len + 0.12, 0.0)
		if _wheel_contact[i]:
			p.y = -rest_len + 0.12
		n.position = p
		if i < 2:
			n.rotation = Vector3(0.0, _steer_cur, 0.0)
		_wheel_spin[i] = fmod(_wheel_spin[i] - _wheel_vel[i] * delta / wheel_radius, TAU)
		var w := n.get_node_or_null("Mesh")
		if w:
			w.rotation.x = _wheel_spin[i]
