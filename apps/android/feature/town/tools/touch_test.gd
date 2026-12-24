extends Node
## Drives the town with real input events only, the way a thumb would, and checks what happened.
## Runs against the invented sample town. See run.sh.
var dir := "."
var town: Node
var failures := 0
func _ready():
	for arg in OS.get_cmdline_user_args():
		if arg.begins_with("--out="):
			dir = arg.trim_prefix("--out=")
	town = get_parent()
	_run()
func wait(s: float):
	await get_tree().create_timer(s).timeout
func shot(n: String):
	await RenderingServer.frame_post_draw
	get_viewport().get_texture().get_image().save_png(dir + "/" + n + ".png")
func expect(ok: bool, what: String):
	print(("PASS " if ok else "FAIL ") + what)
	if not ok:
		failures += 1
# Positions are in window pixels (540x1170), as touches arrive.
func button(at: Vector2, down: bool):
	var e := InputEventMouseButton.new()
	e.button_index = MOUSE_BUTTON_LEFT
	e.pressed = down
	e.position = at
	e.global_position = at
	Input.parse_input_event(e)
	await get_tree().process_frame
	await get_tree().process_frame
func click(at: Vector2):
	await button(at, true)
	await button(at, false)
func move(from: Vector2, to: Vector2):
	for i in 8:
		var m := InputEventMouseMotion.new()
		m.position = from.lerp(to, (i + 1) / 8.0)
		m.global_position = m.position
		m.relative = (to - from) / 8.0
		m.button_mask = MOUSE_BUTTON_MASK_LEFT
		Input.parse_input_event(m)
		await get_tree().process_frame
func to_window(view_point: Vector2) -> Vector2:
	return get_viewport().get_final_transform() * view_point
func on_screen(world: Vector3) -> Vector2:
	return to_window(town.camera.unproject_position(world))
func centre(c: Control) -> Vector2:
	return to_window(c.get_global_rect().get_center())
func find_button(root: Node, text: String) -> Button:
	if root is Button and root.text == text and root.is_visible_in_tree():
		return root
	for child in root.get_children():
		var found := find_button(child, text)
		if found:
			return found
	return null
func press(text: String) -> bool:
	var b := find_button(town.hud.root, text)
	if not b:
		return false
	await click(centre(b))
	return true
func _run():
	await wait(3.0)
	# Toys
	var p: Vector3 = town.player.position
	await click(on_screen(Vector3(1.4, 0, 5.6)))
	await wait(1.5)
	expect(town.player.position.distance_to(p) > 1.0, "tapping the ground walks you there")
	await shot("t1_walk")
	p = town.player.position
	await button(Vector2(270, 700), true)
	await move(Vector2(270, 700), Vector2(270, 600))
	await wait(1.2)
	await shot("t1_stick")
	await button(Vector2(270, 600), false)
	expect(town.player.position.z < p.z - 1.0 and town.state == 0, "dragging up walks you north without visiting")
	await wait(0.3)
	var rest: Vector3 = town.player.position
	await wait(0.8)
	expect(town.player.position.distance_to(rest) < 0.05, "letting go stops you")
	town.player.position = Vector3(0, 0, 7.4)
	await wait(0.6)
	expect(town.treasures.count > 0, "walking into a star picks it up")
	town.hop()
	await wait(0.15)
	expect(town.player._air > 0.2, "hop leaves the ground")
	await click(centre(town.hud.map_button))
	await wait(2.0)
	expect(town.map_view, "the map button shows the whole town")
	await shot("t1_map")
	var pan: Vector2 = town._pan
	await button(Vector2(270, 500), true)
	for i in 10:
		var m := InputEventMouseMotion.new()
		m.position = Vector2(270, 500 + i * 14)
		m.global_position = m.position
		m.relative = Vector2(0, 14)
		m.button_mask = MOUSE_BUTTON_MASK_LEFT
		Input.parse_input_event(m)
		await get_tree().process_frame
	await button(Vector2(270, 640), false)
	expect(town._pan != pan and town.state == 0, "dragging the map looks around without walking or visiting")
	town._pan = Vector2.ZERO
	await wait(1.5)
	await click(on_screen(Vector3(0, 0.6, 0)))
	await wait(0.4)
	await shot("t2_splash")
	# Visit by tapping a house's sign
	await click(centre(town.people["bwalya"].tag))
	await wait(2.6)
	expect(town.state == 2 and town.visiting == "bwalya", "tapping a sign visits that neighbour")
	await shot("t3_quiet_visit")
	expect(await press("✕"), "close button exists")
	await wait(1.2)
	expect(town.state == 0, "closing returns to the town")
	# Visit by tapping the character
	var t: Dictionary = town.people["thandiwe"]
	town.player.position = Vector3(-1.2, 0, 8.6)
	await wait(2.5)
	await click(on_screen(t.folk.position + Vector3(0, 0.5, 0)))
	await wait(2.8)
	expect(town.state == 2 and town.visiting == "thandiwe", "tapping a neighbour visits them")
	# Picking a different draft, then sending with the button
	var warm: Button
	for card in town.hud.sheet._drafts.get_children():
		if card is Button and String(card.get_meta("text")).begins_with("Wouldn't"):
			warm = card
	await click(centre(warm))
	expect(town.hud.sheet._selected.begins_with("Wouldn't"), "tapping a draft selects it")
	expect(await press("Send with the courier"), "send button exists")
	await wait(1.0)
	expect(town.state == 3, "sending starts the courier")
	while town.state != 0:
		await get_tree().process_frame
	expect(town.done.has("thandiwe"), "the door is marked done")
	# Not today
	await wait(0.5)
	expect(await press("Walk to Chanda"), "Pip offers the next door")
	await wait(2.8)
	var before: int = town.doors.size()
	expect(await press("Not today"), "not today exists")
	await wait(1.0)
	expect(town.doors.size() == before - 1 and town.state == 0, "not today drops that door")
	# A chat Zuri can't send to
	await click(centre(town.people["kalulu"].tag))
	await wait(2.8)
	expect(find_button(town.hud.root, "Copy and open the chat") != null, "an unsendable chat offers copy and open, not send")
	await shot("t4_unsendable")
	await press("Copy and open the chat")
	await wait(0.6)
	expect(town.state == 2 and not town.done.has("kalulu"), "nothing is celebrated without a send")
	town.notification(NOTIFICATION_WM_GO_BACK_REQUEST)
	await wait(1.0)
	expect(town.state == 0, "Android back closes the visit")
	# A failed send
	town.visit("mum")
	await wait(2.8)
	town._on_send_result("mum", false, "")
	await wait(0.8)
	expect(town.state == 2 and not town.done.has("mum"), "a failed send stays put and says so")
	await shot("t5_failed")
	# A place in town
	town._end_visit()
	town.player.position = Vector3(-1.2, 0, 8.6)
	town._pan = Vector2.ZERO
	await wait(3.0)
	await shot("t6_places")
	var board: Control = town.places["nudges"].tag
	expect(board.visible, "the noticeboard has a sign")
	await click(centre(board))
	await wait(0.9)
	expect(town.state == 0 and town.hud._stamp.visible and town.hud._stamp_line.text.ends_with("your nudges."), "tapping a place's sign opens it")
	# Business Bay, over the bridge
	town.hud._stamp.visible = false
	if town.map_view:
		town.toggle_map()
	town.player.position = Vector3(5.0, 0, 0)
	await wait(2.0)
	await button(Vector2(270, 700), true)
	await move(Vector2(270, 700), Vector2(390, 700))
	await wait(1.5)
	await shot("t7_bridge")
	await wait(1.4)
	await button(Vector2(390, 700), false)
	expect(town.on_bay(), "walking east crosses the bridge to Business Bay")
	await wait(1.5)
	await shot("t8_bay")
	town.player.position = Vector3(18.1, 0, 4.4)
	await wait(2.5)
	await shot("t9_shop")
	expect(town.hud._pip_line.text.begins_with("In the catalog: 38"), "standing by a shop tells its story")
	expect(await press("Open catalog"), "the shop offers to open")
	await wait(0.9)
	expect(town.hud._stamp_line.text.ends_with("your catalog."), "opening a shop opens that part of the app")
	await click(centre(town.hud.map_button))
	await wait(2.0)
	await shot("t10_bay_map")
	# The other two islands: walk onto each, then stand at a building.
	if town.map_view:
		town.toggle_map()
	town.player.position = Vector3(-5.0, 0, 0)
	await wait(2.0)
	await button(Vector2(270, 700), true)
	await move(Vector2(270, 700), Vector2(150, 700))
	await wait(1.5)
	await shot("t11_west_bridge")
	await wait(1.6)
	await button(Vector2(150, 700), false)
	expect(town.district() == town.districts[1], "walking west crosses to Life Hills")
	await wait(1.5)
	await shot("t12_hills")
	town.player.position = Vector3(-24.6, 0, -1.6)
	await wait(2.5)
	await shot("t13_goals")
	expect(town.hud._pip_line.text.begins_with("Goals under way: 3"), "a hill house tells its story")
	expect(await press("Open goals"), "goals offers to open")
	await wait(0.9)
	expect(town.hud._stamp_line.text.ends_with("your goals."), "goals opens from the hills")
	town.hud._stamp.visible = false
	town.player.position = Vector3(1.55, 0, -8.6)
	await wait(2.0)
	await button(Vector2(270, 700), true)
	await move(Vector2(270, 700), Vector2(270, 560))
	await wait(1.4)
	await shot("t14_north_bridge")
	await wait(1.2)
	await button(Vector2(270, 700), false)
	expect(town.district() == town.districts[2], "walking north crosses to Memory Grove")
	town.player.position = Vector3(0, 0, -21.5)
	await wait(2.5)
	await shot("t15_grove")
	town.player.position = Vector3(0, 0, -30.6)
	await wait(2.5)
	await shot("t16_tree")
	expect(town.hud._pip_line.text.begins_with("Things I remember: 19"), "the tree tells what it holds")
	expect(await press("Open memory tree"), "the tree offers to open")
	await wait(0.9)
	town.hud._stamp.visible = false
	await click(centre(town.hud.map_button))
	await wait(2.0)
	await shot("t17_grove_map")
	print("failures: ", failures)
	get_tree().quit(1 if failures else 0)
