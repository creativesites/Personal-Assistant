## The little sign that floats over a house: who lives there and how things stand.
extends Button

const Style := preload("res://ui/style.gd")
const Glyph := preload("res://ui/glyph.gd")

var person_id := ""
var state := ""
var _row: HBoxContainer
var _badge: Control
var _name: Label
var _t := 0.0

func _init() -> void:
	focus_mode = Control.FOCUS_NONE
	custom_minimum_size = Vector2(0, 112)
	_row = HBoxContainer.new()
	_row.add_theme_constant_override("separation", 14)
	_row.mouse_filter = Control.MOUSE_FILTER_IGNORE
	_row.set_anchors_preset(Control.PRESET_FULL_RECT)
	_row.alignment = BoxContainer.ALIGNMENT_CENTER
	add_child(_row)
	_name = Style.label("", 38, Style.INK, 750, true)
	_name.vertical_alignment = VERTICAL_ALIGNMENT_CENTER

func setup(id: String, name_text: String, what: String) -> void:
	person_id = id
	if what == state and _name.text == name_text:
		return
	state = what
	var face := Style.PAPER
	var ink := Style.INK
	var icon := ""
	match what:
		"place":
			face = Color("2c5d8f")
			ink = Color.WHITE
		"waiting":
			face = Style.CORAL
			ink = Color.WHITE
			icon = "letter"
		"promise":
			face = Style.MARIGOLD
			icon = "letter"
		"quiet":
			face = Color("e7edf3")
			ink = Color("41566b")
			icon = "moon"
		"done":
			face = Style.EMERALD
			ink = Color.WHITE
			icon = "check"
	var box := Style.box(face, 56, 14)
	for key in ["normal", "hover", "pressed", "focus", "hover_pressed"]:
		add_theme_stylebox_override(key, box)
	if _badge:
		_badge.queue_free()
		_badge = null
	if _name.get_parent():
		_row.remove_child(_name)
	if icon != "":
		_badge = Glyph.make(icon, 50, ink)
		_badge.size_flags_vertical = Control.SIZE_SHRINK_CENTER
		_row.add_child(_badge)
	_row.add_child(_name)
	_name.text = name_text
	_name.add_theme_color_override("font_color", ink)
	# Places get a smaller sign than people.
	var text_size := 30 if what == "place" else 38
	_name.add_theme_font_size_override("font_size", text_size)
	custom_minimum_size.y = 84 if what == "place" else 112
	var width := Style.font(true, 750).get_string_size(name_text, HORIZONTAL_ALIGNMENT_LEFT, -1, text_size).x
	custom_minimum_size.x = width + (64 if icon != "" else 0) + (48 if what == "place" else 68)
	size = custom_minimum_size

## People who are waiting on you gently bob so the eye finds them.
func bob(delta: float) -> float:
	_t += delta
	return sin(_t * 4.2) * 9.0 if state == "waiting" else 0.0
