## The courier: a bicycle, a yellow satchel and a bell. Carries your reply to someone's door.
extends Node3D

const Kit := preload("res://world/kit.gd")
const Folk := preload("res://actors/folk.gd")

signal delivered

var riding := false
var speed := 6.2
var _path: PackedVector3Array = []
var _leg := 0
var _wheels: Array[Node3D] = []
var _rider: Node3D
var _parcel: Node3D
var _dust: CPUParticles3D
var _t := 0.0
var home := Vector3.ZERO
var _returning := false

func build() -> void:
	Kit.blob_shadow(self, 0.45)
	for z in [-0.36, 0.36]:
		var wheel := Kit.node(self, Vector3(0, 0.23, z))
		Kit.add(wheel, Kit.torus(0.17, 0.23), Kit.INK, Vector3.ZERO, Vector3(0, 0, 90))
		for i in 3:
			Kit.add(wheel, Kit.rbox(Vector3(0.015, 0.36, 0.015), 0.004), Kit.STONE, Vector3.ZERO, Vector3(i * 60, 0, 0))
		_wheels.append(wheel)
	var frame := Kit.CORAL
	Kit.add(self, Kit.cylinder(0.025, 0.025, 0.72), frame, Vector3(0, 0.34, 0), Vector3(90, 0, 0))
	Kit.add(self, Kit.cylinder(0.025, 0.025, 0.42), frame, Vector3(0, 0.4, 0.3), Vector3(-18, 0, 0))
	Kit.add(self, Kit.cylinder(0.025, 0.025, 0.34), frame, Vector3(0, 0.4, -0.16), Vector3(16, 0, 0))
	Kit.add(self, Kit.cylinder(0.02, 0.02, 0.34), Kit.INK, Vector3(0, 0.62, 0.25), Vector3(0, 0, 90))
	Kit.add(self, Kit.rbox(Vector3(0.12, 0.05, 0.2), 0.02), Kit.INK, Vector3(0, 0.57, -0.2))
	_rider = Folk.new()
	add_child(_rider)
	_rider.build(5, Kit.EMERALD, 4)
	_rider.position = Vector3(0, 0.33, -0.12)
	_rider.scale = Vector3.ONE * 0.82
	_parcel = Kit.node(self, Vector3(0, 0.6, -0.48))
	Kit.add(_parcel, Kit.rbox(Vector3(0.36, 0.3, 0.26), 0.06), Kit.MARIGOLD)
	Kit.add(_parcel, Kit.rbox(Vector3(0.38, 0.05, 0.28), 0.02), Color.WHITE)
	_dust = CPUParticles3D.new()
	_dust.mesh = Kit.sphere(0.09, 8)
	_dust.material_override = Kit.mat(Color(1.0, 0.95, 0.82, 0.6))
	_dust.amount = 18
	_dust.lifetime = 0.7
	_dust.local_coords = false
	_dust.direction = Vector3(0, 1, -0.4)
	_dust.spread = 35.0
	_dust.initial_velocity_min = 0.3
	_dust.initial_velocity_max = 0.8
	_dust.gravity = Vector3.ZERO
	var fade := Curve.new()
	fade.add_point(Vector2(0, 1))
	fade.add_point(Vector2(1, 0))
	_dust.scale_amount_curve = fade
	_dust.position = Vector3(0, 0.08, -0.5)
	_dust.emitting = false
	_dust.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(_dust)

## Street-following route from the post office to a doorstep.
func deliver_to(door: Vector3) -> void:
	_returning = false
	_parcel.visible = true
	_path = PackedVector3Array([
		Vector3(home.x, 0, 8.6), Vector3(0, 0, 8.6), Vector3(0, 0, _street_for(door.z)),
		Vector3(door.x, 0, _street_for(door.z)), Vector3(door.x, 0, door.z + 0.25),
	])
	position = home
	_leg = 0
	riding = true
	_dust.emitting = true

func _street_for(z: float) -> float:
	var best := 8.6
	for street in [-5.6, 0.0, 5.6, 8.6]:
		if street >= z and street - z < best - z:
			best = street
	return best

func go_home() -> void:
	if _path.is_empty():
		return
	var back := _path.duplicate()
	back.reverse()
	back.append(home)
	_path = back
	_leg = 0
	_returning = true
	_parcel.visible = false
	riding = true
	_dust.emitting = true

func _process(delta: float) -> void:
	_t += delta
	if not riding:
		return
	var goal := _path[_leg]
	var to := goal - position
	to.y = 0
	var step := speed * delta
	if to.length() <= step:
		position = goal
		_leg += 1
		if _leg >= _path.size():
			riding = false
			_dust.emitting = false
			rotation.z = 0.0
			if not _returning:
				delivered.emit()
			else:
				rotation.y = 0.0
			return
		return
	var dir := to.normalized()
	position += dir * step
	var yaw := atan2(dir.x, dir.z)
	var turn := wrapf(yaw - rotation.y, -PI, PI)
	rotation.y = lerp_angle(rotation.y, yaw, minf(1.0, delta * 12.0))
	rotation.z = lerpf(rotation.z, clampf(-turn * 0.35, -0.3, 0.3), delta * 8.0)
	position.y = absf(sin(_t * 16.0)) * 0.035
	for w in _wheels:
		w.rotation.x += step / 0.23
