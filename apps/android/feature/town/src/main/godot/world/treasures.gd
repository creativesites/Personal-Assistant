## Little golden stars left around town. Walk into one to pick it up. Nothing is timed or lost: they
## are just there to be found, and come back the next time you visit.
extends Node3D

const Kit := preload("res://world/kit.gd")

const SPOTS := [
	Vector3(0, 0, 6.9), Vector3(-4.7, 0, 2.9), Vector3(4.7, 0, 2.6), Vector3(0, 0, -2.4), Vector3(4.6, 0, -2.8),
	Vector3(-4.6, 0, -5.6), Vector3(4.4, 0, -8.6), Vector3(-2.0, 0, -8.6), Vector3(-5.2, 0, 9.3), Vector3(4.9, 0, 5.6),
	Vector3(10.6, 0, 0), Vector3(22, 0, -8.2), Vector3(27.6, 0, 0.2), Vector3(22, 0, 8.2),
	Vector3(-22, 0, -5.6), Vector3(-27.4, 0, 0.2), Vector3(-19, 0, 8.0),
	Vector3(-4.4, 0, -28), Vector3(5.6, 0, -25.8), Vector3(0, 0, -18.4),
]

signal found(count: int, total: int, at: Vector3)

var count := 0
var _stars: Array[Node3D] = []
var _t := 0.0

func build() -> void:
	for spot in SPOTS:
		var star := Kit.node(self, spot + Vector3(0, 0.55, 0))
		for i in 5:
			var arm := Kit.node(star)
			arm.rotation.z = i * TAU / 5.0
			var ray := Kit.add(arm, Kit.cylinder(0.0, 0.085, 0.2, 4), Kit.MARIGOLD, Vector3(0, 0.15, 0))
			ray.material_override = Kit.mat(Color("ffcc33"), 0.8)
		var core := Kit.add(star, Kit.sphere(0.11, 10), Kit.MARIGOLD)
		core.material_override = Kit.mat(Color("ffe27a"), 1.0)
		var halo := Kit.add(star, Kit.cylinder(0.34, 0.34, 0.01, 20), Color(1.0, 0.85, 0.35, 0.3), Vector3(0, -0.52, 0))
		halo.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		_stars.append(star)

func total() -> int:
	return SPOTS.size()

func _process(delta: float) -> void:
	_t += delta
	for i in _stars.size():
		var s := _stars[i]
		if s.visible:
			s.rotation.y = _t * 1.8 + i
			s.position.y = 0.55 + sin(_t * 2.2 + i) * 0.08

## Picks up any star within reach of [at].
func collect(at: Vector3) -> void:
	for s in _stars:
		if s.visible and Vector2(s.position.x - at.x, s.position.z - at.z).length() < 0.6:
			s.visible = false
			count += 1
			found.emit(count, total(), s.position)
