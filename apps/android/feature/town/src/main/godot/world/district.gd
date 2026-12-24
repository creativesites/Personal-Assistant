## A walkable island over a bridge from town, holding one part of Zuri. Its buildings show real
## counts, and walking up to one lets Pip read them out and open that screen.
extends Node3D

const Kit := preload("res://world/kit.gd")
const Folk := preload("res://actors/folk.gd")
const Style := preload("res://ui/style.gd")

const HALF_X := 7.0
const HALF_Z := 9.6

## The middle of the island, and the unit direction of it from town.
var centre := Vector3.ZERO
var away := Vector3.RIGHT
## Where the bridge meets town, and where it meets the island.
var town_end := Vector3.ZERO
var far_end := Vector3.ZERO
var title := ""
## kind -> {at (from the centre), roof, wall, style, name, opens, place (what the app opens)}
var shops := {}
var buildings := {}
var _extras := {}
var _rng := RandomNumberGenerator.new()

func build() -> void:
	_rng.seed = hash(title)
	_land()
	_bridge()
	_signpost()
	_scenery()
	for kind in shops:
		_shop(kind, shops[kind])

## The ground you can stand on: the island and its bridge, seen from above.
func ground() -> Array[Rect2]:
	var from := Vector2(town_end.x, town_end.z)
	var to := Vector2(far_end.x, far_end.z)
	var deck := Rect2(from, Vector2.ZERO).expand(to).grow(0.6)
	return [deck, Rect2(centre.x - HALF_X + 0.4, centre.z - HALF_Z + 0.6, HALF_X * 2 - 0.8, HALF_Z * 2 - 1.2)]

func holds(p: Vector3) -> bool:
	return (p - town_end).dot(away) > 5.0

func _flat(mi: MeshInstance3D) -> MeshInstance3D:
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	return mi

func _land() -> void:
	var c := centre
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 1.7, 0.7, HALF_Z * 2 + 1.7), 0.35), Kit.SAND, c + Vector3(0, -0.62, 0))
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 0.35, 0.8, HALF_Z * 2 + 0.35), 0.3), Kit.EARTH, c + Vector3(0, -0.52, 0))
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 0.6, 0.34, HALF_Z * 2 + 0.6), 0.16), _grass(), c + Vector3(0, -0.17, 0))
	_flat(Kit.add(self, Kit.rbox(Vector3(1.5, 0.05, 17.0), 0.02), Kit.PATH, c + Vector3(0, 0.0, 0)))
	_flat(Kit.add(self, Kit.rbox(Vector3(13.2, 0.05, 1.1), 0.02), Kit.PATH, c + Vector3(-0.3, 0.004, 0)))
	_flat(Kit.add(self, Kit.cylinder(2.0, 2.0, 0.06, 36), Kit.PATH, c))
	for i in 70:
		var p := Vector3(_rng.randf_range(-HALF_X + 0.3, HALF_X - 0.3), 0.06, _rng.randf_range(-HALF_Z + 0.3, HALF_Z - 0.3))
		if absf(p.x) > 1.2 and absf(p.z) > 1.0:
			_flat(Kit.add(self, Kit.sphere(0.055, 6), [Color.WHITE, Kit.MARIGOLD, Color("ff9fb0")][i % 3], c + p))

func _grass() -> Color:
	return Kit.GRASS

func _bridge() -> void:
	var along := far_end - town_end
	var span := Kit.node(self, (town_end + far_end) * 0.5)
	span.rotation.y = atan2(-along.z, along.x)
	var length := along.length() - 0.7
	var planks := int(length / 0.42)
	for i in planks:
		var x := -length * 0.5 + 0.21 + i * 0.42
		Kit.add(span, Kit.rbox(Vector3(0.38, 0.12, 1.5), 0.03), Kit.WOOD.lightened(0.14 if i % 2 == 0 else 0.04), Vector3(x, -0.05, 0))
	for side in [-0.82, 0.82]:
		Kit.add(span, Kit.rbox(Vector3(length, 0.07, 0.07), 0.03), Kit.WOOD.darkened(0.15), Vector3(0, 0.5, side))
		for i in 8:
			var x := lerpf(-length * 0.5 + 0.2, length * 0.5 - 0.2, i / 7.0)
			Kit.add(span, Kit.cylinder(0.06, 0.07, 1.25, 8), Kit.WOOD.darkened(0.25), Vector3(x, -0.08, side))
			Kit.add(span, Kit.sphere(0.075, 8), Kit.MARIGOLD, Vector3(x, 0.57, side))
	_flat(Kit.add(self, Kit.rbox(Vector3(1.0, 0.05, 1.0), 0.02), Kit.PATH, town_end - away * 0.3 + Vector3(0, -0.006, 0)))

## The island's name, on an arch you walk under as you step off the bridge.
func _signpost() -> void:
	# The camera always looks north, so the board faces south. Over the north bridge it is an arch you
	# walk under; beside the east and west ones it is a low board, so it hides nothing behind it.
	var beside := away.x != 0.0
	var arch := Kit.node(self, far_end + (away * 0.6 + Vector3(0, 0, 1.45) if beside else -away * 0.2))
	var up := 0.62 if beside else 2.05
	for x in [-1.05, 1.05]:
		Kit.add(arch, Kit.cylinder(0.08, 0.1, up + 0.25, 10), Kit.WOOD.darkened(0.15), Vector3(x, (up + 0.25) * 0.5, 0))
		Kit.add(arch, Kit.sphere(0.13, 10), Kit.MARIGOLD, Vector3(x, up + 0.33, 0))
	Kit.add(arch, Kit.rbox(Vector3(2.35, 0.42, 0.14), 0.08), Kit.EMERALD, Vector3(0, up, 0))
	var words := Label3D.new()
	words.text = title
	words.font = Style.font(800, true)
	words.font_size = 64
	words.pixel_size = 0.0042
	words.outline_size = 0
	words.modulate = Color("fffbf2")
	words.position = Vector3(0, up, 0.08)
	words.font_size = 72
	arch.add_child(words)

## Each island adds what makes it its own.
func _scenery() -> void:
	pass

func _shop(kind: String, shop: Dictionary) -> void:
	var n := Kit.node(self, centre + shop.at)
	var roof := Color(shop.roof)
	Kit.add(n, Kit.rbox(Vector3(2.1, 0.16, 1.7), 0.06), Kit.STONE, Vector3(0, 0.08, 0))
	Kit.add(n, Kit.rbox(Vector3(1.9, 1.35, 1.5), 0.12), Color(shop.wall), Vector3(0, 0.83, 0))
	Kit.add(n, Kit.rbox(Vector3(0.46, 0.72, 0.08), 0.05), roof.darkened(0.35), Vector3(0, 0.5, 0.75))
	for x in [-0.62, 0.62]:
		Kit.add(n, Kit.rbox(Vector3(0.42, 0.42, 0.07), 0.04), Color.WHITE, Vector3(x, 0.82, 0.75))
		Kit.add(n, Kit.rbox(Vector3(0.32, 0.32, 0.05), 0.02), Kit.WINDOW, Vector3(x, 0.82, 0.775))
	for i in 7:
		var stripe: Color = roof if i % 2 == 0 else Color.WHITE
		Kit.add(n, Kit.rbox(Vector3(0.28, 0.07, 0.46), 0.025), stripe, Vector3(-0.84 + i * 0.28, 1.3, 0.9), Vector3(20, 0, 0))
	_roof(n, String(shop.get("style", "gable")), roof)
	buildings[kind] = n
	_extras[kind] = Kit.node(n)

func _roof(n: Node3D, style: String, roof: Color) -> void:
	match style:
		"dome":
			Kit.add(n, Kit.dome(1.0, 0.75), roof, Vector3(0, 1.52, 0), Vector3.ZERO, Vector3(1.06, 1, 0.86))
		"columns":
			Kit.add(n, Kit.gable(2.14, 0.62, 1.72), roof, Vector3(0, 1.82, 0))
			for x in [-0.86, -0.34, 0.34, 0.86]:
				Kit.add(n, Kit.cylinder(0.06, 0.075, 1.3, 10), Color.WHITE, Vector3(x, 0.8, 0.86))
		"crane":
			Kit.add(n, Kit.rbox(Vector3(2.1, 0.2, 1.7), 0.06), roof, Vector3(0, 1.6, 0))
			Kit.add(n, Kit.cylinder(0.06, 0.06, 1.7, 6), Kit.MARIGOLD, Vector3(-0.7, 2.4, 0))
			Kit.add(n, Kit.rbox(Vector3(1.6, 0.09, 0.09), 0.02), Kit.MARIGOLD, Vector3(-0.1, 3.2, 0))
			Kit.add(n, Kit.cylinder(0.01, 0.01, 0.7, 4), Kit.INK, Vector3(0.55, 2.82, 0))
			Kit.add(n, Kit.rbox(Vector3(0.24, 0.2, 0.2), 0.03), Kit.EARTH, Vector3(0.55, 2.4, 0))
		"tower":
			Kit.add(n, Kit.rbox(Vector3(2.1, 0.18, 1.7), 0.06), roof, Vector3(0, 1.58, 0))
			Kit.add(n, Kit.rbox(Vector3(0.8, 1.1, 0.8), 0.08), Kit.PLASTER, Vector3(0, 2.2, 0))
			Kit.add(n, Kit.cylinder(0.0, 0.66, 0.7, 4), roof, Vector3(0, 3.1, 0), Vector3(0, 45, 0))
			Kit.add(n, Kit.sphere(0.2, 12), Kit.MARIGOLD, Vector3(0, 2.3, 0.42))
		_:
			Kit.add(n, Kit.gable(2.14, 0.8, 1.72), roof, Vector3(0, 1.9, 0))

## A short line for the sign over a building.
func sign_text(kind: String, _data: Dictionary) -> String:
	return shops[kind].name

## What Pip says when you stand in front of a building.
func story(kind: String, _data: Dictionary) -> String:
	return "%s." % shops[kind].name

## What Pip says as you step onto the island.
func welcome(_data: Dictionary) -> String:
	return "Welcome to %s." % title

## Redraws what stands outside each building.
func show_data(data: Dictionary) -> void:
	for kind in _extras:
		for child in _extras[kind].get_children():
			child.queue_free()
		var d: Dictionary = data.get(kind, {})
		if not d.is_empty():
			_dress(kind, d, _extras[kind], 1.0 if shops[kind].at.x < 0 else -1.0)

## What stands outside one building. [out] points from it towards the island's path.
func _dress(_kind: String, _d: Dictionary, _at: Node3D, _out: float) -> void:
	pass
