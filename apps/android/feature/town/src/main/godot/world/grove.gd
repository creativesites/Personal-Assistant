## Memory Grove: the island north of town. A great tree hung with lanterns for what Zuri remembers
## (red ones for promises still owed), with your people, nudges, notices and a wishing well for Ask.
extends "res://world/district.gd"

const BUILDINGS := {
	"tree": {"at": Vector3(0, 0, -6.4), "roof": "2e8b63", "wall": "d8ece2", "name": "Memory tree", "opens": "your memories", "place": "memory"},
	"people": {"at": Vector3(-3.9, 0, -2.6), "roof": "d2457f", "wall": "f6dbe4", "style": "dome", "name": "People", "opens": "your people", "place": "people"},
	"nudgehouse": {"at": Vector3(3.9, 0, -2.6), "roof": "ffb224", "wall": "f9e6ae", "style": "gable", "name": "Nudges", "opens": "your nudges", "place": "nudges"},
	"notices": {"at": Vector3(-3.9, 0, 3.4), "roof": "2f7fc1", "wall": "dbe4f7", "style": "tower", "name": "Notices", "opens": "your notices"},
	"ask": {"at": Vector3(3.9, 0, 3.4), "roof": "8a5bd1", "wall": "f7ecd8", "name": "Wishing well", "opens": "Ask Zuri"},
}

var _lanterns: Node3D

func _init() -> void:
	title = "Memory Grove"
	away = Vector3.FORWARD
	centre = Vector3(0, 0, -26)
	town_end = Vector3(1.55, 0, -9.9)
	far_end = Vector3(1.55, 0, -16.2)
	shops = BUILDINGS

func _grass() -> Color:
	return Kit.GRASS.lerp(Color("2f8f6b"), 0.3)

func _scenery() -> void:
	for spot in [Vector3(-5.6, 0, -8.0), Vector3(5.7, 0, -7.4), Vector3(-6.0, 0, -5.4), Vector3(5.9, 0, 0.9), Vector3(-5.9, 0, 0.6), Vector3(-5.6, 0, 7.4), Vector3(5.5, 0, 7.6), Vector3(-2.8, 0, -8.6), Vector3(3.0, 0, -8.6)]:
		var at: Vector3 = centre + spot
		Kit.add(self, Kit.cylinder(0.12, 0.17, 0.9, 8), Kit.WOOD.darkened(0.1), at + Vector3(0, 0.45, 0))
		var leaf := Color("2f8f6b").lerp(Color("b07ad6"), 0.75 if _rng.randf() < 0.3 else 0.0)
		Kit.add(self, Kit.sphere(0.72, 14), leaf.lightened(_rng.randf() * 0.12), at + Vector3(0, 1.35, 0))
		Kit.add(self, Kit.sphere(0.48, 12), leaf.lightened(0.15), at + Vector3(0.28, 1.82, 0.1))
	# A still pond in the middle of the grove.
	_flat(Kit.add(self, Kit.torus(0.85, 1.05), Kit.STONE, centre + Vector3(0, 0.07, 3.2)))
	var water := _flat(Kit.add(self, Kit.cylinder(0.9, 0.9, 0.05, 32), Color("5fc6d8"), centre + Vector3(0, 0.07, 3.2)))
	water.material_override = Kit.mat(Color("5fc6d8"), 0.35, 0.2)

func _shop(kind: String, shop: Dictionary) -> void:
	if kind == "tree":
		_great_tree(shop)
	elif kind == "ask":
		_well(shop)
	else:
		super(kind, shop)

func _great_tree(shop: Dictionary) -> void:
	var n := Kit.node(self, centre + shop.at)
	Kit.add(n, Kit.cylinder(0.38, 0.62, 2.2, 12), Kit.WOOD.darkened(0.2), Vector3(0, 1.1, 0))
	for branch in [[Vector3(-0.55, 2.2, 0), 38.0], [Vector3(0.55, 2.3, 0.1), -38.0]]:
		Kit.add(n, Kit.cylinder(0.11, 0.2, 1.2, 8), Kit.WOOD.darkened(0.2), branch[0], Vector3(0, 0, branch[1]))
	for crown in [[Vector3(0, 3.7, -0.1), 1.45], [Vector3(-1.25, 3.05, 0), 0.95], [Vector3(1.3, 3.15, -0.1), 1.0], [Vector3(0.1, 4.75, -0.1), 0.8]]:
		Kit.add(n, Kit.sphere(crown[1], 18), Color("2f8f6b").lightened(_rng.randf() * 0.18), crown[0])
	_lanterns = Kit.node(n)
	buildings["tree"] = n
	_extras["tree"] = Kit.node(n)

func _well(shop: Dictionary) -> void:
	var n := Kit.node(self, centre + shop.at)
	Kit.add(n, Kit.cylinder(0.72, 0.8, 0.7, 20), Kit.STONE, Vector3(0, 0.35, 0))
	var water := Kit.add(n, Kit.cylinder(0.56, 0.56, 0.05, 20), Color("8fd8ff"), Vector3(0, 0.71, 0))
	water.material_override = Kit.mat(Color("8fd8ff"), 0.9)
	for x in [-0.66, 0.66]:
		Kit.add(n, Kit.cylinder(0.055, 0.065, 1.5, 8), Kit.WOOD, Vector3(x, 1.25, 0))
	Kit.add(n, Kit.gable(1.75, 0.55, 1.1), Color(shop.roof), Vector3(0, 2.25, 0))
	buildings["ask"] = n
	_extras["ask"] = Kit.node(n)

func sign_text(kind: String, data: Dictionary) -> String:
	var name: String = shops[kind].name
	var d: Dictionary = data.get(kind, {})
	if d.is_empty():
		return name
	match kind:
		"tree": return "%s · %d owed" % [name, d.owed] if d.owed > 0 else "%s · %d" % [name, d.count]
		"people": return "%s · %d" % [name, d.count]
		"nudgehouse": return "%s · %d" % [name, d.count] if d.count > 0 else name
		"notices": return "%s · %d unread" % [name, d.unread] if d.unread > 0 else name
	return name

func story(kind: String, data: Dictionary) -> String:
	if kind == "ask":
		return "The wishing well. Ask Zuri anything about your people and your work."
	var d: Dictionary = data.get(kind, {})
	if d.is_empty():
		if not data.get("connected", true) and kind != "people":
			return "%s. Sign in to your Zuri account to fill this in." % shops[kind].name
		return "%s. I couldn't read it just now." % shops[kind].name
	match kind:
		"tree": return "Things I remember: %d. Promises still open: %d." % [d.count, d.owed]
		"people": return "People in your circle: %d. Gone a bit quiet: %d." % [d.count, d.quiet]
		"nudgehouse": return "Nudges waiting for you: %d." % d.count if d.count > 0 else "No nudges waiting."
		"notices": return "Notices: %d unread." % d.unread if d.unread > 0 else "You've read every notice."
	return shops[kind].name

func welcome(_data: Dictionary) -> String:
	return "Welcome to Memory Grove. Walk up to the tree to see what I remember."

func show_data(data: Dictionary) -> void:
	super(data)
	for child in _lanterns.get_children():
		child.queue_free()
	var d: Dictionary = data.get("tree", {})
	if d.is_empty():
		return
	for i in mini(int(d.count), 24):
		var a := i * 2.4
		var r := 0.55 + 1.15 * fposmod(i * 0.37, 1.0)
		var at := Vector3(cos(a) * r, 2.3 + fposmod(i * 0.61, 1.0) * 1.1, 0.55 + absf(sin(a)) * 0.9)
		var owed := i < int(d.owed)
		_flat(Kit.add(_lanterns, Kit.cylinder(0.006, 0.006, 0.35, 4), Kit.INK, at + Vector3(0, 0.24, 0)))
		var lamp := Kit.add(_lanterns, Kit.sphere(0.12, 10), Kit.CORAL if owed else Kit.MARIGOLD, at)
		lamp.material_override = Kit.mat(Color("e0322a") if owed else Color("ffd45c"), 0.35 if owed else 1.4)
		if owed:
			lamp.scale = Vector3.ONE * 1.35

func _dress(kind: String, d: Dictionary, at: Node3D, out: float) -> void:
	match kind:
		"people":
			for i in mini(int(d.count), 4):
				var folk := Folk.new()
				at.add_child(folk)
				folk.build(520 + i)
				folk.position = Vector3(out * (1.35 + 0.45 * (i % 2)), 0, -0.5 + i * 0.5)
				folk.scale = Vector3.ONE * 0.85
				folk.rotation.y = out * 0.7
				folk.mood = Folk.Mood.WAVE if i == 0 else Folk.Mood.IDLE
		"nudgehouse":
			for i in mini(int(d.count), 6):
				var p := Vector3(out * (1.3 + 0.34 * (i % 2)), 0, -0.6 + i * 0.3)
				Kit.add(at, Kit.cylinder(0.02, 0.025, 0.45, 6), Kit.WOOD, p + Vector3(0, 0.22, 0))
				var bulb := Kit.add(at, Kit.sphere(0.11, 10), Kit.MARIGOLD, p + Vector3(0, 0.52, 0))
				bulb.material_override = Kit.mat(Color("ffd45c"), 1.0)
		"notices":
			for i in mini(int(d.unread), 6):
				var p := Vector3(out * (1.35 + 0.3 * (i % 3)), 0.2 + 0.3 * (i / 3), 0.6)
				Kit.add(at, Kit.rbox(Vector3(0.26, 0.18, 0.04), 0.01), Color.WHITE, p)
				Kit.add(at, Kit.sphere(0.04, 8), Kit.CORAL, p + Vector3(0.09, 0.07, 0.03))
