## A house is a person. Its roof takes their colour, its height grows with how much you two share,
## its windows light up while they wait on you, and its garden droops when you've both gone quiet.
extends Node3D

const Kit := preload("res://world/kit.gd")

const WALLS := ["f6e7cc", "f8dcc0", "d8ece2", "f6dbe4", "dbe4f7", "f9e6ae"]
const WIDTH := 1.9
const DEPTH := 1.55
const FLOOR := 0.82

var roof_color := Color.WHITE
var top_height := 2.0
var lit := false
var _windows: Array[MeshInstance3D] = []
var _smoke: CPUParticles3D
var _garden: Node3D
var _shell: Node3D
var _t := 0.0

func build(seed_value: int, color: Color, floors: int, roof_style := -1) -> void:
	var rng := RandomNumberGenerator.new()
	rng.seed = seed_value
	roof_color = color
	_t = rng.randf() * 6.0
	_shell = Kit.node(self)
	var wall := Color(WALLS[rng.randi() % WALLS.size()])
	floors = clampi(floors, 1, 3)
	var h := 0.35 + floors * FLOOR
	Kit.add(_shell, Kit.rbox(Vector3(WIDTH + 0.18, 0.16, DEPTH + 0.18), 0.06), Kit.STONE, Vector3(0, 0.08, 0))
	Kit.add(_shell, Kit.rbox(Vector3(WIDTH, h, DEPTH), 0.13), wall, Vector3(0, h * 0.5 + 0.1, 0))
	var front := DEPTH * 0.5
	# Door, step and a little awning in the roof colour.
	Kit.add(_shell, Kit.rbox(Vector3(0.46, 0.68, 0.1), 0.05), color.darkened(0.35), Vector3(-0.42, 0.46, front))
	Kit.add(_shell, Kit.sphere(0.035, 8), Kit.MARIGOLD, Vector3(-0.29, 0.45, front + 0.06))
	Kit.add(_shell, Kit.rbox(Vector3(0.7, 0.1, 0.34), 0.04), Kit.STONE.darkened(0.05), Vector3(-0.42, 0.06, front + 0.2))
	Kit.add(_shell, Kit.rbox(Vector3(0.68, 0.08, 0.34), 0.035), color, Vector3(-0.42, 0.9, front + 0.1), Vector3(22, 0, 0))
	_window(Vector3(0.45, 0.56, front), color)
	for f in range(1, floors):
		var y := 0.6 + f * FLOOR
		_window(Vector3(-0.45, y, front), color)
		_window(Vector3(0.45, y, front), color)
	# Side windows so the house reads from an angle.
	for side in [-1.0, 1.0]:
		Kit.add(_shell, Kit.rbox(Vector3(0.08, 0.42, 0.42), 0.035), Kit.WINDOW, Vector3(WIDTH * 0.5 * side, 0.62, -0.1))
	_roof(roof_style if roof_style >= 0 else rng.randi() % 3, h + 0.1, color, wall)
	_plant_garden(rng, color)

func _window(at: Vector3, color: Color) -> void:
	Kit.add(_shell, Kit.rbox(Vector3(0.52, 0.5, 0.07), 0.04), Color.WHITE, at)
	var pane := Kit.add(_shell, Kit.rbox(Vector3(0.4, 0.38, 0.05), 0.02), Kit.WINDOW, at + Vector3(0, 0, 0.025))
	_windows.append(pane)
	Kit.add(_shell, Kit.rbox(Vector3(0.035, 0.38, 0.03), 0.01), Color.WHITE, at + Vector3(0, 0, 0.055))
	Kit.add(_shell, Kit.rbox(Vector3(0.4, 0.035, 0.03), 0.01), Color.WHITE, at + Vector3(0, 0, 0.055))
	Kit.add(_shell, Kit.rbox(Vector3(0.56, 0.09, 0.14), 0.035), color.darkened(0.1), at + Vector3(0, -0.29, 0.04))
	for i in 3:
		Kit.add(_shell, Kit.sphere(0.05, 8), [Kit.CORAL, Kit.MARIGOLD, Color.WHITE][i], at + Vector3(-0.14 + i * 0.14, -0.22, 0.09))

func _roof(style: int, base: float, color: Color, wall: Color) -> void:
	match style:
		0:  # gable
			var rise := 0.72
			Kit.add(_shell, Kit.gable(WIDTH - 0.08, rise, DEPTH - 0.04), wall, Vector3(0, base + rise * 0.5 - 0.02, 0))
			var slope := atan2(rise, WIDTH * 0.5)
			var length := Vector2(WIDTH * 0.5, rise).length() + 0.24
			for side in [-1.0, 1.0]:
				var mid := Vector3(side * (WIDTH * 0.25 + 0.035), base + rise * 0.5 + 0.055, 0)
				Kit.add(_shell, Kit.rbox(Vector3(length, 0.14, DEPTH + 0.3), 0.06), color, mid, Vector3(0, 0, -rad_to_deg(slope) * side))
			Kit.add(_shell, Kit.cylinder(0.09, 0.09, DEPTH + 0.34), color.darkened(0.15), Vector3(0, base + rise + 0.1, 0), Vector3(90, 0, 0))
			_chimney(Vector3(0.52, base + 0.55, -0.3))
			top_height = base + rise + 0.2
		1:  # hipped, four slopes
			Kit.add(_shell, Kit.rbox(Vector3(WIDTH + 0.22, 0.14, DEPTH + 0.22), 0.06), color.darkened(0.12), Vector3(0, base + 0.03, 0))
			var pyramid := Kit.add(_shell, Kit.cylinder(0.08, 1.0, 0.82, 4), color, Vector3(0, base + 0.47, 0), Vector3(0, 45, 0), Vector3((WIDTH + 0.2) / 1.414, 1, (DEPTH + 0.2) / 1.414))
			pyramid.name = "roof"
			Kit.add(_shell, Kit.sphere(0.1), Kit.MARIGOLD, Vector3(0, base + 0.92, 0))
			_chimney(Vector3(0.55, base + 0.4, -0.2))
			top_height = base + 1.0
		_:  # round dome
			Kit.add(_shell, Kit.rbox(Vector3(WIDTH + 0.14, 0.16, DEPTH + 0.14), 0.07), Color.WHITE, Vector3(0, base + 0.04, 0))
			Kit.add(_shell, Kit.dome(1.0, 0.86), color, Vector3(0, base + 0.1, 0), Vector3.ZERO, Vector3(WIDTH * 0.52, 1, DEPTH * 0.52))
			Kit.add(_shell, Kit.cylinder(0.03, 0.03, 0.34), Kit.WOOD, Vector3(0, base + 1.08, 0))
			Kit.add(_shell, Kit.sphere(0.09), Kit.MARIGOLD, Vector3(0, base + 1.27, 0))
			_chimney(Vector3(0.6, base + 0.45, -0.2))
			top_height = base + 1.3

func _chimney(at: Vector3) -> void:
	Kit.add(_shell, Kit.rbox(Vector3(0.22, 0.5, 0.22), 0.05), Kit.EARTH, at)
	Kit.add(_shell, Kit.rbox(Vector3(0.28, 0.09, 0.28), 0.03), Kit.EARTH.darkened(0.2), at + Vector3(0, 0.28, 0))
	_smoke = CPUParticles3D.new()
	_smoke.mesh = Kit.sphere(0.11, 8)
	_smoke.material_override = Kit.mat(Color(1, 1, 1, 0.55))
	_smoke.amount = 7
	_smoke.lifetime = 2.8
	_smoke.direction = Vector3(0.25, 1, 0)
	_smoke.spread = 8.0
	_smoke.gravity = Vector3(0.05, 0.02, 0)
	_smoke.initial_velocity_min = 0.3
	_smoke.initial_velocity_max = 0.42
	var grow := Curve.new()
	grow.add_point(Vector2(0, 0.35))
	grow.add_point(Vector2(0.6, 1.0))
	grow.add_point(Vector2(1, 0.0))
	_smoke.scale_amount_curve = grow
	_smoke.position = at + Vector3(0, 0.4, 0)
	_smoke.emitting = false
	_smoke.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(_smoke)

func _plant_garden(rng: RandomNumberGenerator, color: Color) -> void:
	_garden = Kit.node(self, Vector3(0.52, 0, DEPTH * 0.5 + 0.34))
	for i in 6:
		var x := -0.42 + i * 0.17 + rng.randf_range(-0.03, 0.03)
		var z := rng.randf_range(-0.08, 0.12)
		var stem := Kit.node(_garden, Vector3(x, 0, z))
		Kit.add(stem, Kit.cylinder(0.014, 0.018, 0.22, 6), Kit.GRASS_DARK.darkened(0.15), Vector3(0, 0.11, 0))
		var petals: Color = [color, Kit.MARIGOLD, Color.WHITE, Kit.CORAL][rng.randi() % 4]
		Kit.add(stem, Kit.sphere(0.065, 8), petals, Vector3(0, 0.25, 0), Vector3.ZERO, Vector3(1, 0.7, 1))
		Kit.add(stem, Kit.sphere(0.028, 6), Kit.MARIGOLD.darkened(0.1), Vector3(0, 0.29, 0.02))
	for i in 3:
		Kit.add(self, Kit.sphere(0.19 - i * 0.03), Kit.GRASS_DARK, Vector3(-WIDTH * 0.5 - 0.1 + i * 0.05, 0.13, DEPTH * 0.5 - 0.35 * i), Vector3.ZERO, Vector3(1, 0.85, 1))

## Lit windows and a smoking chimney: someone's home and waiting for you.
func set_lit(on: bool) -> void:
	lit = on
	for w in _windows:
		w.material_override = Kit.mat(Kit.WINDOW_LIT, 0.9) if on else Kit.mat(Kit.WINDOW, 0.0, 0.25)
	if _smoke:
		_smoke.emitting = on

## 0 = thirsty and drooping, 1 = in full bloom.
func set_bloom(amount: float, animate := false) -> void:
	var target := Vector3(1, 1, 1) * lerpf(0.55, 1.15, clampf(amount, 0.0, 1.0))
	var droop := lerpf(0.7, 0.0, clampf(amount * 2.0, 0.0, 1.0))
	for stem in _garden.get_children():
		if animate:
			var tw := create_tween().set_parallel()
			tw.tween_property(stem, "scale", target, 0.7).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT).set_delay(randf() * 0.4)
			tw.tween_property(stem, "rotation:x", droop, 0.5)
		else:
			stem.scale = target
			stem.rotation.x = droop

## A squashy bounce, for hellos and deliveries.
func bounce() -> void:
	var tw := create_tween()
	tw.tween_property(_shell, "scale", Vector3(1.08, 0.9, 1.08), 0.1)
	tw.tween_property(_shell, "scale", Vector3(0.95, 1.08, 0.95), 0.12)
	tw.tween_property(_shell, "scale", Vector3.ONE, 0.5).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT)

## Where visitors stand.
func doorstep() -> Vector3:
	return global_transform * Vector3(-0.72, 0, DEPTH * 0.5 + 0.95)

## Where the owner of the house stands.
func porch() -> Vector3:
	return global_transform * Vector3(0.28, 0, DEPTH * 0.5 + 0.5)
