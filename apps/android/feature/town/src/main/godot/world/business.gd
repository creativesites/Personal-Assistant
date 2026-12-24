## Business Bay: the island east of town, where the buildings are your business. What stands outside
## each one follows the real figures: crates on the shelves, red ones when stock is low, coin stacks
## for money in and money owed.
extends "res://world/district.gd"

## kind -> where it stands (from the island's centre), its roof, and its name on the sign.
const BUILDINGS := {
	"customers": {"style": "dome", "at": Vector3(-3.9, 0, -6.6), "roof": "e85d45", "wall": "f8dcc0", "name": "Customers", "opens": "your customers"},
	"leads": {"at": Vector3(-3.9, 0, -2.7), "roof": "ffb224", "wall": "f9e6ae", "name": "Leads", "opens": "your leads"},
	"deals": {"at": Vector3(3.9, 0, -2.7), "roof": "8a5bd1", "wall": "f6dbe4", "name": "Deals", "opens": "your deals"},
	"projects": {"style": "crane", "at": Vector3(3.9, 0, -6.6), "roof": "c2410c", "wall": "f6e7cc", "name": "Projects", "opens": "your projects"},
	"catalog": {"style": "dome", "at": Vector3(-3.9, 0, 3.0), "roof": "2f7fc1", "wall": "dbe4f7", "name": "Catalog", "opens": "your catalog"},
	"suppliers": {"at": Vector3(3.9, 0, 3.0), "roof": "2e8b63", "wall": "d8ece2", "name": "Suppliers", "opens": "your suppliers"},
	"documents": {"style": "columns", "at": Vector3(-3.9, 0, 6.9), "roof": "4355b9", "wall": "f7ecd8", "name": "Documents", "opens": "your quotes and invoices"},
	"money": {"style": "columns", "at": Vector3(3.9, 0, 6.9), "roof": "0b6b55", "wall": "fffbf2", "name": "Money", "opens": "your business studio", "place": "studio"},
}

func _init() -> void:
	title = "Business Bay"
	away = Vector3.RIGHT
	centre = Vector3(22, 0, 0)
	town_end = Vector3(5.7, 0, 0)
	far_end = Vector3(16.2, 0, 0)
	shops = BUILDINGS

func _scenery() -> void:
	# A market clock in the middle of the square.
	Kit.add(self, Kit.cylinder(0.12, 0.18, 2.0, 10), Kit.EMERALD, centre + Vector3(1.3, 1.0, -1.3))
	Kit.add(self, Kit.sphere(0.34, 16), Kit.PLASTER, centre + Vector3(1.3, 2.2, -1.3))
	Kit.add(self, Kit.torus(0.3, 0.4), Kit.MARIGOLD, centre + Vector3(1.3, 2.2, -1.22), Vector3(90, 0, 0))

## A short line for the sign over a building.
func sign_text(kind: String, data: Dictionary) -> String:
	var name: String = shops[kind].name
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
		return "%s. I couldn't read the figures just now." % shops[kind].name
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
	return shops[kind].name

func welcome(data: Dictionary) -> String:
	var waiting := int(data.get("suggestions", 0))
	if not data.get("connected", true):
		return "This is Business Bay. Sign in to your Zuri account and the shops fill up with your real business."
	if waiting > 0:
		return "Welcome to Business Bay. I have %d suggestion%s for you at the Money house." % [waiting, "" if waiting == 1 else "s"]
	return "Welcome to Business Bay. Walk up to a shop to hear how it's doing."

func _dress(kind: String, d: Dictionary, at: Node3D, out: float) -> void:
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
