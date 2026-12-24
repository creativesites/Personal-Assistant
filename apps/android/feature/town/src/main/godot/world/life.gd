## Life Hills: the island west of town. Goals, the week ahead, what has happened and your notes,
## with green hills behind. Only counts and percentages are shown here, never the words.
extends "res://world/district.gd"

const BUILDINGS := {
	"goals": {"at": Vector3(-3.9, 0, -3.2), "roof": "e85d45", "wall": "f9e6ae", "style": "dome", "name": "Goals", "opens": "your goals"},
	"calendar": {"at": Vector3(3.9, 0, -3.2), "roof": "4355b9", "wall": "f7ecd8", "style": "tower", "name": "Calendar", "opens": "the days ahead"},
	"timeline": {"at": Vector3(-3.9, 0, 3.4), "roof": "2e8b63", "wall": "d8ece2", "style": "columns", "name": "Story path", "opens": "your timeline"},
	"notes": {"at": Vector3(3.9, 0, 3.4), "roof": "8a5bd1", "wall": "f6dbe4", "style": "gable", "name": "Notes", "opens": "your notes"},
}

func _init() -> void:
	title = "Life Hills"
	away = Vector3.LEFT
	centre = Vector3(-22, 0, 0)
	town_end = Vector3(-5.7, 0, 0)
	far_end = Vector3(-16.2, 0, 0)
	shops = BUILDINGS

func _grass() -> Color:
	return Kit.GRASS.lerp(Color("c9d66b"), 0.35)

func _scenery() -> void:
	# Hills along the back and the far side, each with a flag on top.
	for spot in [[Vector3(-4.6, 0, -8.2), 2.1], [Vector3(-0.2, 0, -9.0), 2.7], [Vector3(4.4, 0, -8.3), 1.9], [Vector3(-6.0, 0, 7.6), 1.4]]:
		var at: Vector3 = centre + spot[0]
		var r: float = spot[1]
		_flat(Kit.add(self, Kit.sphere(1.0, 20), Kit.GRASS_DARK.lerp(Color("8fbf5a"), _rng.randf()), at, Vector3.ZERO, Vector3(r, r * 0.8, r * 0.7)))
		Kit.add(self, Kit.cylinder(0.03, 0.03, 0.8, 6), Kit.WOOD, at + Vector3(0, r * 0.8 + 0.3, 0))
		Kit.add(self, Kit.rbox(Vector3(0.42, 0.24, 0.03), 0.01), Kit.MARIGOLD, at + Vector3(0.22, r * 0.8 + 0.56, 0))
	# A campfire in the middle, to sit by.
	for i in 6:
		var a := i * TAU / 6.0
		Kit.add(self, Kit.sphere(0.13, 8), Kit.STONE, centre + Vector3(1.3 + cos(a) * 0.42, 0.08, -1.2 + sin(a) * 0.42))
	for i in 3:
		var flame := Kit.add(self, Kit.cylinder(0.0, 0.16 - i * 0.03, 0.55 - i * 0.1, 7), Kit.CORAL, centre + Vector3(1.3, 0.3 + i * 0.03, -1.2), Vector3(0, i * 40, i * 9 - 9))
		flame.material_override = Kit.mat([Color("ff7a3d"), Color("ffb224"), Color("ffe27a")][i], 1.6)

func sign_text(kind: String, data: Dictionary) -> String:
	var name: String = shops[kind].name
	var d: Dictionary = data.get(kind, {})
	if d.is_empty():
		return name
	match kind:
		"goals": return "%s · %d" % [name, d.active]
		"calendar": return "%s · %d this week" % [name, d.week] if d.week > 0 else name
		"timeline": return "%s · %d new" % [name, d.recent] if d.recent > 0 else name
		"notes": return "%s · %d" % [name, d.count]
	return name

func story(kind: String, data: Dictionary) -> String:
	var d: Dictionary = data.get(kind, {})
	if d.is_empty():
		return "%s. I couldn't read it just now." % shops[kind].name
	match kind:
		"goals":
			if d.active == 0:
				return "No goals yet. Set one and it gets a flag here." if d.achieved == 0 else "Reached: %d. Room for a new one when you like." % d.achieved
			return "Goals under way: %d. Reached so far: %d." % [d.active, d.achieved]
		"calendar": return "In the next seven days: %d." % d.week if d.week > 0 else "The week ahead is clear."
		"timeline": return "Things that happened in the last month: %d." % d.recent if d.recent > 0 else "Your story fills in as things happen."
		"notes": return "Notes: %d. Pinned: %d." % [d.count, d.pinned]
	return shops[kind].name

func welcome(_data: Dictionary) -> String:
	return "Welcome to Life Hills. Your goals, your week and your notes live here."

func _dress(kind: String, d: Dictionary, at: Node3D, out: float) -> void:
	match kind:
		"goals":
			# One flag pole per goal; the flag climbs as the goal does.
			var progress: Array = d.get("progress", [])
			for i in mini(progress.size(), 5):
				var x := out * (1.35 + 0.36 * i)
				var up := 0.3 + 1.0 * clampf(float(progress[i]) / 100.0, 0.0, 1.0)
				Kit.add(at, Kit.cylinder(0.02, 0.025, 1.5, 6), Kit.WOOD, Vector3(x, 0.75, 0.6))
				Kit.add(at, Kit.rbox(Vector3(0.26, 0.18, 0.02), 0.008), [Kit.CORAL, Kit.MARIGOLD, Kit.JACARANDA][i % 3], Vector3(x + 0.13, up, 0.6))
				Kit.add(at, Kit.sphere(0.05, 8), Kit.MARIGOLD, Vector3(x, 1.52, 0.6))
		"calendar":
			for i in mini(int(d.week), 7):
				var p := Vector3(out * (1.35 + 0.34 * (i % 4)), 0.2, 0.2 + 0.45 * (i / 4))
				Kit.add(at, Kit.rbox(Vector3(0.28, 0.34, 0.06), 0.03), Color.WHITE, p)
				Kit.add(at, Kit.rbox(Vector3(0.28, 0.09, 0.07), 0.02), Kit.CORAL, p + Vector3(0, 0.15, 0))
		"timeline":
			# Stepping stones, one for each thing that happened.
			for i in mini(int(d.recent), 10):
				var p := Vector3(out * (1.35 + 0.34 * i), 0.07, 0.9 + 0.22 * sin(i * 1.3))
				var stone := Kit.add(at, Kit.cylinder(0.15, 0.17, 0.09, 12), Kit.MARIGOLD, p)
				stone.material_override = Kit.mat(Color("ffd45c"), 0.45)
		"notes":
			for i in mini(int(d.count), 8):
				var p := Vector3(out * (1.35 + 0.3 * (i % 3)), 0.06 + 0.07 * (i / 3), 0.45)
				Kit.add(at, Kit.rbox(Vector3(0.26, 0.06, 0.34), 0.01), Color("ffe08a") if i < int(d.pinned) else Color.WHITE, p, Vector3(0, i * 11, 0))
