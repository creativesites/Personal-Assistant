## Business Bay: a second island across the bridge, where the buildings are your business. What
## stands outside each one follows the real figures: crates on the shelves, red ones when stock is
## low, coin stacks for money in and money owed.
extends Node3D

const Kit := preload("res://world/kit.gd")
const Folk := preload("res://actors/folk.gd")

const CENTRE := Vector3(22, 0, 0)
const HALF_X := 7.0
const HALF_Z := 9.6
const BRIDGE_FROM := 6.4
const BRIDGE_TO := 15.3

## kind -> where it stands (from the island's centre), its roof, and its name on the sign.
const SHOPS := {
	"customers": {"at": Vector3(-3.9, 0, -6.6), "roof": "e85d45", "wall": "f8dcc0", "name": "Customers", "opens": "your customers"},
	"leads": {"at": Vector3(-3.9, 0, -2.7), "roof": "ffb224", "wall": "f9e6ae", "name": "Leads", "opens": "your leads"},
	"deals": {"at": Vector3(3.9, 0, -2.7), "roof": "8a5bd1", "wall": "f6dbe4", "name": "Deals", "opens": "your deals"},
	"projects": {"at": Vector3(3.9, 0, -6.6), "roof": "c2410c", "wall": "f6e7cc", "name": "Projects", "opens": "your projects"},
	"catalog": {"at": Vector3(-3.9, 0, 3.0), "roof": "2f7fc1", "wall": "dbe4f7", "name": "Catalog", "opens": "your catalog"},
	"suppliers": {"at": Vector3(3.9, 0, 3.0), "roof": "2e8b63", "wall": "d8ece2", "name": "Suppliers", "opens": "your suppliers"},
	"documents": {"at": Vector3(-3.9, 0, 6.9), "roof": "4355b9", "wall": "f7ecd8", "name": "Documents", "opens": "your quotes and invoices"},
	"money": {"at": Vector3(3.9, 0, 6.9), "roof": "0b6b55", "wall": "fffbf2", "name": "Money", "opens": "your business studio"},
}

var buildings := {}
var _extras := {}
var _rng := RandomNumberGenerator.new()

func build() -> void:
	_rng.seed = 5
	_land()
	_bridge()
	for kind in SHOPS:
		_shop(kind, SHOPS[kind])

func _flat(mi: MeshInstance3D) -> MeshInstance3D:
	mi.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	return mi

func _land() -> void:
	var c := CENTRE
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 1.7, 0.7, HALF_Z * 2 + 1.7), 0.35), Kit.SAND, c + Vector3(0, -0.62, 0))
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 0.35, 0.8, HALF_Z * 2 + 0.35), 0.3), Kit.EARTH, c + Vector3(0, -0.52, 0))
	Kit.add(self, Kit.rbox(Vector3(HALF_X * 2 + 0.6, 0.34, HALF_Z * 2 + 0.6), 0.16), Kit.GRASS, c + Vector3(0, -0.17, 0))
	_flat(Kit.add(self, Kit.rbox(Vector3(1.5, 0.05, 17.0), 0.02), Kit.PATH, c + Vector3(0, 0.0, 0)))
	_flat(Kit.add(self, Kit.rbox(Vector3(13.2, 0.05, 1.1), 0.02), Kit.PATH, c + Vector3(-0.3, 0.004, 0)))
	_flat(Kit.add(self, Kit.cylinder(2.0, 2.0, 0.06, 36), Kit.PATH, c))
	# A market clock in the middle of the square.
	Kit.add(self, Kit.cylinder(0.12, 0.18, 2.0, 10), Kit.EMERALD, c + Vector3(1.3, 1.0, -1.3))
	Kit.add(self, Kit.sphere(0.34, 16), Kit.PLASTER, c + Vector3(1.3, 2.2, -1.3))
	Kit.add(self, Kit.torus(0.3, 0.4), Kit.MARIGOLD, c + Vector3(1.3, 2.2, -1.22), Vector3(90, 0, 0))
	for i in 60:
		var p := Vector3(_rng.randf_range(-HALF_X + 0.3, HALF_X - 0.3), 0.06, _rng.randf_range(-HALF_Z + 0.3, HALF_Z - 0.3))
		if absf(p.x) > 1.2 and absf(p.z) > 1.0:
			_flat(Kit.add(self, Kit.sphere(0.055, 6), [Color.WHITE, Kit.MARIGOLD, Color("ff9fb0")][i % 3], c + p))

func _bridge() -> void:
	_flat(Kit.add(self, Kit.rbox(Vector3(2.4, 0.05, 0.95), 0.02), Kit.PATH, Vector3(5.4, -0.006, 0)))
	var planks := int((BRIDGE_TO - BRIDGE_FROM) / 0.42)
	for i in planks:
		var x := BRIDGE_FROM + 0.21 + i * 0.42
		Kit.add(self, Kit.rbox(Vector3(0.38, 0.12, 1.5), 0.03), Kit.WOOD.lightened(0.14 if i % 2 == 0 else 0.04), Vector3(x, -0.05, 0))
	for side in [-0.82, 0.82]:
		Kit.add(self, Kit.rbox(Vector3(BRIDGE_TO - BRIDGE_FROM, 0.07, 0.07), 0.03), Kit.WOOD.darkened(0.15), Vector3((BRIDGE_FROM + BRIDGE_TO) * 0.5, 0.5, side))
		for i in 8:
			var x := lerpf(BRIDGE_FROM + 0.2, BRIDGE_TO - 0.2, i / 7.0)
			Kit.add(self, Kit.cylinder(0.06, 0.07, 1.25, 8), Kit.WOOD.darkened(0.25), Vector3(x, -0.08, side))
			Kit.add(self, Kit.sphere(0.075, 8), Kit.MARIGOLD, Vector3(x, 0.57, side))

func _shop(kind: String, shop: Dictionary) -> void:
	var n := Kit.node(self, CENTRE + shop.at)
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
	match kind:
		"customers", "catalog":
			Kit.add(n, Kit.dome(1.0, 0.75), roof, Vector3(0, 1.52, 0), Vector3.ZERO, Vector3(1.06, 1, 0.86))
		"money", "documents":
			Kit.add(n, Kit.gable(2.14, 0.62, 1.72), roof, Vector3(0, 1.82, 0))
			for x in [-0.86, -0.34, 0.34, 0.86]:
				Kit.add(n, Kit.cylinder(0.06, 0.075, 1.3, 10), Color.WHITE, Vector3(x, 0.8, 0.86))
		"projects":
			Kit.add(n, Kit.rbox(Vector3(2.1, 0.2, 1.7), 0.06), roof, Vector3(0, 1.6, 0))
			Kit.add(n, Kit.cylinder(0.06, 0.06, 1.7, 6), Kit.MARIGOLD, Vector3(-0.7, 2.4, 0))
			Kit.add(n, Kit.rbox(Vector3(1.6, 0.09, 0.09), 0.02), Kit.MARIGOLD, Vector3(-0.1, 3.2, 0))
			Kit.add(n, Kit.cylinder(0.01, 0.01, 0.7, 4), Kit.INK, Vector3(0.55, 2.82, 0))
			Kit.add(n, Kit.rbox(Vector3(0.24, 0.2, 0.2), 0.03), Kit.EARTH, Vector3(0.55, 2.4, 0))
		_:
			Kit.add(n, Kit.gable(2.14, 0.8, 1.72), roof, Vector3(0, 1.9, 0))
	buildings[kind] = n
	var extra := Kit.node(n)
	_extras[kind] = extra

## A short line for the sign over a building.
func sign_text(kind: String, data: Dictionary) -> String:
	var name: String = SHOPS[kind].name
	var d: Dictionary = data.get(kind, {})
	if d.is_empty():
		return name
	match kind:
		"customers": return "%s · %d" % [name, d.count]
		"leads": return "%s · %d to answer" % [name, d.needsReply] if d.needsReply > 0 else "%s · %d" % [name, d.count]
		"deals": return "%s · %d open" % [name, d.open]
		"projects": return "%s · %d late" % [name, d.overdue] if d.overdue > 0 else "%s · %d" % [name, d.active]
		"catalog": return "%s · %d low" % [name, d.low] if d.low > 0 else "%s · %d" % [name, d.count]
		"suppliers": return "%s · %d" % [name, d.count]
		"documents": return "%s · %d unpaid" % [name, d.unpaid] if d.unpaid > 0 else name
		"money": return "%s · %s owed" % [name, d.owed]
	return name

## What Pip says when you stand in front of a building.
func story(kind: String, data: Dictionary) -> String:
	if not data.get("connected", true):
		return "Sign in to your Zuri account and these shops fill up with your real business."
	var d: Dictionary = data.get(kind, {})
	if d.is_empty():
		return "%s. I couldn't read the figures just now." % SHOPS[kind].name
	match kind:
		"customers":
			var risk := " %d could do with a check-in." % d.atRisk if d.atRisk > 0 else ""
			return "Customers: %d, owing %s.%s" % [d.count, d.owed, risk]
		"leads": return "Leads: %d. Waiting for your reply: %d." % [d.count, d.needsReply]
		"deals": return "Open deals: %d, worth %s." % [d.open, d.value]
		"projects": return "Active projects: %d. Late tasks: %d." % [d.active, d.overdue]
		"catalog": return "In the catalog: %d. Running low: %d. Out of stock: %d." % [d.count, d.low, d.out]
		"suppliers": return "Suppliers: %d." % d.count
		"documents": return "Unpaid invoices: %d. Drafts to finish: %d." % [d.unpaid, d.drafts]
		"money": return "Collected %s. Still owed to you: %s." % [d.collected, d.owed]
	return SHOPS[kind].name

## Redraws what stands outside each building.
func show_data(data: Dictionary) -> void:
	for kind in _extras:
		for child in _extras[kind].get_children():
			child.queue_free()
		var d: Dictionary = data.get(kind, {})
		if d.is_empty():
			continue
		var at: Node3D = _extras[kind]
		var out := 1.0 if SHOPS[kind].at.x < 0 else -1.0
		match kind:
			"customers":
				for i in mini(int(d.count), 4):
					var folk := Folk.new()
					at.add_child(folk)
					folk.build(300 + i)
					folk.position = Vector3(out * (1.35 + 0.45 * (i % 2)), 0, -0.5 + i * 0.5)
					folk.scale = Vector3.ONE * 0.85
					folk.rotation.y = out * 0.7
					folk.mood = Folk.Mood.WAVE if i == 0 else Folk.Mood.IDLE
			"leads":
				for i in mini(int(d.needsReply), 6):
					_post(at, Vector3(out * (1.3 + 0.34 * (i % 2)), 0, -0.6 + i * 0.3))
			"deals":
				for i in mini(int(d.open), 8):
					var x := -1.2 + i * 0.34
					Kit.add(at, Kit.cylinder(0.02, 0.02, 0.85, 5), Kit.WOOD, Vector3(x, 0.42, 1.55))
					Kit.add(at, Kit.rbox(Vector3(0.24, 0.17, 0.02), 0.008), [Kit.CORAL, Kit.MARIGOLD, Kit.JACARANDA][i % 3], Vector3(x + 0.12, 0.74, 1.55))
			"projects":
				var late := int(d.overdue) > 0
				var beacon := Kit.add(at, Kit.sphere(0.17, 10), Kit.CORAL, Vector3(0.75, 2.0, 0.5))
				beacon.material_override = Kit.mat(Kit.CORAL if late else Color("4fd18b"), 1.2)
				for i in mini(int(d.active), 5):
					Kit.add(at, Kit.rbox(Vector3(0.5, 0.14, 0.2), 0.03), Kit.EARTH.lightened(0.05 * i), Vector3(out * 1.45, 0.1 + i * 0.15, 0.3))
			"catalog":
				var low := int(d.low)
				for i in mini(int(d.count), 12):
					var p := Vector3(out * (1.3 + 0.34 * (i % 2)), 0.17 + 0.32 * (i / 4), -0.55 + 0.34 * ((i / 2) % 2) + 0.1 * (i / 4))
					var crate := Kit.add(at, Kit.rbox(Vector3(0.3, 0.3, 0.3), 0.04), Kit.WOOD.lightened(0.18), p)
					if i < low:
						crate.material_override = Kit.mat(Kit.CORAL, 0.35)
			"suppliers":
				for i in mini(int(d.count), 3):
					_truck(at, Vector3(out * 1.6, 0, -0.9 + i * 0.85))
			"documents":
				for i in mini(int(d.unpaid) + int(d.drafts), 10):
					var p := Vector3(out * (1.35 + 0.36 * (i / 5)), 0.05 + 0.07 * (i % 5), 0.2)
					Kit.add(at, Kit.rbox(Vector3(0.3, 0.06, 0.4), 0.01), Color.WHITE if i < int(d.unpaid) else Color("ffe08a"), p, Vector3(0, i * 7, 0))
			"money":
				var most := maxf(1.0, maxf(float(d.collectedCents), float(d.owedCents)))
				_coins(at, Vector3(out * 1.4, 0, 0.5), Kit.MARIGOLD, float(d.collectedCents) / most)
				_coins(at, Vector3(out * 1.4, 0, -0.1), Kit.CORAL, float(d.owedCents) / most)

func _post(parent: Node3D, at: Vector3) -> void:
	Kit.add(parent, Kit.cylinder(0.025, 0.03, 0.55, 6), Kit.WOOD, at + Vector3(0, 0.27, 0))
	Kit.add(parent, Kit.rbox(Vector3(0.28, 0.2, 0.18), 0.06), Kit.CORAL, at + Vector3(0, 0.62, 0))
	Kit.add(parent, Kit.rbox(Vector3(0.16, 0.1, 0.02), 0.005), Color.WHITE, at + Vector3(0, 0.63, 0.1))

func _coins(parent: Node3D, at: Vector3, colour: Color, share: float) -> void:
	for i in maxi(1 if share > 0.0 else 0, int(round(share * 12.0))):
		Kit.add(parent, Kit.cylinder(0.22, 0.22, 0.07, 16), colour.lightened(0.1 if i % 2 == 0 else 0.0), at + Vector3(0, 0.05 + i * 0.08, 0))

func _truck(parent: Node3D, at: Vector3) -> void:
	Kit.add(parent, Kit.rbox(Vector3(0.62, 0.42, 0.42), 0.07), Kit.PLASTER, at + Vector3(-0.08, 0.38, 0))
	Kit.add(parent, Kit.rbox(Vector3(0.28, 0.34, 0.42), 0.09), Kit.EMERALD, at + Vector3(0.36, 0.33, 0))
	for x in [-0.28, 0.32]:
		for z in [-0.22, 0.22]:
			Kit.add(parent, Kit.cylinder(0.1, 0.1, 0.07, 12), Kit.INK, at + Vector3(x, 0.11, z), Vector3(90, 0, 0))
