extends RigidBody3D
## Груз: физический ящик + визуал. Может быть закреплён на кузове (attached) или свободен.

@export var kind := "furniture"
@export var dims := Vector3(0.8, 0.8, 1.2)
@export var mass_kg := 110.0
@export var strength := 450.0

var damage := 0.0
var attached := false
var strapped := false
var _attach_parent: Node3D
var _attach_local: Transform3D

const MODELS := {
	"furniture": "res://assets/models/precast-concrete-stack-8945ac.glb",
	"appliance": "res://assets/models/pallet-racking-bay-bf8fc7.glb",
	"glass": "res://assets/models/precast-concrete-stack-8945ac.glb",
}

func _ready() -> void:
	mass = mass_kg
	can_sleep = false
	contact_monitor = true
	max_contacts_reported = 4
	body_entered.connect(_on_body_entered)
	_build_visual()

func _build_visual() -> void:
	var path: String = MODELS.get(kind, MODELS["furniture"])
	if ResourceLoader.exists(path):
		var glb := load(path)
		if glb:
			var m: Node3D = glb.instantiate()
			add_child(m)
			# нормализуем размер модели под габарит ящика
			var aabb := _aabb_of(m)
			if aabb.size.x > 0.01 and aabb.size.y > 0.01:
				var s := Vector3(dims.x / aabb.size.x, dims.y / aabb.size.y, dims.z / aabb.size.z)
				m.scale = s
				m.position = -aabb.get_center() * s
			return
	var mi := MeshInstance3D.new()
	var box := BoxMesh.new()
	box.size = dims
	mi.mesh = box
	var mat := StandardMaterial3D.new()
	mat.albedo_color = Color(0.62, 0.42, 0.22)
	mi.material_override = mat
	add_child(mi)

func _aabb_of(n: Node3D) -> AABB:
	var out := AABB()
	var first := true
	for c in n.get_children():
		if c is MeshInstance3D:
			var a: AABB = c.get_aabb()
			if first:
				out = a
				first = false
			else:
				out = out.merge(a)
		if c is Node3D:
			var sub := _aabb_of(c)
			if sub.size.length() > 0.001:
				out = sub if first else out.merge(sub)
				first = false
	return out

func _on_body_entered(body: Node) -> void:
	# урон при ударе о землю/машину на скорости
	if body == self or attached:
		return
	var v := linear_velocity.length()
	if v > 4.0 and damage < 1.0:
		damage = clampf(damage + (v - 4.0) * 0.02, 0.0, 1.0)

## Закрепить груз в кузове (kinematic, следует за машиной)
func attach_to(parent: Node3D, local: Transform3D) -> void:
	_attach_parent = parent
	_attach_local = local
	attached = true
	freeze = true
	gravity_scale = 0.0
	linear_velocity = Vector3.ZERO
	angular_velocity = Vector3.ZERO
	global_transform = parent.global_transform * local

func detach() -> void:
	attached = false
	freeze = false
	gravity_scale = 1.0
	strapped = false

func _physics_process(_delta: float) -> void:
	if attached and is_instance_valid(_attach_parent):
		global_transform = _attach_parent.global_transform * _attach_local
