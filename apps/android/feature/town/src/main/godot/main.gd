## Zuri Town: the people in your life, as neighbours. This script runs the game: it lays out the
## town from a snapshot, moves you and the camera, and turns a sent reply into a small celebration.
extends Node3D

const Kit := preload("res://world/kit.gd")
const Island := preload("res://world/island.gd")
const House := preload("res://world/house.gd")
const Props := preload("res://world/props.gd")
const Places := preload("res://world/places.gd")
const Scenery := preload("res://world/scenery.gd")
const Treasures := preload("res://world/treasures.gd")
const Business := preload("res://world/business.gd")
const Life := preload("res://world/life.gd")
const Grove := preload("res://world/grove.gd")
const Folk := preload("res://actors/folk.gd")
const Critters := preload("res://actors/critters.gd")
const Courier := preload("res://actors/courier.gd")
const Synth := preload("res://audio/synth.gd")
const Hud := preload("res://ui/hud.gd")
const Bridge := preload("res://bridge.gd")

enum State { OVERVIEW, APPROACH, VISIT, DELIVERING, FESTIVAL }

## Where neighbours live, nearest your door first. Each faces the street below it.
const SLOTS := [
	Vector3(-3.05, 0, 3.9), Vector3(3.05, 0, 3.9), Vector3(-3.05, 0, -1.7), Vector3(3.05, 0, -1.7),
	Vector3(-3.05, 0, -7.3), Vector3(3.05, 0, -7.3), Vector3(0, 0, -9.7),
]
const STREETS := [-5.6, 0.0, 5.6, 8.6]
const HOME := Vector3(-3.2, 0, 7.15)
const POST := Vector3(3.2, 0, 7.15)
const NEIGHBOUR_COLOURS := ["e85d45", "2f7fc1", "8a5bd1", "e08a00", "d2457f", "2e8b63", "4355b9", "c2410c"]
## Places that open the rest of Zuri: the sign's words and how tall each stands. The islands add theirs.
const TOWN_PLACES := {
	"chats": {"name": "Post office", "opens": "your chats", "height": 2.7},
	"studio": {"name": "Market", "opens": "your business studio", "height": 1.75},
	"memory": {"name": "Library", "opens": "your memories", "height": 2.0},
	"nudges": {"name": "Noticeboard", "opens": "your nudges", "height": 1.5},
}
const FOV := 24.0
const PITCH_OVERVIEW := 50.0
const PITCH_VISIT := 45.0
const DIST_OVERVIEW := 27.5
const DIST_VISIT := 14.0
## Walking the town: a wider lens, low enough to see the sea and sky over the roofs.
const FOV_WALK := 36.0
const PITCH_WALK := 26.5
const DIST_WALK := 13.0
## Signs further than this from you stay hidden while walking, unless someone is waiting.
const SIGN_REACH := 6.5
const WALK_SPEED := 3.4
## Where you can walk in town, seen from above. Each island adds its own ground.
const TOWN_GROUND := Rect2(-6.1, -10.0, 12.2, 20.0)
const RUN_SPEED := 4.8

var state: State = State.OVERVIEW
var island: Island
var props: Props
var critters: Critters
var courier: Courier
var synth: Synth
var hud: Hud
var bridge: Bridge
var player: Folk
var camera: Camera3D

## id -> {data, house, folk, tag, slot, state}
var people := {}
var order: Array[String] = []
var doors: Array = []
var done := {}
var visiting := ""

var _cam_target := Vector3(0, 0, 1.0)
var _cam_dist := 36.0
var _cam_pitch := 58.0
var _pan := Vector2.ZERO
var _zoom := 1.0
var _press := Vector2.ZERO
var _pressed := false
var _dragging := false
var _touches := {}
var _pinching := false
var _route: Array[Vector3] = []
var _approach_time := 0.0
var _step_time := 0.0
var _chirp_time := 4.0
var _celebrated := false
var _config := ConfigFile.new()
var _generation := 0
var _got_snapshot := false
var _own_houses: Array[House] = []
## kind -> {node, tag}
var places := {}
var _leaving_for := ""
var scenery: Scenery
var treasures: Treasures
## The bird's-eye view of the whole town, instead of walking in it.
var map_view := false
var _stick := Vector2.ZERO
var _still_for := 10.0
var districts: Array = []
var figures := {}
## kind -> what its sign says and opens.
var about := {}
var _by_shop := ""
## The island you're on, or null in town.
var _greeted: Node3D

func _ready() -> void:
	_config.load("user://town.cfg")
	island = Island.new()
	add_child(island)
	island.build()
	props = Props.new()
	add_child(props)
	props.build()
	critters = Critters.new()
	add_child(critters)
	critters.build()
	scenery = Scenery.new()
	add_child(scenery)
	scenery.build(island.environment)
	treasures = Treasures.new()
	add_child(treasures)
	treasures.build()
	treasures.found.connect(_on_star)
	_own_places()
	about = TOWN_PLACES.duplicate()
	for script in [Business, Life, Grove]:
		var district: Node3D = script.new()
		add_child(district)
		district.build()
		districts.append(district)
		for kind in district.shops:
			about[kind] = district.shops[kind].duplicate()
			about[kind]["height"] = 4.6 if kind == "tree" else 3.4 if district.shops[kind].get("style", "") in ["crane", "tower"] else 2.5
			places[kind] = {"node": district.buildings[kind]}
	camera = Camera3D.new()
	camera.keep_aspect = Camera3D.KEEP_WIDTH
	camera.fov = FOV
	camera.far = 260.0
	add_child(camera)
	synth = Synth.new()
	add_child(synth)
	synth.build()
	synth.set_enabled(_config.get_value("town", "sound", true))
	hud = Hud.new()
	add_child(hud)
	hud.set_sound(synth.enabled)
	hud.back_pressed.connect(_leave)
	hud.sound_pressed.connect(_toggle_sound)
	hud.next_pressed.connect(_on_pip_button)
	hud.tag_pressed.connect(visit)
	hud.sheet.close_pressed.connect(_end_visit)
	hud.sheet.send_pressed.connect(_send)
	hud.sheet.chat_pressed.connect(_open_chat)
	hud.sheet.later_pressed.connect(_later)
	hud.sheet.picked.connect(func(): _feedback("select", "tick"))
	hud.map_pressed.connect(toggle_map)
	hud.hop_pressed.connect(hop)
	hud.set_stars(0, treasures.total())
	bridge = Bridge.new()
	add_child(bridge)
	bridge.snapshot.connect(apply)
	bridge.drafts.connect(_on_drafts)
	bridge.send_result.connect(_on_send_result)
	bridge.business.connect(_on_business)
	for kind in places:
		var tag := hud.make_place_tag(kind)
		tag.setup(kind, about[kind].name, "place")
		places[kind].tag = tag
	hud.place_pressed.connect(go_to)
	_apply_light(Time.get_datetime_dict_from_system().hour)
	hud.say("Waking the town up…")
	bridge.start()
	var start := ["studio", "life", "grove"].find(bridge.start_at())
	if start >= 0:
		player.position = districts[start].centre + Vector3(0, 0, 1.8 if start == 2 else 3.6)
		_cam_target = player.position
		_greeted = districts[start]
	bridge.request_business()
	_update_camera(10.0)
	for arg in OS.get_cmdline_user_args():
		if arg.begins_with("--tour=") and OS.is_debug_build():
			add_child(load(arg.trim_prefix("--tour=")).new())

func _own_places() -> void:
	var home := House.new()
	add_child(home)
	home.position = HOME
	home.build(1, Kit.EMERALD, 2, 0)
	home.set_bloom(1.0)
	_own_houses.append(home)
	_flag(HOME + Vector3(-1.25, 0, 0.2))
	var post := House.new()
	add_child(post)
	post.position = POST
	post.build(2, Kit.MARIGOLD, 1, 1)
	post.set_bloom(0.8)
	_own_houses.append(post)
	var sign_board := Kit.node(self, POST + Vector3(-0.42, 1.32, 0.95))
	Kit.add(sign_board, Kit.rbox(Vector3(0.62, 0.4, 0.08), 0.05), Color.WHITE)
	Kit.add(sign_board, Kit.rbox(Vector3(0.4, 0.25, 0.02), 0.01), Kit.CORAL, Vector3(0, 0, 0.05))
	Kit.add(sign_board, Kit.rbox(Vector3(0.24, 0.03, 0.02), 0.008), Color.WHITE, Vector3(-0.07, 0.01, 0.065), Vector3(0, 0, -30))
	Kit.add(sign_board, Kit.rbox(Vector3(0.24, 0.03, 0.02), 0.008), Color.WHITE, Vector3(0.07, 0.01, 0.065), Vector3(0, 0, 30))
	places["chats"] = {"node": post}
	var market := Places.market(self)
	market.position = Vector3(-1.55, 0, 2.7)
	market.rotation.y = 0.14
	places["studio"] = {"node": market}
	var library := Places.library(self)
	library.position = Vector3(-1.55, 0, -3.0)
	library.rotation.y = 0.14
	places["memory"] = {"node": library}
	var board := Places.noticeboard(self)
	board.position = Vector3(1.45, 0, 2.7)
	board.rotation.y = -0.16
	places["nudges"] = {"node": board}
	courier = Courier.new()
	add_child(courier)
	courier.build()
	courier.home = Vector3(4.55, 0, 8.55)
	courier.position = courier.home
	courier.rotation.y = -0.6
	courier.delivered.connect(_on_delivered)
	player = Folk.new()
	add_child(player)
	player.build(99, Kit.MARIGOLD, 2)
	player.scale = Vector3.ONE * 1.12
	player.position = Vector3(-1.2, 0, 8.6)
	player.arrived.connect(_next_waypoint)

func _flag(at: Vector3) -> void:
	var pole := Kit.node(self, at)
	Kit.add(pole, Kit.cylinder(0.035, 0.045, 2.1, 8), Kit.PLASTER, Vector3(0, 1.05, 0))
	Kit.add(pole, Kit.rbox(Vector3(0.62, 0.38, 0.05), 0.02), Kit.EMERALD, Vector3(0.34, 1.86, 0))
	Kit.add(pole, Kit.sphere(0.09, 10), Kit.MARIGOLD, Vector3(0.34, 1.86, 0.04))
	Kit.add(pole, Kit.sphere(0.07, 8), Kit.MARIGOLD, Vector3(0, 2.14, 0))

# ── Data ─────────────────────────────────────────────────────────────────────
func apply(data: Dictionary) -> void:
	var first := not _got_snapshot
	_got_snapshot = true
	_apply_light(int(data.get("hour", 12)))
	hud.set_greeting(String(data.get("title", "Hello")), String(data.get("subtitle", "Zuri Town")))
	doors = data.get("doors", [])
	for id in data.get("done", []):
		done[id] = true
	var newcomers: Array[String] = []
	var present := {}
	for raw in data.get("people", []):
		var info: Dictionary = raw
		var id := String(info.id)
		present[id] = true
		if not people.has(id):
			if order.size() >= SLOTS.size() and not _make_room(data):
				continue
			_move_in(id, info)
			newcomers.append(id)
		_update_person(id, info)
	for id in people.keys():
		if not present.has(id) and id != visiting:
			_move_out(id)
	if state != State.DELIVERING:
		props.set_garden(int(data.get("garden", 0)))
	_apply_glow(false)
	_refresh_doors()
	if first:
		_celebrated = _all_done()
		_intro()
	elif _all_done() and not _celebrated and state == State.OVERVIEW:
		_festival()
	elif not newcomers.is_empty() and state == State.OVERVIEW:
		_feedback("chirp", "")
		_say_next()
	elif state == State.OVERVIEW:
		_say_next()

func _make_room(data: Dictionary) -> bool:
	var wanted := {}
	for raw in data.get("people", []):
		wanted[String(raw.id)] = true
	for id in order:
		if not wanted.has(id) and id != visiting:
			_move_out(id)
			return true
	return false

func _move_in(id: String, info: Dictionary) -> void:
	var slot := 0
	var taken := {}
	var colours := {}
	for other in people.values():
		taken[other.slot] = true
		colours[other.colour] = true
	while taken.has(slot):
		slot += 1
	var seed_value := absi(id.hash())
	var pick := seed_value % NEIGHBOUR_COLOURS.size()
	for i in NEIGHBOUR_COLOURS.size():
		if not colours.has(NEIGHBOUR_COLOURS[(pick + i) % NEIGHBOUR_COLOURS.size()]):
			pick = (pick + i) % NEIGHBOUR_COLOURS.size()
			break
	var colour: String = NEIGHBOUR_COLOURS[pick]
	var house := House.new()
	add_child(house)
	house.position = SLOTS[slot]
	house.rotation.y = -0.1 * signf(SLOTS[slot].x)
	house.build(seed_value, Color(colour), int(info.get("floors", 1)))
	var folk := Folk.new()
	add_child(folk)
	folk.build(seed_value, Color(colour))
	folk.global_position = house.porch()
	people[id] = {"data": info, "house": house, "folk": folk, "tag": hud.make_tag(id), "slot": slot, "colour": colour, "state": ""}
	order.append(id)

func _move_out(id: String) -> void:
	var p: Dictionary = people[id]
	p.house.queue_free()
	p.folk.queue_free()
	p.tag.queue_free()
	people.erase(id)
	order.erase(id)

func _update_person(id: String, info: Dictionary) -> void:
	var p: Dictionary = people[id]
	p.data = info.duplicate()
	p.data["color"] = p.colour
	var now := String(info.get("state", "fine"))
	if done.has(id) and now != "waiting":
		now = "done"
	elif now == "waiting" and not doors.has(id):
		done.erase(id)
	p.state = now
	p.tag.setup(id, String(info.name), now)
	p.house.set_lit(now == "waiting" or now == "promise")
	if id != visiting:
		_rest(p)

func _rest(p: Dictionary) -> void:
	var folk: Folk = p.folk
	folk.set_sleeping(p.state == "quiet")
	if p.state == "waiting" or p.state == "promise":
		folk.mood = Folk.Mood.WAVE
	folk.rotation.y = 0.0

# ── Mood of the day ──────────────────────────────────────────────────────────
func _apply_light(hour: int) -> void:
	var mood := Island.mood_for_hour(hour)
	if island.mood_name != mood or hud != null:
		island.set_mood(mood)
		scenery.set_mood(mood)
	props.set_lamps(mood == "night" or mood == "evening" or _all_done())

func _progress() -> float:
	if doors.is_empty():
		return 0.5
	return float(_done_doors()) / float(doors.size())

func _done_doors() -> int:
	var n := 0
	for id in doors:
		if done.has(id):
			n += 1
	return n

func _all_done() -> bool:
	return not doors.is_empty() and _done_doors() == doors.size()

func _apply_glow(animate: bool) -> void:
	var glow := _progress()
	for p in people.values():
		var bloom := 0.7 + glow * 0.3
		match p.state:
			"done":
				bloom = 1.0
			"waiting", "promise":
				bloom = 0.55
			"quiet":
				bloom = 0.05
		p.house.set_bloom(bloom, animate)
	props.set_flow(glow)
	props.set_bunting(not doors.is_empty() and glow >= 0.6)

func _refresh_doors() -> void:
	hud.set_doors(_done_doors(), doors.size())

func _next_door() -> String:
	for id in doors:
		if not done.has(id) and people.has(id):
			return id
	return ""

func _first_name(id: String) -> String:
	var data: Dictionary = people[id].data
	return String(data.get("short", String(data.name).split(" ")[0]))

func _say_next() -> void:
	if district() != null:
		_say_district()
		return
	var next := _next_door()
	if people.is_empty():
		hud.say("Your town is quiet for now. When people write to you, they'll move in.")
	elif next != "":
		var line := String(people[next].data.get("line", people[next].data.get("why", "")))
		hud.say(line, "Walk to %s" % _first_name(next))
	elif _all_done():
		hud.say("Every door's open. Have a wander; the goat would love some attention.")
	else:
		hud.say("Everyone's looked after. Tap a house if you'd like to say hello anyway.")

func _intro() -> void:
	_cam_dist = 40.0
	_cam_pitch = 64.0
	_say_next()
	if not _config.get_value("town", "met_pip", false) and _next_door() != "":
		hud.say("Hello, I'm Pip! Drag your thumb to walk, or let me take you to someone who's waiting.", "Take me there")
		_config.set_value("town", "met_pip", true)
		_config.save("user://town.cfg")
	synth.play("chirp")

# ── The islands ──────────────────────────────────────────────────────────────
func district(at: Variant = null) -> Node3D:
	var p: Vector3 = player.position if at == null else at
	for d in districts:
		if d.holds(p):
			return d
	return null

func on_bay() -> bool:
	return district() == districts[0]

func _on_business(data: Dictionary) -> void:
	if data.is_empty():
		return
	figures = data
	for d in districts:
		d.show_data(data)
		for kind in d.shops:
			places[kind].tag.setup(kind, d.sign_text(kind, data), "place")
	if district() != null:
		_say_district()

func _say_district() -> void:
	var here := district()
	if _by_shop != "":
		hud.say(here.story(_by_shop, figures), "Open %s" % about[_by_shop].name.to_lower())
	else:
		hud.say(here.welcome(figures))

## Notices which building you're standing by, and when you cross a bridge.
func _watch_districts() -> void:
	if state != State.OVERVIEW:
		return
	var here := district()
	var near := ""
	if here != null:
		var best := 2.5
		for kind in here.shops:
			var d: float = player.position.distance_to(places[kind].node.position + Vector3(0, 0, 1.2))
			if d < best:
				best = d
				near = kind
	if here != _greeted:
		_greeted = here
		_by_shop = near
		bridge.request_business()
		_say_next()
	elif near != _by_shop:
		_by_shop = near
		_say_next()

func _on_pip_button() -> void:
	if district() == null:
		_visit_next()
	elif _by_shop != "":
		go_to(_by_shop)

## The nearest spot you can stand on.
func _walkable(p: Vector3) -> Vector3:
	var ground: Array[Rect2] = [TOWN_GROUND]
	for d in districts:
		ground.append_array(d.ground())
	var best := p
	var best_d := INF
	for r in ground:
		var q := Vector3(clampf(p.x, r.position.x, r.end.x), p.y, clampf(p.z, r.position.y, r.end.y))
		if p.distance_to(q) < best_d:
			best_d = p.distance_to(q)
			best = q
	return best

## The bridge ends to pass through on the way from one island (or town) to another.
func _crossing(from: Vector3, to: Vector3) -> Array[Vector3]:
	var here := district(from)
	var there := district(to)
	var ends: Array[Vector3] = []
	if here == there:
		return ends
	if here != null:
		ends.append_array([here.far_end, here.town_end])
	if there != null:
		ends.append_array([there.town_end, there.far_end])
	return ends

# ── Visiting ─────────────────────────────────────────────────────────────────
func _visit_next() -> void:
	var next := _next_door()
	if next != "":
		visit(next)

func visit(id: String) -> void:
	if not people.has(id) or state == State.DELIVERING or state == State.FESTIVAL:
		return
	if state == State.VISIT:
		if visiting == id:
			return
		_leave_house()
	_let_go()
	visiting = id
	state = State.APPROACH
	_approach_time = 0.0
	_pan = Vector2.ZERO
	hud.show_chrome(false)
	_feedback("open", "tick")
	var house: House = people[id].house
	house.bounce()
	if district() != null:
		# Home across the water: start from the town end of the bridge.
		player.position = district().town_end
	_route = _route_to(player.position, house.doorstep())
	player.walk_speed = 8.0
	_next_waypoint()

func _street_for(z: float) -> float:
	var best: float = STREETS[-1]
	for s in STREETS:
		if s >= z - 0.4 and s - z < best - z:
			best = s
	return best

func _route_to(from: Vector3, door: Vector3) -> Array[Vector3]:
	var route: Array[Vector3] = []
	if from.distance_to(door) > 3.0:
		var out := _street_for(from.z)
		var into := _street_for(door.z)
		for point in [Vector3(from.x, 0, out), Vector3(0, 0, out), Vector3(0, 0, into), Vector3(door.x, 0, into)]:
			if route.is_empty() or route[-1].distance_to(point) > 0.3:
				route.append(point)
	route.append(Vector3(door.x, 0, door.z))
	return route

func _next_waypoint() -> void:
	if not _route.is_empty():
		player.walk_to(_route.pop_front())
	elif state == State.APPROACH:
		_arrive()

func _arrive() -> void:
	if not people.has(visiting):
		state = State.OVERVIEW
		return
	state = State.VISIT
	player.stop()
	var p: Dictionary = people[visiting]
	var folk: Folk = p.folk
	folk.set_sleeping(false)
	folk.face(player.position)
	folk.mood = Folk.Mood.IDLE
	player.face(folk.position)
	hud.sheet.open(p.data)
	bridge.request_drafts(visiting)

func _on_drafts(id: String, result: Dictionary) -> void:
	if state == State.VISIT and id == visiting:
		hud.sheet.show_drafts(result.get("options", []), result.get("sendable", false), String(result.get("note", "")))

func _leave_house() -> void:
	if people.has(visiting):
		_rest(people[visiting])
	hud.sheet.shut()
	visiting = ""

func _end_visit() -> void:
	_route.clear()
	player.stop()
	player.walk_speed = WALK_SPEED
	_leave_house()
	state = State.OVERVIEW
	hud.show_chrome(true)
	_say_next()
	_feedback("tap", "")

func _open_chat(id: String, text: String) -> void:
	if bridge.is_sample():
		hud.stamp("Preview", "In the app this opens the conversation.", 1.6)
		return
	bridge.open_chat(id, text)

func _later(id: String) -> void:
	bridge.later(id)
	doors.erase(id)
	_refresh_doors()
	_apply_glow(true)
	_end_visit()

# ── Sending ──────────────────────────────────────────────────────────────────
func _send(id: String, text: String) -> void:
	hud.sheet.sending()
	_feedback("tap", "tick")
	bridge.send(id, text)

func _on_send_result(id: String, ok: bool, message: String) -> void:
	if not people.has(id):
		return
	if not ok:
		if visiting == id:
			hud.sheet.failed(message if message != "" else "That didn't send. You can reply in the chat instead.")
			_feedback("soft", "warn")
		return
	visiting = id
	state = State.DELIVERING
	_generation += 1
	hud.sheet.shut()
	hud.show_chrome(false)
	courier.deliver_to(people[id].house.doorstep())
	_feedback("send", "tick")
	synth.play("bell")

func _on_delivered() -> void:
	var id := visiting
	if not people.has(id):
		_after_delivery()
		return
	var p: Dictionary = people[id]
	var generation := _generation
	done[id] = true
	p.state = "done"
	p.tag.setup(id, String(p.data.name), "done")
	p.house.set_lit(false)
	p.house.bounce()
	p.folk.set_sleeping(false)
	p.folk.face(courier.position)
	p.folk.cheer(2.6)
	player.cheer(1.4)
	props.burst(p.folk.position + Vector3(0, 1.0, 0), Color(p.colour), 46, 3.6)
	props.burst(p.folk.position + Vector3(0, 1.0, 0), Kit.MARIGOLD, 30, 3.0)
	var at := camera.unproject_position(p.folk.position + Vector3(0, 1.1, 0))
	hud.confetti.pop(at, 60)
	hud.confetti.hearts(at, 9)
	_feedback("yay", "success")
	hud.stamp("Sent!", "Your words are on their way to %s." % _first_name(id), 1.9)
	await get_tree().create_timer(2.2).timeout
	if generation != _generation:
		return
	# Home to plant a flower for it.
	_pan = Vector2.ZERO
	visiting = ""
	courier.go_home()
	await get_tree().create_timer(0.7).timeout
	var spot: Vector3 = props.plant()
	props.burst(spot + Vector3(0, 0.4, 0), Color.WHITE, 18, 1.6, 0.07)
	_feedback("select", "tick")
	_apply_glow(true)
	_refresh_doors()
	await get_tree().create_timer(1.3).timeout
	if generation == _generation:
		_after_delivery()

func _after_delivery() -> void:
	visiting = ""
	player.walk_speed = 3.4
	if _all_done() and not _celebrated:
		_festival()
		return
	state = State.OVERVIEW
	hud.show_chrome(true)
	_say_next()

func _festival() -> void:
	_celebrated = true
	state = State.FESTIVAL
	_pan = Vector2.ZERO
	_apply_glow(true)
	props.set_bunting(true)
	props.set_lamps(true)
	props.set_flow(1.0)
	for p in people.values():
		p.folk.set_sleeping(false)
		p.folk.cheer(6.5)
	player.cheer(6.5)
	critters.poke_goat()
	critters.scare(Vector3.ZERO, 30.0)
	_feedback("festival", "success")
	hud.confetti.rain(170)
	hud.stamp("What a day!", "You opened every door. The whole town is glad.", 4.2)
	for i in 14:
		var at := Vector3(randf_range(-4.5, 4.5), randf_range(3.0, 5.0), randf_range(-7.0, 6.0))
		props.burst(at, Color(NEIGHBOUR_COLOURS[i % NEIGHBOUR_COLOURS.size()]), 56, 4.2, 0.14)
		if i % 3 == 0:
			synth.play("chirp", 0.8 + randf() * 0.5)
		await get_tree().create_timer(0.34).timeout
	await get_tree().create_timer(1.2).timeout
	state = State.OVERVIEW
	hud.show_chrome(true)
	_say_next()

# ── Camera and movement ──────────────────────────────────────────────────────
func _update_camera(delta: float) -> void:
	var target := Vector3(player.position.x, 1.1, player.position.z - 2.2)
	var dist := DIST_WALK / _zoom
	var pitch := PITCH_WALK
	var fov := FOV_WALK
	var rate := 3.2
	if map_view or state != State.OVERVIEW:
		fov = FOV
	if map_view:
		var middle: Vector3 = Vector3.ZERO if district() == null else district().centre
		target = Vector3(middle.x + clampf((player.position.x - middle.x) * 0.25, -0.5, 0.5) + _pan.x, 0, middle.z + clampf(player.position.z - middle.z - 7.0, -3.5, 1.0) + _pan.y)
		dist = DIST_OVERVIEW / _zoom
		pitch = PITCH_OVERVIEW
	match state:
		State.APPROACH, State.VISIT:
			if people.has(visiting):
				var h: Vector3 = people[visiting].house.position
				target = Vector3(h.x * 0.95, 0.6, h.z + 4.6)
				dist = DIST_VISIT
				pitch = PITCH_VISIT
				rate = 4.2
		State.DELIVERING:
			if visiting != "" and people.has(visiting):
				var h: Vector3 = people[visiting].house.position
				var ride := courier.position
				var near := clampf(1.0 - ride.distance_to(h) / 7.0, 0.0, 1.0)
				target = ride.lerp(h + Vector3(0, 0.5, 1.4), near)
				dist = lerpf(21.0, 15.0, near)
				pitch = lerpf(50.0, 45.0, near)
			else:
				target = props.garden_position() + Vector3(0.4, 0, -2.6)
				dist = 14.0
				pitch = 46.0
			rate = 3.6
		State.FESTIVAL:
			target = Vector3(0, 0.5, -0.5)
			dist = 34.0
			pitch = 46.0
			rate = 2.0
	var k := 1.0 - exp(-delta * rate)
	camera.fov = lerpf(camera.fov, fov, k)
	_cam_target = _cam_target.lerp(target, k)
	_cam_dist = lerpf(_cam_dist, dist, k)
	_cam_pitch = lerpf(_cam_pitch, pitch, k)
	var rad := deg_to_rad(_cam_pitch)
	camera.position = _cam_target + Vector3(0, sin(rad), cos(rad)) * _cam_dist
	camera.look_at(_cam_target)

func _process(delta: float) -> void:
	_walk_with_stick(delta)
	_update_camera(delta)
	scenery.follow(player.position)
	_watch_districts()
	treasures.collect(player.position)
	if critters.goat_friend != Vector3.INF:
		critters.goat_friend = player.position
	_keep_out_of_walls()
	critters.follow(player.position + (Vector3(-1.7, 0.2, 0.3) if state == State.VISIT else Vector3.ZERO), delta)
	if player.mood == Folk.Mood.WALK:
		_step_time -= delta
		if _step_time <= 0.0:
			_step_time = 0.27
			synth.play("step", randf_range(0.85, 1.2), -9.0)
		if critters.scare(player.position, 1.0) > 0:
			synth.play("chirp", randf_range(0.9, 1.2), -4.0)
		if props.ball.position.distance_to(player.position + Vector3(0, 0.18, 0)) < 0.45:
			props.kick(Vector3(sin(player.rotation.y), 0, cos(player.rotation.y)), 4.6)
			synth.play("kick")
	if state == State.APPROACH:
		_approach_time += delta
		if _approach_time > 1.7 and people.has(visiting):
			# Long way round: hop straight there.
			_route.clear()
			var door: Vector3 = people[visiting].house.doorstep()
			props.burst(player.position + Vector3(0, 0.4, 0), Color.WHITE, 16, 1.4, 0.09)
			player.position = Vector3(door.x, 0, door.z)
			props.burst(player.position + Vector3(0, 0.4, 0), Color.WHITE, 16, 1.4, 0.09)
			_arrive()
	_chirp_time -= delta
	if _chirp_time <= 0.0:
		_chirp_time = randf_range(6.0, 14.0)
		if island.mood_name != "night":
			synth.play("chirp", randf_range(0.8, 1.15), -12.0)
	_clear_view(delta)
	_place_tags(delta)

## Houses standing between the camera and the neighbour you're with duck out of the way.
func _clear_view(delta: float) -> void:
	var focus := Vector3.INF
	if (state == State.APPROACH or state == State.VISIT or state == State.DELIVERING) and people.has(visiting):
		focus = people[visiting].house.position
	var walking := state == State.OVERVIEW and not map_view
	if walking:
		focus = player.position
	var houses: Array = []
	houses.append_array(_own_houses)
	for p in people.values():
		houses.append(p.house)
	for d in districts:
		houses.append_array(d.buildings.values())
	for h in houses:
		var near := 0.6 if walking else 1.0
		var blocking: bool = focus != Vector3.INF and h.position.z > focus.z + near and h.position.z < focus.z + 7.5 and absf(h.position.x - focus.x) < 2.4
		h.scale.y = lerpf(h.scale.y, 0.05 if blocking else 1.0, minf(1.0, delta * 9.0))
		h.visible = h.scale.y > 0.16

func _keep_out_of_walls() -> void:
	if state != State.OVERVIEW or player.mood != Folk.Mood.WALK:
		return
	var boxes: Array[Vector3] = [HOME, POST]
	for p in people.values():
		boxes.append(p.house.position)
	var solid: Array = ["studio", "memory"]
	for d in districts:
		solid.append_array(d.shops.keys())
	for kind in solid:
		boxes.append(places[kind].node.position)
	for b in boxes:
		var dx := player.position.x - b.x
		var dz := player.position.z - b.z
		if absf(dx) < 1.25 and absf(dz) < 1.1:
			if 1.25 - absf(dx) < 1.1 - absf(dz):
				player.position.x = b.x + 1.25 * (1.0 if dx >= 0 else -1.0)
			else:
				player.position.z = b.z + 1.1 * (1.0 if dz >= 0 else -1.0)
	for tree in props.trees:
		var away := Vector2(player.position.x - tree.position.x, player.position.z - tree.position.z)
		if away.length() < 0.4:
			away = away.normalized() * 0.4
			player.position.x = tree.position.x + away.x
			player.position.z = tree.position.z + away.y
	var flat := Vector2(player.position.x, player.position.z)
	if flat.length() < 1.35:
		flat = flat.normalized() * 1.35
		player.position.x = flat.x
		player.position.z = flat.y

func _place_tags(delta: float) -> void:
	var view := hud.root.get_viewport_rect().size
	var bounds := hud.tag_bounds()
	var scale_to_ui := view / get_viewport().get_visible_rect().size
	for id in people:
		var p: Dictionary = people[id]
		var tag: Control = p.tag
		var show := state == State.OVERVIEW
		var waiting: bool = p.state == "waiting" or p.state == "promise"
		if show and district() != null:
			show = false
		elif show and not map_view:
			show = waiting or _close(p.house.position)
		tag.visible = show
		if not show:
			continue
		var anchor: Vector3 = p.house.position + Vector3(0, p.house.top_height + 0.35, 0)
		var at := camera.unproject_position(anchor) * scale_to_ui
		if camera.is_position_behind(anchor):
			at = Vector2(view.x * 0.5, bounds.y)
		var pos := at - Vector2(tag.size.x * 0.5, tag.size.y - tag.bob(delta))
		# Someone waiting off-screen keeps their sign at the edge so you can't miss them.
		var off := pos.y < bounds.x or pos.y + tag.size.y > bounds.y
		if off and p.state != "waiting" and p.state != "promise":
			tag.visible = false
			continue
		pos.x = clampf(pos.x, 24.0, view.x - tag.size.x - 24.0)
		pos.y = clampf(pos.y, bounds.x, bounds.y - tag.size.y)
		tag.position = pos
	var taken: Array[Rect2] = []
	for p in people.values():
		if p.tag.visible:
			taken.append(Rect2(p.tag.position, p.tag.size))
	for kind in places:
		var tag: Control = places[kind].tag
		# Decide first, assign once: hiding a button even for a moment cancels a press on it.
		var show: bool = state == State.OVERVIEW and (map_view or _close(places[kind].node.position))
		var spot: Variant = _place_spot(kind, tag.size, taken, bounds, view, scale_to_ui) if show else null
		tag.visible = spot != null
		if spot != null:
			tag.position = spot
			taken.append(Rect2(spot, tag.size))

func _close(at: Vector3) -> bool:
	return player.position.distance_to(at) < SIGN_REACH

## Above the roof if there's room, otherwise on the ground in front; null if neither is free.
## Neighbours' signs come first.
func _place_spot(kind: String, size: Vector2, taken: Array[Rect2], bounds: Vector2, view: Vector2, scale_to_ui: Vector2) -> Variant:
	var node: Node3D = places[kind].node
	for anchor in [Vector3(0, about[kind].height + 0.3, 0), Vector3(0, 0, 1.0)]:
		var at := camera.unproject_position(node.position + anchor) * scale_to_ui
		var pos := at - Vector2(size.x * 0.5, size.y if anchor.y > 0.0 else 0.0)
		if pos.y < bounds.x or pos.y + size.y > bounds.y or at.x <= 0.0 or at.x >= view.x:
			continue
		pos.x = clampf(pos.x, 24.0, view.x - size.x - 24.0)
		var area := Rect2(pos, size)
		if not taken.any(func(r): return area.intersects(r)):
			return pos
	return null

# ── Places ───────────────────────────────────────────────────────────────────
## Leaves the town for another part of Zuri.
func go_to(kind: String) -> void:
	if state != State.OVERVIEW or _leaving_for != "" or not places.has(kind):
		return
	_leaving_for = kind
	var node: Node3D = places[kind].node
	_route.clear()
	player.stop()
	player.face(node.position)
	_feedback("open", "tick")
	var tw := create_tween()
	tw.tween_property(node, "scale", Vector3(1.1, 0.88, 1.1), 0.09)
	tw.tween_property(node, "scale", Vector3.ONE, 0.45).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT)
	await get_tree().create_timer(0.35).timeout
	_leaving_for = ""
	if bridge.is_sample():
		hud.stamp("Preview", "In the app this opens %s." % about[kind].opens, 1.6)
		return
	bridge.open_place(about[kind].get("place", kind))

# ── Touch ────────────────────────────────────────────────────────────────────
func _unhandled_input(event: InputEvent) -> void:
	if event is InputEventScreenTouch:
		if event.pressed:
			_touches[event.index] = event.position
		else:
			_touches.erase(event.index)
		if _touches.size() >= 2 and not map_view:
			# While one thumb walks, a second tap hops.
			if event.pressed and state == State.OVERVIEW:
				hop()
		elif _touches.size() >= 2:
			_pinching = true
		elif _touches.is_empty():
			_pinching = false
		return
	if event is InputEventScreenDrag:
		if map_view and _touches.size() >= 2 and _touches.has(event.index) and state == State.OVERVIEW:
			var others: Array = _touches.keys().filter(func(k): return k != event.index)
			var other: Vector2 = _touches[others[0]]
			var before: float = other.distance_to(_touches[event.index])
			var after: float = other.distance_to(event.position)
			if before > 10.0:
				_zoom = clampf(_zoom * after / before, 0.72, 1.6)
		if _touches.has(event.index):
			_touches[event.index] = event.position
		return
	if event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT:
		if event.pressed:
			_pressed = true
			_dragging = false
			_press = event.position
		else:
			if _pressed and not _dragging and not _pinching:
				tap(event.position)
			_let_go()
	elif event is InputEventMouseMotion and _pressed and state == State.OVERVIEW and not _pinching:
		if not _dragging and event.position.distance_to(_press) > 28.0:
			_dragging = true
		if _dragging and not map_view:
			_stick = hud.stick.push(_press, event.position)
			_route.clear()
		elif _dragging:
			var per_pixel := _cam_dist * 2.0 * tan(deg_to_rad(FOV * 0.5)) / get_viewport().get_visible_rect().size.x
			_pan.x = clampf(_pan.x - event.relative.x * per_pixel, -4.0, 4.0)
			_pan.y = clampf(_pan.y - event.relative.y * per_pixel / sin(deg_to_rad(_cam_pitch)), -9.0, 7.0)

func _near(at: Vector2, world: Vector3, radius: float) -> bool:
	if camera.is_position_behind(world):
		return false
	var centre := camera.unproject_position(world)
	var edge := camera.unproject_position(world + camera.global_transform.basis.x * radius)
	return at.distance_to(centre) < centre.distance_to(edge)

func _let_go() -> void:
	_pressed = false
	if _stick != Vector2.ZERO:
		player.stop()
		player.walk_speed = WALK_SPEED
	_stick = Vector2.ZERO
	hud.stick.rest()

## Walks while the stick is held. Pip's card tucks away so you can see where you're going.
func _walk_with_stick(delta: float) -> void:
	var held := _stick.length() > 0.12 and state == State.OVERVIEW
	_still_for = 0.0 if held else _still_for + delta
	if state == State.OVERVIEW:
		hud.show_pip(_still_for > 0.9)
	if not held:
		return
	var direction := Vector3(_stick.x, 0, _stick.y).normalized()
	var ahead := player.position + direction * 0.6
	ahead = _walkable(ahead)
	player.walk_speed = lerpf(1.6, RUN_SPEED, clampf(_stick.length(), 0.0, 1.0))
	if ahead.distance_to(player.position) > 0.1:
		player.walk_to(ahead)

func hop() -> void:
	if state == State.OVERVIEW and player.hop():
		_feedback("tap", "tick")

func toggle_map() -> void:
	if state != State.OVERVIEW:
		return
	map_view = not map_view
	_pan = Vector2.ZERO
	_zoom = 1.0
	_let_go()
	hud.set_map(map_view)
	_feedback("select", "tick")

func _on_star(count: int, total: int, at: Vector3) -> void:
	props.burst(at, Kit.MARIGOLD, 26, 2.2, 0.09)
	hud.set_stars(count, total)
	synth.play("chirp", 1.0 + count * 0.05)
	bridge.haptic("tick")
	if count == total:
		var middle := hud.root.get_viewport_rect().size * 0.5
		hud.confetti.rain(120)
		hud.confetti.hearts(middle, 8)
		hud.stamp("All found!", "Every star in town is yours.", 2.6)
		_feedback("festival", "success")

## A tap on the world: visit someone, play with something, or stroll there.
func tap(at: Vector2) -> void:
	if state == State.VISIT:
		_end_visit()
		return
	if state != State.OVERVIEW:
		return
	for id in people:
		var p: Dictionary = people[id]
		if _near(at, p.folk.position + Vector3(0, 0.5, 0), 0.75) or _near(at, p.house.position + Vector3(0, 1.1, 0), 1.25):
			visit(id)
			return
	for kind in places:
		var node: Node3D = places[kind].node
		if _near(at, node.position + Vector3(0, about[kind].height * 0.45, 0), 0.85):
			go_to(kind)
			return
	if _near(at, critters.pip.position, 0.55):
		_feedback("chirp", "tick")
		hud.confetti.hearts(at, 4)
		_say_next()
		return
	if _near(at, critters.goat.position + Vector3(0, 0.45, 0), 0.6):
		critters.poke_goat()
		critters.goat_friend = player.position
		hud.confetti.hearts(at, 5)
		_feedback("goat", "tick")
		return
	for c in critters.chickens:
		if _near(at, c.position + Vector3(0, 0.25, 0), 0.4):
			props.burst(c.position + Vector3(0, 0.4, 0), Color.WHITE, 20, 2.0, 0.09)
			_feedback("chirp", "tick")
			return
	if _near(at, props.ball.position, 0.5):
		var away := props.ball.position - player.position
		props.kick(away if away.length() > 0.2 else Vector3(0.3, 0, -1), 5.5)
		_feedback("kick", "tick")
		return
	for b in critters.birds:
		if _near(at, b.position + Vector3(0, 0.2, 0), 0.5):
			critters.scare(b.position, 2.0)
			_feedback("chirp", "")
			return
	if _near(at, Vector3(0, 0.8, 0), 1.05):
		props.splash()
		_feedback("splash", "tick")
		return
	for tree in props.trees:
		if _near(at, tree.position + Vector3(0, 1.3, 0), 0.8):
			props.shake(tree)
			_feedback("rustle", "tick")
			return
	var origin := camera.project_ray_origin(at)
	var dir := camera.project_ray_normal(at)
	if dir.y < -0.01:
		var spot := origin - dir * (origin.y / dir.y)
		spot = _walkable(spot)
		_route = _crossing(player.position, spot)
		_route.append(spot)
		_pan = Vector2.ZERO
		player.walk_speed = 3.4
		player.walk_to(_route.pop_front())
		_ripple(spot)
		synth.play("tap", 1.0, -8.0)

func _ripple(at: Vector3) -> void:
	var ring := Kit.add(self, Kit.torus(0.2, 0.28), Color(1, 1, 1, 0.9), Vector3(at.x, 0.08, at.z))
	ring.cast_shadow = GeometryInstance3D.SHADOW_CASTING_SETTING_OFF
	ring.scale = Vector3(0.3, 0.3, 0.3)
	var tw := create_tween()
	tw.tween_property(ring, "scale", Vector3(1.7, 0.2, 1.7), 0.45).set_trans(Tween.TRANS_CUBIC).set_ease(Tween.EASE_OUT)
	tw.tween_callback(ring.queue_free)

# ── Little things ────────────────────────────────────────────────────────────
func _feedback(sound: String, haptic: String) -> void:
	synth.play(sound)
	if haptic != "":
		bridge.haptic(haptic)

func _toggle_sound() -> void:
	synth.set_enabled(not synth.enabled)
	hud.set_sound(synth.enabled)
	_config.set_value("town", "sound", synth.enabled)
	_config.save("user://town.cfg")
	synth.play("tap")

func _leave() -> void:
	synth.play("tap")
	bridge.close()

func _notification(what: int) -> void:
	match what:
		NOTIFICATION_WM_GO_BACK_REQUEST:
			if state == State.VISIT or state == State.APPROACH:
				_end_visit()
			else:
				_leave()
		NOTIFICATION_APPLICATION_PAUSED:
			if synth:
				synth.set_paused(true)
		NOTIFICATION_APPLICATION_RESUMED:
			if synth:
				synth.set_paused(false)
