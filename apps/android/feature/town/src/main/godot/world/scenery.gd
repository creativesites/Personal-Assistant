## Everything beyond the town's shore, so the island sits in a world: a sky, far islands, clouds,
## boats, a balloon, palms on the beach, and petals and fireflies in the air around you.
extends Node3D

const Kit := preload("res://world/kit.gd")

## The sky overhead and how bright the stars are, for each part of the day.
const SKIES := {
	"morning": {"zenith": "6fb6ee", "horizon": "ffe3d6", "stars": 0.0, "cloud": "fff6ee"},
	"day": {"zenith": "4aa3ea", "horizon": "cfeef2", "stars": 0.0, "cloud": "ffffff"},
	"evening": {"zenith": "5b5fc0", "horizon": "ffc9a3", "stars": 0.25, "cloud": "ffd9c2"},
	"night": {"zenith": "0b1140", "horizon": "26315f", "stars": 1.0, "cloud": "4a5590"},
}

var _sky: ShaderMaterial
var _clouds: Array[Node3D] = []
var _cloud_mat := StandardMaterial3D.new()
var _boats: Array[Node3D] = []
var _palms: Array[Node3D] = []
var _balloon: Node3D
var _petals: CPUParticles3D
var _fireflies: CPUParticles3D
var _rng := RandomNumberGenerator.new()
var _t := 0.0

func build(environment: Environment) -> void:
	_rng.seed = 41
	_build_sky(environment)
	_cloud_mat.shading_mode = BaseMaterial3D.SHADING_MODE_UNSHADED
	_cloud_mat.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	_cloud_mat.disable_fog = true
	for spot in [[Vector3(-24, -0.7, -48), 8.0], [Vector3(22, -0.7, -42), 11.0], [Vector3(2, -0.7, -62), 16.0], [Vector3(-46, -0.7, -14), 7.0], [Vector3(48, -0.7, -26), 8.0]]:
		_far_island(spot[0], spot[1])
	for i in 22:
		_cloud(Vector3(_rng.randf_range(-34, 34), _rng.randf_range(4.2, 9.5), _rng.randf_range(-66, -30)))
	for spot in [[Vector3(-12, -0.6, -18), Kit.CORAL], [Vector3(12.5, -0.6, -17), Kit.MARIGOLD], [Vector3(-10.5, -0.6, 8), Color("8a5bd1")]]:
		_boat(spot[0], spot[1])
	for p in [Vector3(-6.9, 0, -10.6), Vector3(6.9, 0, -10.8), Vector3(-7.0, 0, -6.8), Vector3(7.0, 0, -2.0), Vector3(-7.0, 0, 3.4), Vector3(7.0, 0, 6.2), Vector3(-6.8, 0, 10.6), Vector3(6.8, 0, 10.6), Vector3(15.6, 0, -9.6), Vector3(28.6, 0, -9.6), Vector3(29.0, 0, 0), Vector3(15.6, 0, 9.8), Vector3(28.6, 0, 9.8), Vector3(-15.6, 0, -9.6), Vector3(-28.6, 0, -9.6), Vector3(-29.0, 0, 0), Vector3(-15.6, 0, 9.8), Vector3(-28.6, 0, 9.8), Vector3(-6.8, 0, -35.2), Vector3(6.8, 0, -35.2), Vector3(-6.9, 0, -16.4), Vector3(6.9, 0, -16.4)]:
		_palm(p)
	_build_balloon()
	_petals = _drift(46, 7.0, Vector3(6, 0.3, 6), Kit.rbox(Vector3(0.09, 0.012, 0.06), 0.005), Kit.mat(Color("f3b8d6"), 0.25))
	_petals.gravity = Vector3(0.12, -0.3, 0.05)
	_fireflies = _drift(60, 4.0, Vector3(6, 1.0, 8), Kit.sphere(0.025, 6), Kit.mat(Color("ffe98a"), 2.4))
	_fireflies.gravity = Vector3.ZERO
	_fireflies.initial_velocity_max = 0.35

func set_mood(mood: String) -> void:
	var s: Dictionary = SKIES[mood]
	_sky.set_shader_parameter("zenith", Color(s.zenith))
	_sky.set_shader_parameter("horizon", Color(s.horizon))
	_sky.set_shader_parameter("stars", s.stars)
	_cloud_mat.albedo_color = Color(Color(s.cloud), 0.92)
	var dusk: bool = mood == "evening" or mood == "night"
	_fireflies.emitting = dusk
	_fireflies.visible = dusk

## Petals and fireflies stay around whoever is walking.
func follow(at: Vector3) -> void:
	_petals.position = at + Vector3(0, 3.0, -1.0)
	_fireflies.position = at + Vector3(0, 1.1, -2.0)

func _build_sky(environment: Environment) -> void:
	var shader := Shader.new()
	shader.code = """
shader_type sky;
uniform vec3 zenith : source_color;
uniform vec3 horizon : source_color;
uniform float stars = 0.0;
void sky() {
	float up = clamp(EYEDIR.y, 0.0, 1.0);
	vec3 col = mix(horizon, zenith, smoothstep(0.0, 0.32, up));
	vec3 cell = floor(EYEDIR * 160.0);
	float h = fract(sin(dot(cell, vec3(12.9898, 78.233, 37.719))) * 43758.5453);
	col += vec3(step(0.9965, h) * stars * smoothstep(0.02, 0.2, up));
	COLOR = col;
}
"""
	_sky = ShaderMaterial.new()
	_sky.shader = shader
	var sky := Sky.new()
	sky.sky_material = _sky
	sky.radiance_size = Sky.RADIANCE_SIZE_32
	environment.sky = sky
	environment.background_mode = Environment.BG_SKY

func _still(mi: MeshInstance3D) -> MeshInstance3D:
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	return mi

func _far_island(at: Vector3, r: float) -> void:
	var n := Kit.node(self, at)
	_still(Kit.add(n, Kit.cylinder(1.0, 1.08, 1.0, 20), Kit.SAND, Vector3(0, 0.1, 0), Vector3.ZERO, Vector3(r * 0.6, 0.7, r * 0.45)))
	for i in 4:
		var w := r * _rng.randf_range(0.22, 0.42)
		var p := Vector3(_rng.randf_range(-r * 0.3, r * 0.3), 0.3, _rng.randf_range(-r * 0.15, r * 0.15))
		_still(Kit.add(n, Kit.sphere(1.0, 16), Kit.GRASS_DARK.lerp(Color("2f7d68"), _rng.randf()), p, Vector3.ZERO, Vector3(w, w * _rng.randf_range(0.55, 1.15), w)))
	for i in 3:
		var tree := _palm(at + Vector3(_rng.randf_range(-r * 0.5, r * 0.5), 0.6, r * 0.34))
		tree.scale = Vector3.ONE * _rng.randf_range(1.6, 2.4)

func _palm(at: Vector3) -> Node3D:
	var n := Kit.node(self, at)
	var lean := _rng.randf_range(0.04, 0.11) * (1.0 if at.x >= 0 else -1.0)
	for i in 5:
		_still(Kit.add(n, Kit.cylinder(0.075, 0.1, 0.42, 7), Kit.WOOD.lightened(0.04 * (i % 2)), Vector3(lean * i * i * 0.3, 0.2 + i * 0.38, 0), Vector3(0, 0, -rad_to_deg(lean) * i * 0.6)))
	var crown := Kit.node(n, Vector3(lean * 4.8, 2.02, 0))
	for i in 7:
		var leaf := Kit.node(crown)
		leaf.rotation.y = i * TAU / 7.0
		_still(Kit.add(leaf, Kit.sphere(0.5, 8), Color("3f9b57").lightened(0.06 * (i % 3)), Vector3(0, -0.06, 0.42), Vector3(24, 0, 0), Vector3(0.34, 0.1, 1.05)))
	for i in 3:
		_still(Kit.add(crown, Kit.sphere(0.1, 8), Kit.WOOD.darkened(0.2), Vector3(cos(i * 2.1) * 0.12, -0.12, sin(i * 2.1) * 0.12)))
	crown.set_meta("phase", _rng.randf() * TAU)
	_palms.append(crown)
	return n

func _cloud(at: Vector3) -> void:
	var c := Kit.node(self, at)
	for i in 5:
		var r := _rng.randf_range(0.7, 1.5)
		var puff := _still(Kit.add(c, Kit.sphere(1.0, 10), Color.WHITE, Vector3((i - 2) * 0.95, _rng.randf_range(-0.1, 0.4), _rng.randf_range(-0.3, 0.3)), Vector3.ZERO, Vector3(r, r * 0.62, r * 0.8)))
		puff.material_override = _cloud_mat
	c.scale = Vector3.ONE * _rng.randf_range(0.8, 1.5)
	c.set_meta("speed", _rng.randf_range(0.15, 0.45))
	_clouds.append(c)

func _boat(at: Vector3, sail: Color) -> void:
	var b := Kit.node(self, at)
	Kit.add(b, Kit.rbox(Vector3(0.62, 0.3, 1.45), 0.14), Kit.WOOD, Vector3(0, 0.08, 0))
	Kit.add(b, Kit.rbox(Vector3(0.48, 0.07, 1.2), 0.03), Kit.PLASTER, Vector3(0, 0.25, 0))
	Kit.add(b, Kit.cylinder(0.025, 0.03, 1.5, 6), Kit.WOOD.darkened(0.2), Vector3(0, 0.95, 0))
	Kit.add(b, Kit.gable(0.95, 1.2, 0.03), sail, Vector3(0, 1.05, 0.26), Vector3(0, 90, 0), Vector3(0.6, 1, 1))
	b.set_meta("home", at)
	b.set_meta("phase", _rng.randf() * TAU)
	_boats.append(b)

func _build_balloon() -> void:
	_balloon = Kit.node(self, Vector3(-9, 7.5, -24))
	for i in 8:
		var a := i * TAU / 8.0
		var colour: Color = [Kit.CORAL, Kit.MARIGOLD, Kit.PLASTER, Kit.EMERALD.lightened(0.2)][i % 4]
		_still(Kit.add(_balloon, Kit.sphere(1.0, 12), colour, Vector3(cos(a) * 0.62, 0, sin(a) * 0.62), Vector3.ZERO, Vector3(0.85, 1.55, 0.85)))
	_still(Kit.add(_balloon, Kit.rbox(Vector3(0.55, 0.42, 0.55), 0.08), Kit.WOOD, Vector3(0, -2.3, 0)))
	for x in [-0.22, 0.22]:
		_still(Kit.add(_balloon, Kit.cylinder(0.012, 0.012, 1.0, 4), Kit.INK, Vector3(x, -1.62, 0)))

func _drift(amount: int, life: float, box: Vector3, mesh: Mesh, material: Material) -> CPUParticles3D:
	var p := CPUParticles3D.new()
	p.mesh = mesh
	p.material_override = material
	p.amount = amount
	p.lifetime = life
	p.preprocess = life
	p.local_coords = false
	p.emission_shape = CPUParticles3D.EMISSION_SHAPE_BOX
	p.emission_box_extents = box
	p.direction = Vector3(1, 0.2, 0.3)
	p.spread = 180.0
	p.initial_velocity_min = 0.1
	p.initial_velocity_max = 0.4
	p.angle_max = 360.0
	p.particle_flag_rotate_y = true
	p.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(p)
	return p

func _process(delta: float) -> void:
	_t += delta
	for c in _clouds:
		c.position.x += c.get_meta("speed") * delta
		if c.position.x > 40.0:
			c.position.x = -40.0
	for b in _boats:
		var home: Vector3 = b.get_meta("home")
		var ph: float = b.get_meta("phase")
		var next := home + Vector3(sin(_t * 0.11 + ph) * 1.6, sin(_t * 1.6 + ph) * 0.05, cos(_t * 0.11 + ph) * 3.4)
		var d: Vector3 = next - b.position
		b.position = next
		if Vector2(d.x, d.z).length() > 0.0005:
			b.rotation.y = atan2(d.x, d.z)
		b.rotation.z = sin(_t * 1.3 + ph) * 0.06
	for crown in _palms:
		crown.rotation.z = sin(_t * 1.1 + crown.get_meta("phase")) * 0.05
	_balloon.position = Vector3(-9 + sin(_t * 0.07) * 6.0, 7.5 + sin(_t * 0.5) * 0.4, -24 + cos(_t * 0.07) * 3.0)
