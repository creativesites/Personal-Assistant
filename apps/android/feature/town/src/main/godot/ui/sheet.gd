## The visit: what they said, a few ways to answer, and the courier button. Nothing is ever sent
## without that tap.
extends PanelContainer

const Style := preload("res://ui/style.gd")
const Glyph := preload("res://ui/glyph.gd")

signal send_pressed(person_id: String, text: String)
signal chat_pressed(person_id: String, text: String)
signal later_pressed(person_id: String)
signal close_pressed
signal picked

var person := {}
var can_send := true
var _selected := ""
var _column: VBoxContainer
var _drafts: VBoxContainer
var _primary: Button
var _status: Label
var _bottom_inset := 0.0
var _tween: Tween
var is_open := false

func _ready() -> void:
	var box := Style.box(Style.PAPER, 72, 40, Color(0.03, 0.18, 0.13, 0.28))
	box.corner_radius_bottom_left = 0
	box.corner_radius_bottom_right = 0
	box.content_margin_left = 52
	box.content_margin_right = 52
	box.content_margin_top = 28
	box.content_margin_bottom = 40
	add_theme_stylebox_override("panel", box)
	_column = VBoxContainer.new()
	_column.add_theme_constant_override("separation", 26)
	add_child(_column)
	visible = false

func set_bottom_inset(value: float) -> void:
	_bottom_inset = value
	get_theme_stylebox("panel").content_margin_bottom = 40 + value

func open(who: Dictionary) -> void:
	person = who
	_selected = ""
	for child in _column.get_children():
		_column.remove_child(child)
		child.queue_free()
	var grip := Panel.new()
	grip.custom_minimum_size = Vector2(120, 12)
	grip.size_flags_horizontal = Control.SIZE_SHRINK_CENTER
	grip.add_theme_stylebox_override("panel", Style.box(Color(Style.INK, 0.15), 6))
	_column.add_child(grip)

	var head := HBoxContainer.new()
	head.add_theme_constant_override("separation", 28)
	_column.add_child(head)
	var avatar := PanelContainer.new()
	avatar.custom_minimum_size = Vector2(128, 128)
	avatar.add_theme_stylebox_override("panel", Style.box(Color(who.get("color", "0b6b55")), 64))
	var initial := Style.label(String(who.name).substr(0, 1).to_upper(), 64, Color.WHITE, 800, true)
	initial.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	initial.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	avatar.add_child(initial)
	head.add_child(avatar)
	var titles := VBoxContainer.new()
	titles.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	titles.add_theme_constant_override("separation", 2)
	titles.alignment = BoxContainer.ALIGNMENT_CENTER
	head.add_child(titles)
	var name_label := Style.label(String(who.name), 62, Style.INK, 800, true)
	name_label.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
	name_label.clip_text = true
	titles.add_child(name_label)
	var sub: String = " · ".join(PackedStringArray([who.get("bond", ""), who.get("note", "")].filter(func(s): return s != "")))
	titles.add_child(Style.label(sub, 34, Style.MUTED, 600, false, true))
	var close := Style.button("✕", Color("eef3f0"), Color("d3ded8"), Style.INK, 112, 40, 56)
	close.custom_minimum_size = Vector2(112, 112)
	close.add_theme_font_override("font", Style.font(false, 700))
	for key in ["normal", "hover", "pressed", "hover_pressed"]:
		var s: StyleBoxFlat = close.get_theme_stylebox(key).duplicate()
		s.content_margin_left = 0
		s.content_margin_right = 0
		close.add_theme_stylebox_override(key, s)
	close.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	close.pressed.connect(func(): close_pressed.emit())
	head.add_child(close)

	var said: String = who.get("last", "")
	if said != "":
		var bubble := PanelContainer.new()
		var bs := Style.box(Color("eef6f1"), 48, 0, Color.BLACK, 34)
		bs.corner_radius_top_left = 12
		bubble.add_theme_stylebox_override("panel", bs)
		var quote := Style.label(said, 40, Style.INK, 500, false, true)
		quote.max_lines_visible = 4
		quote.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
		bubble.add_child(quote)
		_column.add_child(bubble)
	var why: String = who.get("why", "")
	if why != "":
		var line := HBoxContainer.new()
		line.add_theme_constant_override("separation", 18)
		var mark := Glyph.make("flower", 40, Style.MARIGOLD)
		mark.size_flags_vertical = Control.SIZE_SHRINK_CENTER
		line.add_child(mark)
		line.add_child(Style.label(why, 34, Style.EMERALD, 700, false, true))
		_column.add_child(line)

	_drafts = VBoxContainer.new()
	_drafts.add_theme_constant_override("separation", 18)
	_column.add_child(_drafts)
	_drafts.add_child(Style.label("Pip is finding the words…", 36, Style.MUTED, 600))

	_status = Style.label("", 34, Style.CORAL_DEEP, 700, false, true)
	_status.visible = false
	_column.add_child(_status)

	_primary = Style.button("Send with the courier", Style.EMERALD, Style.EMERALD_DEEP, Color.WHITE, 148, 48)
	_primary.disabled = true
	_primary.pressed.connect(_on_primary)
	_column.add_child(_primary)

	var row := HBoxContainer.new()
	row.add_theme_constant_override("separation", 22)
	_column.add_child(row)
	var write := Style.button("Write my own", Color.WHITE, Color("d3ded8"), Style.INK, 120, 40)
	write.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	write.pressed.connect(func(): chat_pressed.emit(person.id, ""))
	row.add_child(write)
	var later := Style.button("Not today", Color.WHITE, Color("d3ded8"), Style.MUTED, 120, 40)
	later.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	later.pressed.connect(func(): later_pressed.emit(person.id))
	row.add_child(later)
	_slide(true)

## [options] is a list of {label, text}. [sendable] is false when this chat can't be answered from
## here (no live notification and no cloud session): the button then copies and opens the chat.
func show_drafts(options: Array, sendable: bool, note := "") -> void:
	can_send = sendable
	for child in _drafts.get_children():
		_drafts.remove_child(child)
		child.queue_free()
	if options.is_empty():
		_drafts.add_child(Style.label(note if note != "" else "Nothing to suggest. Write it your way.", 36, Style.MUTED, 600, false, true))
		_primary.text = "Open the chat"
		_primary.disabled = false
		_settle()
		return
	for i in mini(options.size(), 3):
		_drafts.add_child(_draft_card(options[i], i))
	if note != "":
		_drafts.add_child(Style.label(note, 30, Style.MUTED, 600, false, true))
	_primary.text = "Send with the courier" if can_send else "Copy and open the chat"
	_select(String(options[0].text), 0, false)
	_settle()

func _draft_card(option: Dictionary, index: int) -> Button:
	var card := Button.new()
	card.focus_mode = Control.FOCUS_NONE
	card.set_meta("text", String(option.text))
	var row := HBoxContainer.new()
	row.add_theme_constant_override("separation", 24)
	row.mouse_filter = Control.MOUSE_FILTER_IGNORE
	row.set_anchors_preset(Control.PRESET_FULL_RECT)
	row.offset_left = 30
	row.offset_right = -30
	card.add_child(row)
	var chip := PanelContainer.new()
	chip.mouse_filter = Control.MOUSE_FILTER_IGNORE
	chip.size_flags_vertical = Control.SIZE_SHRINK_CENTER
	var cs := Style.box(Style.MARIGOLD, 30, 0, Color.BLACK, 12)
	cs.content_margin_left = 22
	cs.content_margin_right = 22
	chip.add_theme_stylebox_override("panel", cs)
	chip.custom_minimum_size = Vector2(150, 0)
	var tag := Style.label(String(option.get("label", "Reply")), 30, Style.INK, 800)
	tag.horizontal_alignment = HORIZONTAL_ALIGNMENT_CENTER
	chip.add_child(tag)
	row.add_child(chip)
	var body := Style.label(String(option.text), 36, Style.INK, 500, false, true)
	body.vertical_alignment = VERTICAL_ALIGNMENT_CENTER
	body.max_lines_visible = 3
	body.text_overrun_behavior = TextServer.OVERRUN_TRIM_ELLIPSIS
	row.add_child(body)
	var lines := ceili(Style.font(false, 500).get_string_size(String(option.text), HORIZONTAL_ALIGNMENT_LEFT, -1, 36).x / 700.0)
	card.custom_minimum_size = Vector2(0, 60 + clampi(lines, 1, 3) * 54)
	card.pressed.connect(func(): _select(card.get_meta("text"), index, true))
	_paint(card, false)
	return card

func _paint(card: Button, on: bool) -> void:
	var s := Style.box(Color("e9f8f1") if on else Color.WHITE, 40)
	s.set_border_width_all(6 if on else 3)
	s.border_color = Style.EMERALD if on else Color("dfe8e3")
	for key in ["normal", "hover", "pressed", "focus", "hover_pressed"]:
		card.add_theme_stylebox_override(key, s)

func _select(text: String, _index: int, by_hand: bool) -> void:
	_selected = text
	for card in _drafts.get_children():
		if card is Button:
			_paint(card, card.get_meta("text") == text)
	_primary.disabled = false
	if by_hand:
		picked.emit()

func _on_primary() -> void:
	if _selected == "":
		chat_pressed.emit(person.id, "")
	elif can_send:
		send_pressed.emit(person.id, _selected)
	else:
		chat_pressed.emit(person.id, _selected)

func sending() -> void:
	_primary.disabled = true
	_primary.text = "Sending…"
	_status.visible = false

## Sending didn't work: say so plainly and offer the chat instead. Nothing is celebrated.
func failed(message: String) -> void:
	_status.text = message
	_status.visible = true
	can_send = false
	_primary.disabled = false
	_primary.text = "Copy and open the chat"
	_settle()

func shut() -> void:
	_slide(false)

func _settle() -> void:
	await get_tree().process_frame
	await get_tree().process_frame
	if is_open:
		_place(true)

func _place(animated: bool) -> void:
	var view := get_viewport_rect().size
	size = Vector2(view.x, 0)
	reset_size()
	size.x = view.x
	var target := view.y - size.y
	if animated:
		if _tween:
			_tween.kill()
		_tween = create_tween()
		_tween.tween_property(self, "position", Vector2(0, target), 0.32).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
	else:
		position = Vector2(0, target)

func _slide(opening: bool) -> void:
	is_open = opening
	var view := get_viewport_rect().size
	if opening:
		visible = true
		position = Vector2(0, view.y)
		await get_tree().process_frame
		await get_tree().process_frame
		if is_open:
			_place(true)
	elif visible:
		if _tween:
			_tween.kill()
		_tween = create_tween()
		_tween.tween_property(self, "position", Vector2(0, view.y + 40), 0.22).set_trans(Tween.TRANS_CUBIC).set_ease(Tween.EASE_IN)
		_tween.tween_callback(func(): visible = false)
