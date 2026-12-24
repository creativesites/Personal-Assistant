## The town's other residents: birds that scatter, butterflies, two chickens, a curious goat, and
## Pip, the sunbird who keeps you company.
extends Node3D

const Kit := preload("res://world/kit.gd")

var goat: Node3D
var pip: Node3D
var birds: Array[Node3D] = []
var chickens: Array[Node3D] = []
var _butterflies: Array[Node3D] = []
var _rng := RandomNumberGenerator.new()
var _t := 0.0
var _goat_target := Vector3.ZERO
var _goat_wait := 2.0
var _goat_hop := 0.0
## Once you've made friends, the goat tags along.
var goat_friend := Vector3.INF

func build() -> void:
	_rng.seed = 23
	for p in [Vector3(1.2, 0, 1.0), Vector3(1.6, 0, 0.5), Vector3(0.9, 0, 1.5), Vector3(-1.3, 0, -1.0), Vector3(0.2, 0, -4.4), Vector3(-0.3, 0, -4.0)]:
		birds.append(_bird(p))
	for i in 5:
		_butterflies.append(_butterfly(Vector3(_rng.randf_range(-5, 5), 0.8, _rng.randf_range(-9, 9)), [Kit.MARIGOLD, Color("ff8fb1"), Color.WHITE, Color("7fd3ff")][i % 4]))
	for p in [Vector3(4.6, 0, 6.6), Vector3(5.2, 0, 7.4)]:
		chickens.append(_chicken(p))
	goat = _goat(Vector3(-4.6, 0, -0.9))
	_goat_target = goat.position
	pip = _sunbird()

func _bird(at: Vector3) -> Node3D:
	var b := Kit.node(self, at)
	Kit.add(b, Kit.sphere(0.11, 10), Color("5f6f86"), Vector3(0, 0.13, 0), Vector3.ZERO, Vector3(1, 0.9, 1.3))
	Kit.add(b, Kit.sphere(0.075, 8), Color("75859c"), Vector3(0, 0.24, 0.09))
	Kit.add(b, Kit.cylinder(0, 0.028, 0.08, 6), Kit.MARIGOLD, Vector3(0, 0.23, 0.18), Vector3(90, 0, 0))
	var wings := []
	for side in [-1.0, 1.0]:
		var wing := Kit.node(b, Vector3(0.08 * side, 0.16, 0))
		Kit.add(wing, Kit.sphere(0.09, 8), Color("4c5a70"), Vector3(0.05 * side, 0, -0.02), Vector3.ZERO, Vector3(1.1, 0.25, 1.2))
		wings.append(wing)
	b.set_meta("home", at)
	b.set_meta("wings", wings)
	b.set_meta("flying", -1.0)
	b.set_meta("phase", _rng.randf() * 10.0)
	b.rotation.y = _rng.randf() * TAU
	return b

## Birds near [at] take off, circle, and come home.
func scare(at: Vector3, radius := 1.2) -> int:
	var count := 0
	for b in birds:
		if b.get_meta("flying") < 0.0 and Vector2(b.position.x - at.x, b.position.z - at.z).length() < radius:
			b.set_meta("flying", 0.0)
			b.set_meta("away", Vector3(_rng.randf_range(-3, 3), _rng.randf_range(3.5, 5.0), _rng.randf_range(-3, 3)))
			count += 1
	return count

func _butterfly(at: Vector3, colour: Color) -> Node3D:
	var b := Kit.node(self, at)
	var wings := []
	for side in [-1.0, 1.0]:
		var wing := Kit.node(b)
		var panel := Kit.add(wing, Kit.sphere(0.09, 8), colour, Vector3(0.08 * side, 0, 0), Vector3.ZERO, Vector3(1, 0.08, 0.85))
		panel.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
		wings.append(wing)
	b.set_meta("home", at)
	b.set_meta("wings", wings)
	b.set_meta("phase", _rng.randf() * 20.0)
	return b

func _chicken(at: Vector3) -> Node3D:
	var c := Kit.node(self, at)
	Kit.blob_shadow(c, 0.2)
	Kit.add(c, Kit.sphere(0.17, 12), Kit.PLASTER, Vector3(0, 0.22, 0), Vector3.ZERO, Vector3(0.95, 0.95, 1.2))
	var head := Kit.node(c, Vector3(0, 0.34, 0.15))
	Kit.add(head, Kit.sphere(0.095, 10), Kit.PLASTER, Vector3(0, 0.05, 0.02))
	Kit.add(head, Kit.sphere(0.04, 6), Kit.CORAL, Vector3(0, 0.15, 0.02))
	Kit.add(head, Kit.cylinder(0, 0.035, 0.09, 6), Kit.MARIGOLD, Vector3(0, 0.05, 0.14), Vector3(90, 0, 0))
	for side in [-1.0, 1.0]:
		Kit.add(head, Kit.sphere(0.016, 6), Kit.INK, Vector3(0.06 * side, 0.08, 0.085))
		Kit.add(c, Kit.cylinder(0.014, 0.014, 0.13, 5), Kit.MARIGOLD, Vector3(0.06 * side, 0.065, 0.02))
	Kit.add(c, Kit.sphere(0.09, 8), Kit.PLASTER.darkened(0.08), Vector3(0, 0.31, -0.19), Vector3(-40, 0, 0), Vector3(0.6, 1.2, 0.8))
	c.set_meta("home", at)
	c.set_meta("head", head)
	c.set_meta("phase", _rng.randf() * 10.0)
	c.rotation.y = _rng.randf() * TAU
	return c

func _goat(at: Vector3) -> Node3D:
	var g := Kit.node(self, at)
	Kit.blob_shadow(g, 0.34)
	var body := Kit.node(g)
	body.name = "body"
	var coat := Color("efe3d0")
	Kit.add(body, Kit.rbox(Vector3(0.38, 0.34, 0.62), 0.16), coat, Vector3(0, 0.46, 0))
	for x in [-0.12, 0.12]:
		for z in [-0.2, 0.2]:
			Kit.add(body, Kit.cylinder(0.04, 0.045, 0.3, 6), coat.darkened(0.1), Vector3(x, 0.17, z))
			Kit.add(body, Kit.cylinder(0.05, 0.05, 0.06, 6), Kit.WOOD.darkened(0.4), Vector3(x, 0.03, z))
	var head := Kit.node(body, Vector3(0, 0.66, 0.32))
	head.name = "head"
	Kit.add(head, Kit.rbox(Vector3(0.26, 0.28, 0.3), 0.11), coat, Vector3(0, 0.03, 0.04))
	Kit.add(head, Kit.rbox(Vector3(0.18, 0.14, 0.14), 0.06), Color("d9b9a4"), Vector3(0, -0.04, 0.2))
	for side in [-1.0, 1.0]:
		Kit.add(head, Kit.sphere(0.028, 8), Kit.INK, Vector3(0.08 * side, 0.08, 0.19))
		Kit.add(head, Kit.sphere(0.07, 8), Color("c98b5e"), Vector3(0.18 * side, 0.07, -0.01), Vector3(0, 0, -30 * side), Vector3(1.4, 0.45, 0.8))
		Kit.add(head, Kit.cylinder(0.008, 0.035, 0.17, 6), Color("8d7b68"), Vector3(0.07 * side, 0.22, -0.02), Vector3(-25, 0, -18 * side))
	Kit.add(head, Kit.cylinder(0.0, 0.045, 0.13, 6), coat.darkened(0.15), Vector3(0, -0.15, 0.17), Vector3(180, 0, 0))
	Kit.add(body, Kit.sphere(0.06, 8), coat, Vector3(0, 0.62, -0.34))
	return g

func poke_goat() -> void:
	_goat_hop = 0.7

func _sunbird() -> Node3D:
	var p := Kit.node(self, Vector3(0, 1.6, 6))
	var body := Kit.node(p)
	body.name = "body"
	Kit.add(body, Kit.sphere(0.15, 14), Color("12a37f"), Vector3.ZERO, Vector3.ZERO, Vector3(1, 0.95, 1.15))
	Kit.add(body, Kit.sphere(0.11, 12), Kit.MARIGOLD, Vector3(0, -0.04, 0.07))
	Kit.add(body, Kit.sphere(0.11, 12), Color("0e8a9c"), Vector3(0, 0.13, 0.1))
	Kit.add(body, Kit.cylinder(0.006, 0.022, 0.18, 6), Kit.INK, Vector3(0, 0.11, 0.27), Vector3(105, 0, 0))
	for side in [-1.0, 1.0]:
		Kit.add(body, Kit.sphere(0.03, 8), Color.WHITE, Vector3(0.065 * side, 0.17, 0.18))
		Kit.add(body, Kit.sphere(0.018, 6), Kit.INK, Vector3(0.072 * side, 0.172, 0.205))
		var wing := Kit.node(body, Vector3(0.1 * side, 0.04, -0.02))
		wing.name = "wing_l" if side < 0 else "wing_r"
		Kit.add(wing, Kit.sphere(0.12, 10), Color("0b6b55"), Vector3(0.09 * side, 0, -0.02), Vector3.ZERO, Vector3(1.2, 0.22, 0.85))
	Kit.add(body, Kit.sphere(0.08, 8), Color("6d4bc4"), Vector3(0, 0.02, -0.19), Vector3(-20, 0, 0), Vector3(0.6, 0.25, 1.4))
	return p

## Pip flutters a little way off [anchor].
func follow(anchor: Vector3, delta: float) -> void:
	var goal := anchor + Vector3(sin(_t * 0.9) * 0.3 + 0.85, 1.35 + sin(_t * 2.7) * 0.12, cos(_t * 0.7) * 0.25 - 0.3)
	var before := pip.position
	pip.position = pip.position.lerp(goal, minf(1.0, delta * 3.0))
	var move := pip.position - before
	var yaw := atan2(move.x, move.z) if Vector2(move.x, move.z).length() > 0.012 else sin(_t * 0.5) * 0.6
	pip.rotation.y = lerp_angle(pip.rotation.y, yaw, minf(1.0, delta * 6.0))

func _process(delta: float) -> void:
	_t += delta
	var flap := sin(_t * 38.0) * 0.9
	var body: Node3D = pip.get_node("body")
	body.get_node("wing_l").rotation.z = -flap
	body.get_node("wing_r").rotation.z = flap
	for b in birds:
		var home: Vector3 = b.get_meta("home")
		var wings: Array = b.get_meta("wings")
		var flying: float = b.get_meta("flying")
		if flying >= 0.0:
			flying += delta / 3.6
			var away: Vector3 = b.get_meta("away")
			var arc := sin(minf(flying, 1.0) * PI)
			b.position = home + Vector3(away.x * arc, away.y * arc, away.z * arc + sin(flying * TAU) * 0.8 * arc)
			b.rotation.y += delta * 2.0
			wings[0].rotation.z = -sin(_t * 26.0)
			wings[1].rotation.z = sin(_t * 26.0)
			b.set_meta("flying", -1.0 if flying >= 1.0 else flying)
			if flying >= 1.0:
				b.position = home
		else:
			var peck: float = fmod(_t + b.get_meta("phase"), 4.0)
			b.rotation.x = 0.45 * absf(sin(peck * 9.0)) if peck < 0.7 else 0.0
			b.position.y = absf(sin(peck * 14.0)) * 0.05 if peck > 2.0 and peck < 2.4 else 0.0
			wings[0].rotation.z = 0.0
			wings[1].rotation.z = 0.0
	for bf in _butterflies:
		var home: Vector3 = bf.get_meta("home")
		var ph: float = bf.get_meta("phase")
		var next := home + Vector3(sin(_t * 0.31 + ph) * 1.8, sin(_t * 1.9 + ph) * 0.28, cos(_t * 0.23 + ph * 2.0) * 1.8)
		var d: Vector3 = next - bf.position
		bf.position = next
		bf.rotation.y = atan2(d.x, d.z)
		var w: Array = bf.get_meta("wings")
		w[0].rotation.z = -absf(sin(_t * 17.0 + ph)) * 1.2
		w[1].rotation.z = -w[0].rotation.z
	for c in chickens:
		var ph: float = c.get_meta("phase")
		var head: Node3D = c.get_meta("head")
		var cycle := fmod(_t * 0.8 + ph, 5.0)
		head.rotation.x = 0.9 * absf(sin(cycle * 8.0)) if cycle < 1.2 else 0.0
		if cycle > 3.0:
			var home: Vector3 = c.get_meta("home")
			var t := _t * 0.35 + ph
			var next := home + Vector3(sin(t) * 0.45, absf(sin(_t * 11.0)) * 0.03, cos(t * 0.8) * 0.45)
			var d: Vector3 = next - c.position
			c.position = c.position.lerp(next, minf(1.0, delta * 2.0))
			if Vector2(d.x, d.z).length() > 0.02:
				c.rotation.y = lerp_angle(c.rotation.y, atan2(d.x, d.z), delta * 5.0)
	_update_goat(delta)

func _update_goat(delta: float) -> void:
	var body: Node3D = goat.get_node("body")
	var head: Node3D = body.get_node("head")
	if _goat_hop > 0.0:
		_goat_hop -= delta
		body.position.y = absf(sin(_goat_hop * 12.0)) * 0.35
		head.rotation.x = -0.5
		return
	body.position.y = 0.0
	_goat_wait -= delta
	var speed := 0.55
	if goat_friend != Vector3.INF:
		var gap := goat_friend - goat.position
		gap.y = 0
		_goat_target = goat_friend - gap.normalized() * 1.1 if gap.length() > 1.2 else goat.position
		speed = clampf(gap.length() * 1.2, 0.8, 4.0)
	var to := _goat_target - goat.position
	to.y = 0
	if to.length() > 0.05:
		var dir := to.normalized()
		goat.position += dir * speed * delta
		goat.rotation.y = lerp_angle(goat.rotation.y, atan2(dir.x, dir.z), delta * 5.0)
		body.position.y = absf(sin(_t * 8.0)) * 0.03
		head.rotation.x = 0.0
	else:
		head.rotation.x = 0.75 if _goat_wait > 1.5 else 0.0
		if _goat_wait <= 0.0 and goat_friend == Vector3.INF:
			_goat_wait = _rng.randf_range(3.0, 7.0)
			_goat_target = Vector3(_rng.randf_range(-5.6, -4.0), 0, _rng.randf_range(-1.3, -0.7))
