## A townsperson: a round little character with a face, a hairstyle and a handful of moods.
## The same seed always makes the same person, so someone looks the same every visit.
extends Node3D

const Kit := preload("res://world/kit.gd")

enum Mood { IDLE, WAVE, SLEEP, JOY, WALK }

const SKINS := ["8a5a3b", "a56d45", "6f4530", "b98054", "7b4d33", "c99467"]
const OUTFITS := ["e85d45", "2f7fc1", "8a5bd1", "e08a00", "d2457f", "2e8b63", "4355b9", "c2410c"]

var mood: Mood = Mood.IDLE
var walk_speed := 3.4
var color := Color.WHITE
var _target := Vector3.INF
var _t := 0.0
var _body: Node3D
var _head: Node3D
var _arm_l: Node3D
var _arm_r: Node3D
var _foot_l: MeshInstance3D
var _foot_r: MeshInstance3D
var _eyes: Array[MeshInstance3D] = []
var _zzz: Array[Label3D] = []
var _blink := 2.0
var _spin := 0.0
var _joy_left := 0.0
var _air := 0.0
var _rise := 0.0

signal arrived

func build(seed_value: int, outfit := Color(0, 0, 0, 0), style := -1) -> void:
	var rng := RandomNumberGenerator.new()
	rng.seed = seed_value
	_t = rng.randf() * 10.0
	var skin := Color(SKINS[rng.randi() % SKINS.size()])
	color = outfit if outfit.a > 0.0 else Color(OUTFITS[rng.randi() % OUTFITS.size()])
	Kit.blob_shadow(self, 0.3)
	_body = Kit.node(self)
	_foot_l = Kit.add(_body, Kit.sphere(0.09), Kit.INK, Vector3(-0.11, 0.07, 0.03), Vector3.ZERO, Vector3(1, 0.7, 1.35))
	_foot_r = Kit.add(_body, Kit.sphere(0.09), Kit.INK, Vector3(0.11, 0.07, 0.03), Vector3.ZERO, Vector3(1, 0.7, 1.35))
	Kit.add(_body, Kit.cylinder(0.17, 0.27, 0.36), color, Vector3(0, 0.3, 0))
	Kit.add(_body, Kit.sphere(0.17), color, Vector3(0, 0.47, 0), Vector3.ZERO, Vector3(1, 0.75, 1))
	_arm_l = Kit.node(_body, Vector3(-0.19, 0.46, 0))
	_arm_r = Kit.node(_body, Vector3(0.19, 0.46, 0))
	for pair in [[_arm_l, -1.0], [_arm_r, 1.0]]:
		var arm: Node3D = pair[0]
		Kit.add(arm, Kit.capsule(0.055, 0.28), color, Vector3(0.02 * pair[1], -0.11, 0))
		Kit.add(arm, Kit.sphere(0.062), skin, Vector3(0.03 * pair[1], -0.26, 0))
		arm.rotation.z = 0.25 * pair[1]
	_head = Kit.node(_body, Vector3(0, 0.76, 0))
	Kit.add(_head, Kit.sphere(0.265, 20), skin)
	for side in [-1.0, 1.0]:
		var eye := Kit.add(_head, Kit.sphere(0.043), Kit.INK, Vector3(0.09 * side, 0.015, 0.243), Vector3.ZERO, Vector3(1, 1.25, 0.6))
		Kit.add(eye, Kit.sphere(0.014, 6), Color.WHITE, Vector3(0.012, 0.016, 0.036))
		_eyes.append(eye)
		Kit.add(_head, Kit.sphere(0.045), skin.lerp(Color("ff6f7d"), 0.45), Vector3(0.155 * side, -0.065, 0.207), Vector3(0, 35 * side, 0), Vector3(1, 0.6, 0.3))
		Kit.add(_head, Kit.sphere(0.055), skin, Vector3(0.262 * side, -0.01, 0))
	var smile := Kit.add(_head, Kit.torus(0.045, 0.066), Color("4a1f18"), Vector3(0, -0.075, 0.238), Vector3(90, 0, 0), Vector3(1, 0.5, 0.75))
	smile.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	# Hide the top half of the ring behind a skin patch so only the smile shows.
	Kit.add(_head, Kit.sphere(0.07), skin, Vector3(0, -0.033, 0.19), Vector3.ZERO, Vector3(1.15, 0.6, 0.85))
	_hair(rng, style if style >= 0 else rng.randi() % 5)

func _hair(rng: RandomNumberGenerator, style: int) -> void:
	var hair := Color(["1d1410", "2b1b12", "120e0c"][rng.randi() % 3])
	var accent := Color(OUTFITS[rng.randi() % OUTFITS.size()]).lightened(0.15)
	match style:
		0:  # round afro
			Kit.add(_head, Kit.sphere(0.27, 16), hair, Vector3(0, 0.12, -0.07), Vector3.ZERO, Vector3(1.12, 0.98, 1.02))
		1:  # chitenge head wrap with a knot
			Kit.add(_head, Kit.dome(0.285, 0.23), accent, Vector3(0, 0.09, -0.02), Vector3(-12, 0, 0))
			Kit.add(_head, Kit.torus(0.2, 0.3), accent.darkened(0.12), Vector3(0, 0.12, -0.02), Vector3(-12, 0, 0), Vector3(1, 0.6, 1))
			Kit.add(_head, Kit.sphere(0.1), accent, Vector3(0.02, 0.33, -0.03), Vector3(0, 0, 20), Vector3(1.3, 0.8, 1))
		2:  # short crop
			Kit.add(_head, Kit.dome(0.278, 0.25), hair, Vector3(0, 0.055, -0.015), Vector3(-22, 0, 0))
		3:  # two puffs
			Kit.add(_head, Kit.dome(0.276, 0.24), hair, Vector3(0, 0.06, -0.02), Vector3(-20, 0, 0))
			for side in [-1.0, 1.0]:
				Kit.add(_head, Kit.sphere(0.12), hair, Vector3(0.2 * side, 0.24, -0.04))
		_:  # cap
			Kit.add(_head, Kit.dome(0.285, 0.22), accent, Vector3(0, 0.085, 0), Vector3(-8, 0, 0))
			Kit.add(_head, Kit.cylinder(0.17, 0.17, 0.03), accent.darkened(0.1), Vector3(0, 0.12, 0.23), Vector3(8, 0, 0), Vector3(1, 1, 0.8))

## A little jump. Ignored while already in the air.
func hop() -> bool:
	if _air > 0.0:
		return false
	_rise = 4.6
	_air = 0.001
	return true

func walk_to(point: Vector3) -> void:
	_target = Vector3(point.x, position.y, point.z)
	mood = Mood.WALK

func stop() -> void:
	_target = Vector3.INF
	if mood == Mood.WALK:
		mood = Mood.IDLE

func cheer(seconds := 3.0) -> void:
	_joy_left = seconds
	mood = Mood.JOY

func set_sleeping(on: bool) -> void:
	mood = Mood.SLEEP if on else Mood.IDLE
	if on and _zzz.is_empty():
		for i in 3:
			var z := Label3D.new()
			z.text = "z"
			z.font_size = 64 + i * 16
			z.outline_size = 14
			z.modulate = Color("e9f4ff")
			z.outline_modulate = Color("5a7896")
			z.billboard = BaseMaterial3D.BILLBOARD_ENABLED
			z.pixel_size = 0.0035
			add_child(z)
			_zzz.append(z)
	for z in _zzz:
		z.visible = on

func face(point: Vector3) -> void:
	var d := point - global_position
	if Vector2(d.x, d.z).length() > 0.05:
		rotation.y = atan2(d.x, d.z)

func _process(delta: float) -> void:
	if _body == null:
		return
	_t += delta
	_blink -= delta
	if _blink < -0.12:
		_blink = 1.8 + fmod(_t, 2.6)
	var closed := _blink < 0.0 or mood == Mood.SLEEP
	for e in _eyes:
		e.scale.y = 0.18 if closed else (0.55 if mood == Mood.JOY else 1.25)
	_body.position.y = 0.0
	_body.rotation = Vector3.ZERO
	_head.rotation = Vector3.ZERO
	_arm_l.rotation = Vector3(0, 0, -0.25)
	_arm_r.rotation = Vector3(0, 0, 0.25)
	_foot_l.position.y = 0.07
	_foot_r.position.y = 0.07
	match mood:
		Mood.IDLE:
			_body.scale.y = 1.0 + sin(_t * 2.4) * 0.018
			_head.rotation.y = sin(_t * 0.7) * 0.25
		Mood.WAVE:
			var cycle := fmod(_t, 3.4)
			if cycle < 2.2:
				_arm_r.rotation.z = 2.5 + sin(_t * 11.0) * 0.4
				_body.position.y = absf(sin(_t * 5.5)) * 0.09
			_head.rotation.z = sin(_t * 2.0) * 0.08
		Mood.SLEEP:
			_body.scale.y = 1.0 + sin(_t * 1.3) * 0.035
			_head.rotation = Vector3(0.22, 0, 0.2)
			for i in _zzz.size():
				var f := fmod(_t * 0.35 + i / 3.0, 1.0)
				_zzz[i].position = Vector3(0.28 + f * 0.35 + sin(f * 6.0) * 0.08, 1.0 + f * 0.9, 0.1)
				_zzz[i].transparency = clampf(1.0 - sin(f * PI) * 1.3, 0.0, 1.0)
		Mood.JOY:
			_joy_left -= delta
			_body.position.y = absf(sin(_t * 7.0)) * 0.34
			_arm_l.rotation.z = -2.5 - sin(_t * 9.0) * 0.3
			_arm_r.rotation.z = 2.5 + sin(_t * 9.0) * 0.3
			_spin += delta * 5.0
			_body.rotation.y = sin(_spin) * 0.6
			if _joy_left <= 0.0:
				mood = Mood.IDLE
		Mood.WALK:
			_step(delta)
	if _air > 0.0:
		_rise -= 16.0 * delta
		_air += _rise * delta
		if _air <= 0.0:
			_air = 0.0
		_body.position.y += _air

func _step(delta: float) -> void:
	var to := _target - position
	to.y = 0
	var dist := to.length()
	if dist < 0.06:
		position = _target
		_target = Vector3.INF
		mood = Mood.IDLE
		arrived.emit()
		return
	var dir := to / dist
	position += dir * minf(dist, walk_speed * delta)
	rotation.y = lerp_angle(rotation.y, atan2(dir.x, dir.z), minf(1.0, delta * 14.0))
	var s := sin(_t * 15.0)
	_body.position.y = absf(s) * 0.07
	_body.rotation.z = s * 0.07
	_arm_l.rotation.x = s * 0.7
	_arm_r.rotation.x = -s * 0.7
	_foot_l.position.y = 0.07 + maxf(0.0, s) * 0.09
	_foot_r.position.y = 0.07 + maxf(0.0, -s) * 0.09
