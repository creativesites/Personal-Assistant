## The ground the town stands on: lagoon, island, paths, planting, and the light of the time of day.
extends Node3D

const Kit := preload("res://world/kit.gd")

const HALF_X := 6.6
const HALF_Z := 10.6

## Light and colour for each part of the day.
const MOODS := {
	"morning": {"sun": "ffe9c4", "energy": 0.7, "ambient": "b9ccf5", "amb": 0.44, "water": "66cfd0", "deep": "3aa9bd", "fog": "ffe3d6", "angle": Vector3(-38, 48, 0)},
	"day": {"sun": "fff2d8", "energy": 0.74, "ambient": "c2d8f7", "amb": 0.44, "water": "55c7ca", "deep": "2b9db4", "fog": "cfeef2", "angle": Vector3(-56, 32, 0)},
	"evening": {"sun": "ffb877", "energy": 0.74, "ambient": "b39fe0", "amb": 0.46, "water": "6fb4c6", "deep": "4a7aa8", "fog": "ffc9a3", "angle": Vector3(-30, -46, 0)},
	"night": {"sun": "a9bcff", "energy": 0.34, "ambient": "5a63b0", "amb": 0.72, "water": "2e5b8c", "deep": "1b3466", "fog": "26315f", "angle": Vector3(-48, -30, 0)},
}

var mood_name := "day"
var sun: DirectionalLight3D
var environment: Environment
var _water: ShaderMaterial
var _rng := RandomNumberGenerator.new()

static func mood_for_hour(hour: int) -> String:
	if hour >= 5 and hour < 10:
		return "morning"
	if hour >= 10 and hour < 17:
		return "day"
	if hour >= 17 and hour < 19:
		return "evening"
	return "night"

func build() -> void:
	_rng.seed = 7
	_lights()
	_lagoon()
	_land()
	_paths()
	_planting()

func _lights() -> void:
	sun = DirectionalLight3D.new()
	sun.shadow_enabled = true
	sun.directional_shadow_mode = DirectionalLight3D.SHADOW_ORTHOGONAL
	sun.directional_shadow_max_distance = 45.0
	sun.shadow_blur = 1.6
	sun.shadow_opacity = 0.72
	add_child(sun)
	environment = Environment.new()
	environment.background_mode = Environment.BG_COLOR
	environment.ambient_light_source = Environment.AMBIENT_SOURCE_COLOR
	environment.tonemap_mode = Environment.TONE_MAPPER_LINEAR
	environment.fog_enabled = true
	environment.fog_mode = Environment.FOG_MODE_DEPTH
	environment.fog_depth_begin = 34.0
	environment.fog_depth_end = 110.0
	environment.fog_sky_affect = 0.0
	var we := WorldEnvironment.new()
	we.environment = environment
	add_child(we)

func set_mood(name: String) -> void:
	mood_name = name
	var m: Dictionary = MOODS[name]
	sun.light_color = Color(m.sun)
	sun.light_energy = m.energy
	sun.rotation_degrees = m.angle
	environment.ambient_light_color = Color(m.ambient)
	environment.ambient_light_energy = m.amb
	environment.background_color = Color(m.fog)
	environment.fog_light_color = Color(m.fog)
	_water.set_shader_parameter("shallow", Color(m.water))
	_water.set_shader_parameter("deep", Color(m.deep))

func _lagoon() -> void:
	var shader := Shader.new()
	shader.code = """
shader_type spatial;
render_mode unshaded, depth_draw_opaque;
uniform vec4 shallow : source_color;
uniform vec4 deep : source_color;
uniform vec2 shore = vec2(7.6, 11.6);
varying vec3 world;
void vertex() {
	world = (MODEL_MATRIX * vec4(VERTEX, 1.0)).xyz;
}
void fragment() {
	vec2 q = abs(world.xz) - (shore - vec2(2.0));
	float dist = length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - 2.0;
	float wobble = sin(world.x * 1.7 + TIME * 0.9) * 0.14 + sin(world.z * 2.1 - TIME * 1.1) * 0.12;
	float d = dist + wobble;
	vec3 col = mix(shallow.rgb, deep.rgb, smoothstep(0.2, 6.5, d));
	float foam = (1.0 - smoothstep(0.05, 0.35, d)) + (1.0 - smoothstep(0.04, 0.12, abs(d - 0.95 - sin(TIME * 0.8) * 0.18))) * 0.6;
	float ripple = sin(world.x * 0.9 + world.z * 1.9 + TIME * 0.7) * sin(world.x * 2.3 - world.z * 0.8 - TIME * 0.5);
	col += vec3(0.10) * smoothstep(0.86, 1.0, ripple);
	ALBEDO = mix(col, vec3(0.97, 1.0, 0.98), clamp(foam, 0.0, 1.0));
}
"""
	_water = ShaderMaterial.new()
	_water.shader = shader
	var plane := PlaneMesh.new()
	plane.size = Vector2(420, 420)
	var mi := MeshInstance3D.new()
	mi.mesh = plane
	mi.material_override = _water
	mi.position.y = -0.72
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi)

func _land() -> void:
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 1.7, 0.7, HALF_Z * 2 + 1.7), 0.35), Kit.SAND, Vector3(0, -0.62, 0))
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 0.35, 0.8, HALF_Z * 2 + 0.35), 0.3), Kit.EARTH, Vector3(0, -0.52, 0))
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 0.6, 0.34, HALF_Z * 2 + 0.6), 0.16), Kit.GRASS, Vector3(0, -0.17, 0))
	# Soft patches so the lawn isn't one flat colour.
	for i in 34:
		var p := Vector3(_rng.randf_range(-HALF_X + 0.8, HALF_X - 0.8), -0.004, _rng.randf_range(-HALF_Z + 0.8, HALF_Z - 0.8))
		var patch := Kit.add(self, Kit.cylinder(1, 1, 0.01, 18), Kit.GRASS.lerp(Kit.GRASS_DARK, _rng.randf_range(0.25, 0.55)), p)
		var r := _rng.randf_range(0.3, 0.85)
		patch.scale = Vector3(r, 1, r * _rng.randf_range(0.6, 1.0))
		patch.position.y = 0.002 + i * 0.0001
		patch.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	# A little jetty off the bottom shore.
	for i in 6:
		Kit.add(self, Kit.rbox(Vector3(1.3, 0.1, 0.34), 0.03), Kit.WOOD.lightened(0.12 if i % 2 == 0 else 0.02), Vector3(2.2, -0.34, HALF_Z + 0.55 + i * 0.4))
	for side in [-0.62, 0.62]:
		for z in [HALF_Z + 1.2, HALF_Z + 2.6]:
			Kit.add(self, Kit.cylinder(0.08, 0.09, 0.8), Kit.WOOD.darkened(0.2), Vector3(2.2 + side, -0.5, z))

func _slab(a: Vector2, b: Vector2, width: float, y := 0.02) -> void:
	var mid := (a + b) * 0.5
	var along := b - a
	var mi := Kit.add(self, Kit.rbox(Vector3(width, 0.05, along.length() + width), 0.025), Kit.PATH, Vector3(mid.x, y, mid.y))
	mi.rotation.y = atan2(along.x, along.y)
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF

func _paths() -> void:
	_slab(Vector2(0, -8.6), Vector2(0, 8.6), 1.15, 0.0)
	for z in [-5.6, 0.0, 5.6, 8.6]:
		_slab(Vector2(-4.4, z), Vector2(4.4, z), 0.85, -0.001 if z != 0.0 else -0.002)
	var plaza := Kit.add(self, Kit.cylinder(2.0, 2.0, 0.06, 36), Kit.PATH, Vector3(0, 0.0, 0))
	plaza.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	for i in 46:
		var z := _rng.randf_range(-8.5, 8.5)
		var pebble := Kit.add(self, Kit.cylinder(0.07, 0.08, 0.02, 8), Kit.PATH.darkened(0.09), Vector3(_rng.randf_range(-0.45, 0.45), 0.035, z))
		pebble.scale = Vector3(1, 1, _rng.randf_range(0.6, 1.2))
		pebble.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF

func _planting() -> void:
	# Grass tufts and wild flowers, drawn in bulk.
	var tuft := Kit.cylinder(0.0, 0.07, 0.17, 5)
	_scatter(tuft, Kit.GRASS_DARK.darkened(0.06), 240, 0.08, 0.7, 1.4)
	var bloom := Kit.sphere(0.055, 6)
	for colour in [Color.WHITE, Kit.MARIGOLD, Color("ff9fb0")]:
		_scatter(bloom, colour, 42, 0.07, 0.6, 1.1)
	# Rocks in the shallows.
	for i in 16:
		var side := 1.0 if i % 2 == 0 else -1.0
		var p := Vector3((HALF_X + _rng.randf_range(0.9, 1.6)) * side, -0.66, _rng.randf_range(-HALF_Z, HALF_Z))
		Kit.add(self, Kit.sphere(0.3, 8), Kit.STONE.darkened(_rng.randf_range(0.0, 0.15)), p, Vector3(_rng.randf() * 40, _rng.randf() * 90, 0), Vector3(1.2, 0.7, 1) * _rng.randf_range(0.5, 1.1))

func _scatter(mesh: Mesh, colour: Color, count: int, y: float, min_scale: float, max_scale: float) -> void:
	var mm := MultiMesh.new()
	mm.transform_format = MultiMesh.TRANSFORM_3D
	mm.mesh = mesh
	var spots: Array[Transform3D] = []
	var guard := 0
	while spots.size() < count and guard < count * 8:
		guard += 1
		var p := Vector2(_rng.randf_range(-HALF_X, HALF_X), _rng.randf_range(-HALF_Z, HALF_Z))
		# Keep paths and the plaza clear.
		if absf(p.x) < 0.75 or p.length() < 2.25:
			continue
		var on_path := false
		for z in [-5.6, 0.0, 5.6, 8.6]:
			if absf(p.y - z) < 0.55 and absf(p.x) < 4.9:
				on_path = true
		if on_path:
			continue
		var s := _rng.randf_range(min_scale, max_scale)
		spots.append(Transform3D(Basis().scaled(Vector3(s, s, s)), Vector3(p.x, y * s, p.y)))
	mm.instance_count = spots.size()
	for i in spots.size():
		mm.set_instance_transform(i, spots[i])
	var mi := MultiMeshInstance3D.new()
	mi.multimesh = mm
	mi.material_override = Kit.mat(colour)
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	add_child(mi)
