## Places in town that open the rest of Zuri: the market stall (your business), the library (what
## Zuri remembers) and the noticeboard (who to say hello to). The post office in main.gd is the
## fourth, and opens your chats.
extends RefCounted

const Kit := preload("res://world/kit.gd")

static func market(parent: Node3D) -> Node3D:
	var n := Kit.node(parent)
	Kit.blob_shadow(n, 1.0, 0.18)
	Kit.add(n, Kit.rbox(Vector3(1.5, 0.55, 0.7), 0.08), Kit.WOOD.lightened(0.15), Vector3(0, 0.3, 0.05))
	Kit.add(n, Kit.rbox(Vector3(1.62, 0.09, 0.82), 0.03), Kit.PLASTER, Vector3(0, 0.62, 0.05))
	for x in [-0.72, 0.72]:
		Kit.add(n, Kit.cylinder(0.04, 0.04, 1.5, 8), Kit.WOOD, Vector3(x, 0.75, -0.24))
	for i in 6:
		var colour: Color = Kit.CORAL if i % 2 == 0 else Color.WHITE
		Kit.add(n, Kit.rbox(Vector3(0.28, 0.08, 0.95), 0.03), colour, Vector3(-0.7 + i * 0.28, 1.5, 0.02), Vector3(16, 0, 0))
		Kit.add(n, Kit.sphere(0.11, 10), colour, Vector3(-0.7 + i * 0.28, 1.34, 0.49), Vector3.ZERO, Vector3(1.2, 0.8, 0.5))
	# Fruit on the counter.
	var fruit := [Kit.MARIGOLD, Kit.CORAL, Color("7fbf4d")]
	for i in 12:
		Kit.add(n, Kit.sphere(0.1, 8), fruit[(i / 4) % 3], Vector3(-0.58 + (i % 4) * 0.13 + (i / 4) * 0.39, 0.74 + (i % 2) * 0.03, 0.14 - (i % 3) * 0.1))
	return n

static func library(parent: Node3D) -> Node3D:
	var n := Kit.node(parent)
	Kit.blob_shadow(n, 1.1, 0.18)
	Kit.add(n, Kit.rbox(Vector3(1.66, 0.14, 1.26), 0.05), Kit.STONE, Vector3(0, 0.07, 0))
	Kit.add(n, Kit.rbox(Vector3(1.5, 1.05, 1.1), 0.1), Color("dbe4f7"), Vector3(0, 0.62, 0))
	for x in [-0.6, -0.22, 0.22, 0.6]:
		Kit.add(n, Kit.cylinder(0.055, 0.07, 1.0, 10), Color.WHITE, Vector3(x, 0.62, 0.66))
	Kit.add(n, Kit.rbox(Vector3(1.68, 0.14, 1.42), 0.05), Color.WHITE, Vector3(0, 1.2, 0.05))
	Kit.add(n, Kit.gable(1.62, 0.55, 1.3), Color("4355b9"), Vector3(0, 1.54, 0.05))
	Kit.add(n, Kit.rbox(Vector3(0.36, 0.62, 0.06), 0.04), Color("2c3a80"), Vector3(0, 0.45, 0.56))
	# An open book over the door.
	for side in [-1.0, 1.0]:
		Kit.add(n, Kit.rbox(Vector3(0.24, 0.17, 0.03), 0.01), Kit.MARIGOLD, Vector3(side * 0.12, 1.45, 0.72), Vector3(0, side * -20.0, side * 6.0))
	return n

static func noticeboard(parent: Node3D) -> Node3D:
	var n := Kit.node(parent)
	Kit.blob_shadow(n, 0.6, 0.16)
	for x in [-0.46, 0.46]:
		Kit.add(n, Kit.cylinder(0.05, 0.06, 1.15, 8), Kit.WOOD.darkened(0.15), Vector3(x, 0.57, 0))
	Kit.add(n, Kit.rbox(Vector3(1.08, 0.66, 0.1), 0.04), Kit.WOOD.lightened(0.1), Vector3(0, 0.82, 0))
	Kit.add(n, Kit.gable(1.2, 0.2, 0.24), Kit.EMERALD, Vector3(0, 1.25, 0))
	var notes := [[-0.3, 0.9, 8.0, Color.WHITE], [0.02, 0.76, -6.0, Color("ffe08a")], [0.33, 0.9, 5.0, Color("ffc4b8")], [-0.24, 0.66, -4.0, Color("cdeadd")]]
	for note in notes:
		Kit.add(n, Kit.rbox(Vector3(0.26, 0.21, 0.02), 0.01), note[3], Vector3(note[0], note[1], 0.065), Vector3(0, 0, note[2]))
		Kit.add(n, Kit.sphere(0.028, 6), Kit.CORAL, Vector3(note[0], note[1] + 0.075, 0.085))
	return n
