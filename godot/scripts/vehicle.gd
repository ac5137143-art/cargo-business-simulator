extends RigidBody3D
## Машина: собственный raycast-vehicle (подвеска на каждое колесо, шина с пределом сцепления).
## Работает на Jolt Physics (у Jolt в Godot нет VehicleBody3D).
## Локальные оси: вперёд = -Z (как у glTF-моделей), верх = +Y, право = +X.

@export var engine_force := 5200.0
@export var brake_force := 11000.0
@export var max_speed := 40.0
@export var steer_max := 0.52
@export var steer_speed := 2.6
@export var spring_k := 52000.0
@export var spring_damp := 5600.0
@export var max_travel := 0.30
@export var wheel_radius := 0.36
@export var wheel_grip := 1.0
@export var vehicle_mass := 1500.0
@export var four_wheel_drive := false

var throttle := 0.0      # -1..1
var steer := 0.0         # -1..1
var brake := 0.0         # 0..1
var handbrake := false

var _steer_cur := 0.0
var _wheel_nodes: Array[Node3D] = []
var _model: Node3D
var _steer_nodes: Array[Node3D] = [null, null]
var _spin_nodes: Array[Node3D] = [null, null, null, null]
var _spin_deg: Array[float] = [0.0, 0.0, 0.0, 0.0]
var _wheel_rest: Array[Vector3] = []
var _wheel_spin: Array[float] = [0.0, 0.0, 0.0, 0.0]
var _wheel_contact: Array[bool] = [false, false, false, false]
var _wheel_load: Array[float] = [0.0, 0.0, 0.0, 0.0]
var _wheel_vel: Array[float] = [0.0, 0.0, 0.0, 0.0]
var _ray := PhysicsRayQueryParameters3D.new()

## Центры колёс в системе координат кузова (низ колеса = y 0, как у GLB-модели)
const WHEEL_POS := [
	Vector3(-0.73, 0.343, 1.48), Vector3(0.73, 0.343, 1.48),
	Vector3(-0.765, 0.343, -1.305), Vector3(0.765, 0.343, -1.305)
]

func _ready() -> void:
	mass = vehicle_mass
	center_of_mass_mode = RigidBody3D.CENTER_OF_MASS_MODE_CUSTOM
	center_of_mass = Vector3(0.0, 0.55, 0.05)
	contact_monitor = false
	can_sleep = false
	_ray.exclude = [get_rid()]

## Привязать GLB-модель: её собственные узлы колёс вращаем вместо цилиндров.
func bind_model(root: Node3D) -> void:
	_model = root
	var names := ["steer-fl", "steer-fr", "wheel-fl", "wheel-fr", "wheel-rl", "wheel-rr"]
	var found := {}
	for n in root.find_children("*", "Node3D", true, false):
		found[n.name] = n
	_steer_nodes[0] = found.get("steer-fl")
	_steer_nodes[1] = found.get("steer-fr")
	_spin_nodes[0] = found.get("wheel-fl")
	_spin_nodes[1] = found.get("wheel-fr")
	_spin_nodes[2] = found.get("wheel-rl")
	_spin_nodes[3] = found.get("wheel-rr")
	print("vehicle: model wheels bound: ", _steer_nodes, _spin_nodes)

func _physics_process(delta: float) -> void:
	_drive(delta)
	_update_visuals(delta)

func _drive(delta: float) -> void:
	var fwd := -global_transform.basis.z
	var speed := linear_velocity.dot(fwd)
	var target_steer: float = steer * steer_max / (1.0 + absf(speed) * 0.045)
	_steer_cur = lerp(_steer_cur, target_steer, clampf(8.0 * delta, 0.0, 1.0))
	var space := get_world_3d().direct_space_state
	# вес, приходящийся на одно колесо (для оценки предела сцепления)
	var static_load := mass * 9.81 * 0.25
	for i in WHEEL_POS.size():
		# центр колеса в мире (в локальных осях кузова)
		var origin: Vector3 = global_transform * WHEEL_POS[i]
		_ray.from = origin
		_ray.to = origin + Vector3.DOWN * (wheel_radius + max_travel + 0.15)
		var hit := space.intersect_ray(_ray)
		_wheel_contact[i] = not hit.is_empty()
		if not _wheel_contact[i]:
			_wheel_load[i] = 0.0
			_wheel_vel[i] = 0.0
			continue
		var hit_pos: Vector3 = hit.position
		var normal: Vector3 = hit.normal
		var dist: float = origin.distance_to(hit_pos)
		# сжатие подвески: 0 когда колесо едва касается земли, max_travel — пробой
		var compression: float = clampf(wheel_radius - dist, 0.0, max_travel)
		var vel := linear_velocity + angular_velocity.cross(hit_pos - global_position)
		var v_up := vel.dot(normal)          # скорость сближения с поверхностью
		var spring_f := spring_k * compression - spring_damp * v_up
		# прогрессивный отбойник: за пределами хода жёсткость резко растёт
		if wheel_radius - dist > max_travel:
			spring_f += (wheel_radius - dist - max_travel) * spring_k * 6.0
		var load: float = clampf(spring_f, 0.0, static_load * 5.0)
		_wheel_load[i] = load
		apply_force(normal * load, hit_pos - global_position)
		# === шина ===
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
		var brake_f := 0.0
		if b > 0.01 and absf(v_f) > 0.25:
			brake_f = -signf(v_f) * brake_force * b * (0.6 if front else 1.0)
		var long_f := drive + brake_f
		# предел сцепления: μ * нагрузка на колесо
		var grip_max: float = maxf(load, static_load * 0.35) * wheel_grip
		long_f = clampf(long_f, -grip_max * 1.25, grip_max * 1.25)
		var lat_f := -v_l * (mass * 4.0)
		lat_f = clampf(lat_f, -grip_max * 1.15, grip_max * 1.15)
		apply_force(wheel_fwd * long_f + wheel_side * lat_f, hit_pos - global_position)

func _update_visuals(delta: float) -> void:
	for i in 2:
		var st: Node3D = _steer_nodes[i]
		if st:
			st.rotation.y = _steer_cur
	for i in 4:
		var wn: Node3D = _spin_nodes[i]
		if wn == null:
			continue
		var v: float = _wheel_vel[i]
		_spin_deg[i] = fmod(_spin_deg[i] - v * delta / wheel_radius * 57.29578, 360.0)
		wn.rotation.x = deg_to_rad(_spin_deg[i])
