## The things that make the town feel lived in, and the things you can play with: trees that shed
## petals, a fountain that flows as the day goes well, lamps, bunting, your garden and a football.
extends Node3D

const Kit := preload("res://world/kit.gd")

const HOUSE_FLOWER_COLOURS := ["e85d45", "ffb224", "a07ee0", "ff8fb1", "ffffff", "4fc4c9"]

var trees: Array[Node3D] = []
var fountain: Node3D
var ball: Node3D
var ball_velocity := Vector3.ZERO
var _jet: CPUParticles3D
var _splash: CPUParticles3D
var _bunting: Node3D
var _lanterns: Array[MeshInstance3D] = []
var _garden: Node3D
var _garden_count := 0
var _rng := RandomNumberGenerator.new()

func build() -> void:
	_rng.seed = 11
	_fountain()
	for spot in [[Vector3(-5.7, 0, -9.4), true], [Vector3(5.6, 0, -9.1), false], [Vector3(-5.7, 0, -4.2), false], [Vector3(5.7, 0, -4.6), true], [Vector3(-5.8, 0, 1.0), true], [Vector3(5.8, 0, 1.4), false], [Vector3(5.7, 0, 9.6), true], [Vector3(-1.9, 0, -10.0), false], [Vector3(2.0, 0, -3.9), true], [Vector3(-2.0, 0, 4.0), true], [Vector3(-5.9, 0, 6.0), false]]:
		_tree(spot[0], spot[1])
	for p in [Vector3(-0.85, 0, -2.6), Vector3(0.85, 0, 2.6), Vector3(-0.85, 0, -7.0), Vector3(0.85, 0, 7.0), Vector3(-2.35, 0, 0.75), Vector3(2.35, 0, -0.75)]:
		_lamp(p)
	_make_bunting()
	_bench(Vector3(1.75, 0, 1.5), -40)
	_bench(Vector3(-1.75, 0, -1.5), 140)
	_ball(Vector3(1.6, 0.18, 4.2))
	_garden = Kit.node(self, Vector3(-1.75, 0, 9.55))
	_fence(Vector3(-1.75, 0, 10.2), 2.6)

func _fountain() -> void:
	fountain = Kit.node(self, Vector3.ZERO)
	Kit.add(fountain, Kit.cylinder(1.02, 1.1, 0.34, 24), Kit.STONE, Vector3(0, 0.17, 0))
	Kit.add(fountain, Kit.torus(0.86, 1.08), Kit.STONE.lightened(0.15), Vector3(0, 0.34, 0))
	Kit.add(fountain, Kit.cylinder(0.9, 0.9, 0.04, 24), Kit.WATER, Vector3(0, 0.33, 0))
	Kit.add(fountain, Kit.cylinder(0.13, 0.2, 0.75), Kit.STONE, Vector3(0, 0.62, 0))
	Kit.add(fountain, Kit.cylinder(0.45, 0.2, 0.18, 20), Kit.STONE.lightened(0.1), Vector3(0, 1.04, 0))
	Kit.add(fountain, Kit.cylinder(0.4, 0.4, 0.03, 20), Kit.WATER.lightened(0.1), Vector3(0, 1.13, 0))
	Kit.add(fountain, Kit.sphere(0.12), Kit.MARIGOLD, Vector3(0, 1.26, 0))
	_jet = _water_spray(60, 1.4, 2.0, 18.0)
	_jet.position = Vector3(0, 1.3, 0)
	_jet.emitting = true
	_splash = _water_spray(70, 1.0, 4.2, 38.0)
	_splash.position = Vector3(0, 1.2, 0)
	_splash.one_shot = true
	_splash.explosiveness = 0.85
	_splash.emitting = false

func _water_spray(amount: int, life: float, speed: float, spread: float) -> CPUParticles3D:
	var p := CPUParticles3D.new()
	p.mesh = Kit.sphere(0.045, 6)
	p.material_override = Kit.mat(Color("cdf6f7"), 0.35)
	p.amount = amount
	p.lifetime = life
	p.direction = Vector3.UP
	p.spread = spread
	p.initial_velocity_min = speed * 0.8
	p.initial_velocity_max = speed
	p.gravity = Vector3(0, -6.5, 0)
	p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	fountain.add_child(p)
	return p

func splash() -> void:
	_splash.restart()
	_squash(fountain)

## The fountain flows higher the better the day is going.
func set_flow(amount: float) -> void:
	_jet.initial_velocity_min = lerpf(0.7, 2.6, amount)
	_jet.initial_velocity_max = lerpf(0.9, 3.1, amount)

func _tree(at: Vector3, jacaranda: bool) -> void:
	var tree := Kit.node(self, at)
	tree.set_meta("jacaranda", jacaranda)
	Kit.blob_shadow(tree, 0.75, 0.18)
	Kit.add(tree, Kit.cylinder(0.1, 0.17, 0.95, 8), Kit.WOOD, Vector3(0, 0.47, 0))
	var crown := Kit.node(tree, Vector3(0, 1.2, 0))
	crown.name = "crown"
	var base := Kit.JACARANDA if jacaranda else Color("4f9e54")
	for c in [[Vector3(0, 0.22, 0), 0.62], [Vector3(-0.42, 0, 0.1), 0.45], [Vector3(0.44, 0.05, -0.05), 0.48], [Vector3(0.05, -0.02, 0.4), 0.42], [Vector3(0, 0.62, -0.05), 0.38]]:
		Kit.add(crown, Kit.sphere(c[1], 10), base.lightened(_rng.randf_range(-0.04, 0.16)) if jacaranda else base.lightened(_rng.randf_range(0.0, 0.14)), c[0])
	for i in 9:
		var a := _rng.randf() * TAU
		var p := Vector3(cos(a) * 0.55, _rng.randf_range(-0.1, 0.55), sin(a) * 0.45 + 0.1)
		Kit.add(crown, Kit.sphere(0.075 if jacaranda else 0.1, 6), Color("d9c4ff") if jacaranda else Kit.MARIGOLD, p)
	var petals := CPUParticles3D.new()
	petals.mesh = Kit.rbox(Vector3(0.1, 0.015, 0.07), 0.006)
	petals.material_override = Kit.mat(Color("c6a8f5") if jacaranda else Color("9ed27a"))
	petals.amount = 7 if jacaranda else 3
	petals.lifetime = 3.6
	petals.preprocess = 3.0
	petals.emission_shape = CPUParticles3D.EMISSION_SHAPE_SPHERE
	petals.emission_sphere_radius = 0.7
	petals.direction = Vector3(0.6, -0.2, 0.3)
	petals.spread = 40.0
	petals.initial_velocity_min = 0.15
	petals.initial_velocity_max = 0.45
	petals.gravity = Vector3(0.05, -0.38, 0)
	petals.angle_max = 360.0
	petals.particle_flag_rotate_y = true
	petals.position = Vector3(0, 1.2, 0)
	petals.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	tree.add_child(petals)
	if jacaranda:
		# A carpet of fallen blossom.
		for i in 16:
			var a := _rng.randf() * TAU
			var r := _rng.randf_range(0.2, 1.05)
			var petal := Kit.add(tree, Kit.cylinder(0.055, 0.055, 0.008, 6), Color("bfa0ee"), Vector3(cos(a) * r, 0.016, sin(a) * r))
			petal.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	trees.append(tree)

## Shaking a tree drops a flurry of blossom.
func shake(tree: Node3D) -> void:
	var crown: Node3D = tree.get_node("crown")
	var tw := create_tween()
	for i in 4:
		tw.tween_property(crown, "rotation:z", 0.16 * (1 if i % 2 == 0 else -1) / (1 + i * 0.4), 0.09)
	tw.tween_property(crown, "rotation:z", 0.0, 0.12)
	burst(tree.position + Vector3(0, 1.4, 0), Color("c6a8f5") if tree.get_meta("jacaranda") else Color("9ed27a"), 40, 1.6)

## A one-off puff of little pieces, used for petals, confetti and dust.
func burst(at: Vector3, colour: Color, amount := 36, speed := 2.6, size := 0.1) -> void:
	var p := CPUParticles3D.new()
	p.mesh = Kit.rbox(Vector3(size, size * 0.18, size * 0.7), size * 0.08)
	p.material_override = Kit.mat(colour, 0.15)
	p.amount = amount
	p.lifetime = 1.7
	p.one_shot = true
	p.explosiveness = 0.92
	p.direction = Vector3.UP
	p.spread = 70.0
	p.initial_velocity_min = speed * 0.5
	p.initial_velocity_max = speed
	p.gravity = Vector3(0, -3.2, 0)
	p.angle_max = 360.0
	p.angular_velocity_min = -300.0
	p.angular_velocity_max = 300.0
	p.particle_flag_rotate_y = true
	p.position = at
	p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(p)
	p.emitting = true
	get_tree().create_timer(2.6).timeout.connect(p.queue_free)

func _lamp(at: Vector3) -> void:
	var lamp := Kit.node(self, at)
	Kit.add(lamp, Kit.cylinder(0.035, 0.055, 1.35, 8), Kit.INK.lightened(0.15), Vector3(0, 0.67, 0))
	Kit.add(lamp, Kit.cylinder(0.14, 0.08, 0.06, 8), Kit.INK.lightened(0.15), Vector3(0, 1.36, 0))
	var glass := Kit.add(lamp, Kit.sphere(0.11, 10), Color("fff3cf"), Vector3(0, 1.49, 0))
	_lanterns.append(glass)
	Kit.add(lamp, Kit.cylinder(0.0, 0.14, 0.1, 8), Kit.INK.lightened(0.15), Vector3(0, 1.62, 0))

func set_lamps(on: bool) -> void:
	for l in _lanterns:
		l.material_override = Kit.mat(Color("ffd36b"), 1.3) if on else Kit.mat(Color("fff3cf"))

func _make_bunting() -> void:
	_bunting = Kit.node(self)
	var colours := [Kit.CORAL, Kit.MARIGOLD, Kit.EMERALD.lightened(0.2), Kit.JACARANDA, Color("2f7fc1")]
	for line in [[Vector3(-0.85, 1.55, -2.6), Vector3(2.35, 1.55, -0.75)], [Vector3(0.85, 1.55, 2.6), Vector3(-2.35, 1.55, 0.75)], [Vector3(-2.35, 1.55, 0.75), Vector3(-0.85, 1.55, -2.6)], [Vector3(2.35, 1.55, -0.75), Vector3(0.85, 1.55, 2.6)]]:
		var a: Vector3 = line[0]
		var b: Vector3 = line[1]
		for i in 13:
			var f := (i + 0.5) / 13.0
			var p := a.lerp(b, f) + Vector3(0, -sin(f * PI) * 0.28, 0)
			var flag := Kit.add(_bunting, Kit.gable(0.17, 0.22, 0.015), colours[i % colours.size()], p, Vector3(180, rad_to_deg(atan2(-(b.z - a.z), b.x - a.x)), 0))
			flag.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	_bunting.visible = false

func set_bunting(on: bool) -> void:
	if on == _bunting.visible:
		return
	_bunting.visible = on
	if on:
		for flag in _bunting.get_children():
			var full: Vector3 = flag.scale
			flag.scale = Vector3.ZERO
			create_tween().tween_property(flag, "scale", full, 0.5).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT).set_delay(randf() * 0.6)

func _bench(at: Vector3, yaw: float) -> void:
	var bench := Kit.node(self, at)
	bench.rotation_degrees.y = yaw
	Kit.add(bench, Kit.rbox(Vector3(0.9, 0.09, 0.32), 0.03), Kit.WOOD.lightened(0.1), Vector3(0, 0.3, 0))
	Kit.add(bench, Kit.rbox(Vector3(0.9, 0.26, 0.07), 0.025), Kit.WOOD.lightened(0.1), Vector3(0, 0.52, -0.16), Vector3(-10, 0, 0))
	for x in [-0.34, 0.34]:
		Kit.add(bench, Kit.rbox(Vector3(0.08, 0.28, 0.26), 0.02), Kit.INK.lightened(0.2), Vector3(x, 0.14, 0))

func _fence(at: Vector3, width: float) -> void:
	var fence := Kit.node(self, at)
	Kit.add(fence, Kit.rbox(Vector3(width, 0.06, 0.05), 0.02), Color.WHITE, Vector3(0, 0.22, 0))
	for i in 11:
		var x := -width * 0.5 + i * width / 10.0
		Kit.add(fence, Kit.rbox(Vector3(0.09, 0.36, 0.06), 0.03), Color.WHITE, Vector3(x, 0.19, 0))

func _ball(at: Vector3) -> void:
	ball = Kit.node(self, at)
	Kit.add(ball, Kit.sphere(0.18, 14), Color.WHITE)
	for p in [Vector3(0, 0, 0.17), Vector3(0, 0.17, 0), Vector3(0.15, -0.05, -0.07), Vector3(-0.15, -0.05, -0.07), Vector3(0, -0.12, 0.11)]:
		Kit.add(ball, Kit.sphere(0.06, 8), Kit.INK, p * 0.9, Vector3.ZERO, Vector3(1, 1, 1))

func kick(direction: Vector3, power := 5.0) -> void:
	direction.y = 0
	ball_velocity = direction.normalized() * power + Vector3(0, power * 0.45, 0)

func _process(delta: float) -> void:
	if ball == null or (ball_velocity.length() < 0.05 and ball.position.y <= 0.181):
		return
	ball_velocity.y -= 11.0 * delta
	ball.position += ball_velocity * delta
	if ball.position.y < 0.18:
		ball.position.y = 0.18
		ball_velocity.y = -ball_velocity.y * 0.55 if ball_velocity.y < -0.8 else 0.0
		ball_velocity.x *= 0.92
		ball_velocity.z *= 0.92
	if absf(ball.position.x) > 6.3:
		ball.position.x = clampf(ball.position.x, -6.3, 6.3)
		ball_velocity.x *= -0.6
	if absf(ball.position.z) > 10.3:
		ball.position.z = clampf(ball.position.z, -10.3, 10.3)
		ball_velocity.z *= -0.6
	var flat := Vector3(ball_velocity.x, 0, ball_velocity.z)
	if flat.length() > 0.05:
		ball.rotate(Vector3.UP.cross(flat).normalized(), flat.length() * delta / 0.18)

# ── Your garden: one flower for every reply you've sent from here. It never wilts. ─────────────
func set_garden(count: int) -> void:
	while _garden_count < mini(count, 40):
		_flower(_garden_count, false)
		_garden_count += 1

func plant() -> Vector3:
	var index := mini(_garden_count, 39)
	_flower(index, true)
	_garden_count += 1
	return _garden.position + _garden_spot(index)

func _garden_spot(i: int) -> Vector3:
	return Vector3(-1.1 + (i % 8) * 0.31 + ((i / 8) % 2) * 0.12, 0, 0.3 - (i / 8) * 0.3)

func _flower(i: int, animate: bool) -> void:
	var colour := Color(HOUSE_FLOWER_COLOURS[i % HOUSE_FLOWER_COLOURS.size()])
	var f := Kit.node(_garden, _garden_spot(i))
	Kit.add(f, Kit.cylinder(0.016, 0.02, 0.24, 6), Kit.GRASS_DARK.darkened(0.2), Vector3(0, 0.12, 0))
	for k in 5:
		var a := k * TAU / 5.0
		Kit.add(f, Kit.sphere(0.055, 8), colour, Vector3(cos(a) * 0.065, 0.27, sin(a) * 0.065), Vector3.ZERO, Vector3(1, 0.6, 1))
	Kit.add(f, Kit.sphere(0.045, 8), Kit.MARIGOLD.darkened(0.15), Vector3(0, 0.29, 0))
	if animate:
		f.scale = Vector3.ZERO
		create_tween().tween_property(f, "scale", Vector3.ONE, 0.9).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT)

func garden_position() -> Vector3:
	return _garden.position

func _squash(n: Node3D) -> void:
	var tw := create_tween()
	tw.tween_property(n, "scale", Vector3(1.1, 0.86, 1.1), 0.09)
	tw.tween_property(n, "scale", Vector3.ONE, 0.5).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT)
