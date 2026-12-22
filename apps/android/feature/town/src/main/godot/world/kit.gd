## Building blocks for the town: rounded low-poly meshes and shared materials.
## Everything is made in code, so the world ships without any imported assets.
extends RefCounted

# ── Palette ──────────────────────────────────────────────────────────────────
const INK := Color("0f2a24")
const GRASS := Color("86c163")
const GRASS_DARK := Color("6aa84e")
const EARTH := Color("b9774b")
const SAND := Color("f4dca6")
const PATH := Color("e9d6ac")
const PLASTER := Color("f7ecd8")
const WOOD := Color("9b6a45")
const EMERALD := Color("0b6b55")
const MARIGOLD := Color("ffb224")
const CORAL := Color("e85d45")
const JACARANDA := Color("a07ee0")
const STONE := Color("c3c8bd")
const WATER := Color("4fc4c9")
const WINDOW := Color("8ecfe0")
const WINDOW_LIT := Color("ffd36b")

static var _materials := {}
static var _meshes := {}

## A soft matte material, cached per colour.
static func mat(color: Color, glow := 0.0, rough := 0.95) -> StandardMaterial3D:
	var key := "%s|%.2f|%.2f" % [color.to_html(), glow, rough]
	if _materials.has(key):
		return _materials[key]
	var m := StandardMaterial3D.new()
	m.albedo_color = color
	m.roughness = rough
	m.metallic_specular = 0.2
	m.diffuse_mode = BaseMaterial3D.DIFFUSE_LAMBERT_WRAP
	if glow > 0.0:
		m.emission_enabled = true
		m.emission = color
		m.emission_energy_multiplier = glow
	if color.a < 1.0:
		m.transparency = BaseMaterial3D.TRANSPARENCY_ALPHA
	_materials[key] = m
	return m

## Adds a mesh instance under [parent] and returns it.
static func add(parent: Node3D, mesh: Mesh, color: Color, pos := Vector3.ZERO, rot := Vector3.ZERO, scale := Vector3.ONE) -> MeshInstance3D:
	var mi := MeshInstance3D.new()
	mi.mesh = mesh
	mi.material_override = mat(color)
	mi.position = pos
	mi.rotation_degrees = rot
	mi.scale = scale
	parent.add_child(mi)
	return mi

static func node(parent: Node3D, pos := Vector3.ZERO, name := "") -> Node3D:
	var n := Node3D.new()
	if name != "":
		n.name = name
	n.position = pos
	parent.add_child(n)
	return n

# ── Primitives ───────────────────────────────────────────────────────────────
static func sphere(r: float, segments := 12) -> SphereMesh:
	var key := "s%.3f|%d" % [r, segments]
	if not _meshes.has(key):
		var m := SphereMesh.new()
		m.radius = r
		m.height = r * 2.0
		m.radial_segments = segments
		m.rings = maxi(4, segments / 2)
		_meshes[key] = m
	return _meshes[key]

static func dome(r: float, h: float) -> SphereMesh:
	var m := SphereMesh.new()
	m.radius = r
	m.height = h
	m.is_hemisphere = true
	m.radial_segments = 18
	m.rings = 6
	return m

static func cylinder(top: float, bottom: float, h: float, sides := 14) -> CylinderMesh:
	var key := "c%.3f|%.3f|%.3f|%d" % [top, bottom, h, sides]
	if not _meshes.has(key):
		var m := CylinderMesh.new()
		m.top_radius = top
		m.bottom_radius = bottom
		m.height = h
		m.radial_segments = sides
		m.rings = 1
		_meshes[key] = m
	return _meshes[key]

static func capsule(r: float, h: float) -> CapsuleMesh:
	var key := "k%.3f|%.3f" % [r, h]
	if not _meshes.has(key):
		var m := CapsuleMesh.new()
		m.radius = r
		m.height = h
		m.radial_segments = 14
		m.rings = 4
		_meshes[key] = m
	return _meshes[key]

static func torus(inner: float, outer: float) -> TorusMesh:
	var m := TorusMesh.new()
	m.inner_radius = inner
	m.outer_radius = outer
	m.rings = 20
	m.ring_segments = 6
	return m

## A box with rounded edges and corners, the shape that gives the town its soft, toy-like look.
static func rbox(size: Vector3, radius: float) -> ArrayMesh:
	var key := "b%s|%.3f" % [size, radius]
	if _meshes.has(key):
		return _meshes[key]
	var h := size * 0.5
	var r := minf(radius, minf(h.x, minf(h.y, h.z)))
	var inner := h - Vector3(r, r, r)
	var st := SurfaceTool.new()
	st.begin(Mesh.PRIMITIVE_TRIANGLES)
	for axis in 3:
		for side in [-1.0, 1.0]:
			var u := (axis + 1) % 3
			var v := (axis + 2) % 3
			var us := _samples(h[u], r)
			var vs := _samples(h[v], r)
			for i in us.size() - 1:
				for j in vs.size() - 1:
					var quad := []
					for c in [[i, j], [i + 1, j], [i + 1, j + 1], [i, j + 1]]:
						var p := Vector3.ZERO
						p[axis] = h[axis] * side
						p[u] = us[c[0]]
						p[v] = vs[c[1]]
						var core := p.clamp(-inner, inner)
						var n := (p - core).normalized()
						quad.append([core + n * r, n])
					_tri(st, quad[0], quad[1], quad[2])
					_tri(st, quad[0], quad[2], quad[3])
	var mesh := st.commit()
	_meshes[key] = mesh
	return mesh

static func _samples(half: float, r: float) -> PackedFloat32Array:
	var a := PackedFloat32Array([-half, -half + r * 0.3, -half + r, half - r, half - r * 0.3, half])
	return a

## Adds a triangle facing away from the mesh (Godot treats clockwise as the front).
static func _tri(st: SurfaceTool, a: Array, b: Array, c: Array) -> void:
	var face: Vector3 = (b[0] - a[0]).cross(c[0] - a[0])
	if face.length_squared() < 1e-10:
		return
	var order := [a, b, c]
	if face.dot(a[1] + b[1] + c[1]) > 0.0:
		order = [a, c, b]
	for p in order:
		st.set_normal(p[1])
		st.add_vertex(p[0])

## The triangle that closes a gable roof: width along x, depth along z, apex [height] up.
static func gable(width: float, height: float, depth: float) -> PrismMesh:
	var m := PrismMesh.new()
	m.size = Vector3(width, height, depth)
	return m

## A soft round shadow that grounds characters and props without the cost of real shadows.
static func blob_shadow(parent: Node3D, radius: float, alpha := 0.22) -> MeshInstance3D:
	var mi := add(parent, cylinder(radius, radius, 0.005, 20), Color(0.05, 0.16, 0.12, alpha), Vector3(0, 0.012, 0))
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	return mi
