## Everything drawn over the 3D town.
extends CanvasLayer

const Style := preload("res://ui/style.gd")
const Glyph := preload("res://ui/glyph.gd")
const Tag := preload("res://ui/tag.gd")
const Sheet := preload("res://ui/sheet.gd")
const Confetti := preload("res://ui/confetti.gd")
const Stick := preload("res://ui/stick.gd")

signal back_pressed
signal sound_pressed
signal next_pressed
signal tag_pressed(person_id: String)
signal place_pressed(kind: String)
signal map_pressed
signal hop_pressed

var root: Control
var tags: Control
var sheet: Sheet
var confetti: Confetti
var safe_top := 40.0
var safe_bottom := 30.0
var stick: Stick
var map_button: Button
var hop_button: Button

var _stars: PanelContainer
var _stars_line: Label

var _top: HBoxContainer
var _greeting: Label
var _subtitle: Label
var _sound: Button
var _doors: PanelContainer
var _doors_title: Label
var _flowers: HBoxContainer
var _pip: PanelContainer
var _pip_line: Label
var _pip_button: Button
var _stamp: PanelContainer
var _stamp_title: Label
var _stamp_line: Label
var _stamp_tween: Tween
var _pip_hidden := false

func _ready() -> void:
	root = Control.new()
	root.set_anchors_preset(Control.PRESET_FULL_RECT)
	root.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(root)
	tags = Control.new()
	tags.set_anchors_preset(Control.PRESET_FULL_RECT)
	tags.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(tags)
	_build_top()
	_build_doors()
	_build_play()
	_build_pip()
	_build_stamp()
	sheet = Sheet.new()
	root.add_child(sheet)
	confetti = Confetti.new()
	root.add_child(confetti)
	get_viewport().size_changed.connect(_layout)
	_layout()

func _round_button(glyph: String) -> Button:
	var b := Style.button("", Style.PAPER, Color("d8d0bd"), Style.INK, 128, 40, 64)
	b.custom_minimum_size = Vector2(128, 128)
	var g := Glyph.make(glyph, 60)
	g.position = Vector2(34, 27)
	g.name = "glyph"
	b.add_child(g)
	return b

func _build_top() -> void:
	_top = HBoxContainer.new()
	_top.add_theme_constant_override("separation", 22)
	_top.mouse_filter = Control.MOUSE_FILTER_IGNORE
	root.add_child(_top)
	var back := _round_button("back")
	back.pressed.connect(func(): back_pressed.emit())
	_top.add_child(back)
	var plate := PanelContainer.new()
	plate.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	plate.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var s := Style.box(Style.PAPER, 64, 16)
	s.content_margin_left = 44
	s.content_margin_right = 30
	plate.add_theme_stylebox_override("panel", s)
	var column := VBoxContainer.new()
	column.alignment = BoxContainer.ALIGNMENT_CENTER
	column.add_theme_constant_override("separation", -6)
	column.mouse_filter = Control.MOUSE_FILTER_IGNORE
	plate.add_child(column)
	_greeting = Style.label("Good morning", 46, Style.INK, 800, true)
	_greeting.clip_text = true
	_subtitle = Style.label("Zuri Town", 30, Style.MUTED, 700)
	_subtitle.clip_text = true
	column.add_child(_greeting)
	column.add_child(_subtitle)
	_top.add_child(plate)
	_sound = _round_button("sound")
	_sound.pressed.connect(func(): sound_pressed.emit())
	_top.add_child(_sound)

func _build_doors() -> void:
	_doors = PanelContainer.new()
	_doors.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var s := Style.box(Style.PAPER, 60, 14)
	s.content_margin_left = 40
	s.content_margin_right = 28
	s.content_margin_top = 16
	s.content_margin_bottom = 16
	_doors.add_theme_stylebox_override("panel", s)
	var row := HBoxContainer.new()
	row.add_theme_constant_override("separation", 28)
	_doors.add_child(row)
	_doors_title = Style.label("", 36, Style.INK, 750, true)
	_doors_title.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	row.add_child(_doors_title)
	_flowers = HBoxContainer.new()
	_flowers.add_theme_constant_override("separation", 12)
	row.add_child(_flowers)
	root.add_child(_doors)

func _build_pip() -> void:
	_pip = PanelContainer.new()
	var s := Style.box(Style.PAPER, 68, 30)
	s.set_content_margin_all(36)
	_pip.add_theme_stylebox_override("panel", s)
	var column := VBoxContainer.new()
	column.add_theme_constant_override("separation", 26)
	_pip.add_child(column)
	var row := HBoxContainer.new()
	row.add_theme_constant_override("separation", 30)
	column.add_child(row)
	var face := Glyph.make("pip", 128)
	face.size_flags_vertical = Control.SIZE_SHRINK_BEGIN
	row.add_child(face)
	_pip_line = Style.label("", 40, Style.INK, 600, false, true)
	_pip_line.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	_pip_line.custom_minimum_size.y = 128
	row.add_child(_pip_line)
	_pip_button = Style.button("", Style.MARIGOLD, Style.MARIGOLD_DEEP, Style.INK, 136, 46)
	_pip_button.pressed.connect(func(): next_pressed.emit())
	column.add_child(_pip_button)
	root.add_child(_pip)

func _build_stamp() -> void:
	_stamp = PanelContainer.new()
	_stamp.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var s := Style.box(Style.PAPER, 72, 40)
	s.set_content_margin_all(48)
	s.set_border_width_all(10)
	s.border_color = Style.MARIGOLD
	_stamp.add_theme_stylebox_override("panel", s)
	var column := VBoxContainer.new()
	column.add_theme_constant_override("separation", 6)
	_stamp.add_child(column)
	_stamp_title = Style.label("", 92, Style.EMERALD, 800, true)
	_stamp_title.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	_stamp_line = Style.label("", 40, Style.INK, 600, false, true)
	_stamp_line.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	column.add_child(_stamp_title)
	column.add_child(_stamp_line)
	_stamp.visible = false
	root.add_child(_stamp)

## The stick, the hop and map buttons, and how many stars you've found.
func _build_play() -> void:
	stick = Stick.new()
	root.add_child(stick)
	hop_button = _round_button("hop")
	hop_button.button_down.connect(func(): hop_pressed.emit())
	root.add_child(hop_button)
	map_button = _round_button("map")
	map_button.pressed.connect(func(): map_pressed.emit())
	root.add_child(map_button)
	_stars = PanelContainer.new()
	_stars.mouse_filter = Control.MOUSE_FILTER_IGNORE
	var s := Style.box(Style.PAPER, 60, 14)
	s.content_margin_left = 30
	s.content_margin_right = 36
	s.content_margin_top = 16
	s.content_margin_bottom = 16
	_stars.add_theme_stylebox_override("panel", s)
	var row := HBoxContainer.new()
	row.add_theme_constant_override("separation", 14)
	_stars.add_child(row)
	row.add_child(Glyph.make("star", 62, Style.MARIGOLD))
	_stars_line = Style.label("", 36, Style.INK, 750, true)
	_stars_line.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	row.add_child(_stars_line)
	root.add_child(_stars)

func set_stars(count: int, total: int) -> void:
	_stars_line.text = "%d / %d" % [count, total]
	_stars.reset_size()
	_stars.position.x = root.get_viewport_rect().size.x - _stars.size.x - 36
	_stars.pivot_offset = _stars.size * 0.5
	if count > 0:
		_stars.scale = Vector2(1.18, 1.18)
		create_tween().tween_property(_stars, "scale", Vector2.ONE, 0.6).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT)

func set_map(on: bool) -> void:
	var g := map_button.get_node("glyph")
	g.kind = "walk" if on else "map"
	g.queue_redraw()
	hop_button.visible = not on

func _process(_delta: float) -> void:
	# The play buttons ride just above Pip's card, wherever it is.
	var view := root.get_viewport_rect().size
	var floor_y := minf(_pip.position.y, view.y - safe_bottom)
	hop_button.position = Vector2(view.x - 164, floor_y - 164)
	map_button.position = Vector2(36, floor_y - 164)

## Keeps clear of notches and the gesture bar.
func _layout() -> void:
	var view := root.get_viewport_rect().size
	var window := Vector2(DisplayServer.window_get_size())
	if OS.has_feature("android") and window.y > 0:
		var safe := DisplayServer.get_display_safe_area()
		var k := view.y / window.y
		safe_top = maxf(40.0, safe.position.y * k + 18.0)
		safe_bottom = maxf(30.0, (window.y - safe.end.y) * k + 14.0)
	_top.position = Vector2(36, safe_top)
	_top.size = Vector2(view.x - 72, 128)
	_doors.position = Vector2(36, safe_top + 156)
	_doors.reset_size()
	sheet.set_bottom_inset(safe_bottom)
	_stars.reset_size()
	_stars.position = Vector2(view.x - _stars.size.x - 36, safe_top + 156)
	_place_pip(false)

func _place_pip(animated: bool) -> void:
	var view := root.get_viewport_rect().size
	_pip.size = Vector2(view.x - 72, 0)
	_pip.reset_size()
	_pip.size.x = view.x - 72
	var target := Vector2(36, view.y - _pip.size.y - safe_bottom - 10 if not _pip_hidden else view.y + 60)
	if animated:
		create_tween().tween_property(_pip, "position", target, 0.34).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
	else:
		_pip.position = target

func set_greeting(title: String, subtitle: String) -> void:
	_greeting.text = title
	_subtitle.text = subtitle

func set_sound(on: bool) -> void:
	var g := _sound.get_node("glyph")
	g.kind = "sound" if on else "mute"
	g.queue_redraw()

func set_doors(done: int, total: int) -> void:
	_doors.visible = total > 0
	_doors_title.text = "All doors open!" if done >= total and total > 0 else "Today's doors"
	for child in _flowers.get_children():
		_flowers.remove_child(child)
		child.queue_free()
	for i in total:
		var f := Glyph.make("flower", 62, [Style.CORAL, Style.MARIGOLD, Color("a07ee0"), Color("12a37f")][i % 4])
		f.filled = i < done
		_flowers.add_child(f)
		if i == done - 1:
			f.pivot_offset = Vector2(31, 31)
			f.scale = Vector2(0.2, 0.2)
			create_tween().tween_property(f, "scale", Vector2.ONE, 0.9).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT)
	_doors.reset_size()

## Pip's one line and, when there's somewhere to go, a button that goes there.
func say(line: String, action := "") -> void:
	_pip_line.text = line
	_pip_button.visible = action != ""
	_pip_button.text = action
	_place_pip(false)
	await get_tree().process_frame
	_place_pip(false)

func show_pip(on: bool) -> void:
	if _pip_hidden == not on:
		return
	_pip_hidden = not on
	_place_pip(true)

func show_chrome(on: bool) -> void:
	show_pip(on)
	var tween := create_tween().set_parallel()
	for c in [_doors, _stars, map_button, hop_button]:
		tween.tween_property(c, "modulate:a", 1.0 if on else 0.0, 0.2)
	for b in [map_button, hop_button]:
		b.disabled = not on
		b.mouse_filter = Control.MOUSE_FILTER_STOP if on else Control.MOUSE_FILTER_IGNORE

func stamp(title: String, line: String, seconds := 2.2) -> void:
	if _stamp_tween:
		_stamp_tween.kill()
	var view := root.get_viewport_rect().size
	_stamp_title.text = title
	_stamp_line.text = line
	_stamp.visible = true
	_stamp.size = Vector2(view.x - 160, 0)
	_stamp.reset_size()
	_stamp.size.x = view.x - 160
	await get_tree().process_frame
	_stamp.reset_size()
	_stamp.size.x = view.x - 160
	_stamp.position = Vector2(80, safe_top + 330)
	_stamp.pivot_offset = _stamp.size * 0.5
	_stamp.scale = Vector2(0.3, 0.3)
	_stamp.rotation = -0.12
	_stamp.modulate.a = 1.0
	_stamp_tween = create_tween()
	_stamp_tween.tween_property(_stamp, "scale", Vector2.ONE, 0.55).set_trans(Tween.TRANS_ELASTIC).set_ease(Tween.EASE_OUT)
	_stamp_tween.parallel().tween_property(_stamp, "rotation", -0.035, 0.4).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
	_stamp_tween.tween_interval(seconds)
	_stamp_tween.tween_property(_stamp, "modulate:a", 0.0, 0.35)
	_stamp_tween.tween_callback(func(): _stamp.visible = false)

func make_tag(id: String) -> Tag:
	var t := Tag.new()
	t.pressed.connect(func(): tag_pressed.emit(id))
	tags.add_child(t)
	return t

func make_place_tag(kind: String) -> Tag:
	var t := Tag.new()
	t.pressed.connect(func(): place_pressed.emit(kind))
	tags.add_child(t)
	return t

## The top and bottom of the screen that the HUD covers, so tags stay readable between them.
func tag_bounds() -> Vector2:
	var view := root.get_viewport_rect().size
	var bottom := view.y - safe_bottom
	if not _pip_hidden:
		bottom = _pip.position.y - 24
	return Vector2(safe_top + 290, bottom)
