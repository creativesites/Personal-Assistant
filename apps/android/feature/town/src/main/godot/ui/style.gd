## The town's type, colours and controls. Sizes are in a 1080-wide design space (about 2.6 units per
## Android dp), so 120 units is a comfortable 46dp touch target.
extends RefCounted

const INK := Color("0f2a24")
const MUTED := Color("51675f")
const PAPER := Color("fffbf2")
const EMERALD := Color("0b6b55")
const EMERALD_DEEP := Color("063f32")
const MARIGOLD := Color("ffb224")
const MARIGOLD_DEEP := Color("c27f00")
const CORAL := Color("e85d45")
const CORAL_DEEP := Color("b93a25")
const SLATE := Color("7b8b99")
const MINT := Color("e3f4ea")

static var _fonts := {}

static func font(display: bool, weight: int) -> Font:
	var key := "%s%d" % ["d" if display else "t", weight]
	if not _fonts.has(key):
		var file := FontFile.new()
		file.load_dynamic_font("res://fonts/bricolage.ttf" if display else "res://fonts/jakarta.ttf")
		file.antialiasing = TextServer.FONT_ANTIALIASING_GRAY
		file.multichannel_signed_distance_field = false
		var v := FontVariation.new()
		v.base_font = file
		var axes := {"wght": weight}
		if display:
			axes["opsz"] = 48
		var tags := {}
		for k in axes:
			tags[TextServerManager.get_primary_interface().name_to_tag(k)] = axes[k]
		v.variation_opentype = tags
		_fonts[key] = v
	return _fonts[key]

static func box(colour: Color, radius := 48, shadow := 0, shadow_colour := Color(0.04, 0.2, 0.15, 0.2), pad := 0) -> StyleBoxFlat:
	var s := StyleBoxFlat.new()
	s.bg_color = colour
	s.set_corner_radius_all(radius)
	s.corner_detail = 12
	s.anti_aliasing = true
	if shadow > 0:
		s.shadow_size = shadow
		s.shadow_color = shadow_colour
		s.shadow_offset = Vector2(0, shadow * 0.45)
	s.set_content_margin_all(pad)
	return s

static func label(text: String, size: int, colour := INK, weight := 600, display := false, wrap := false) -> Label:
	var l := Label.new()
	l.text = text
	l.add_theme_font_override("font", font(display, weight))
	l.add_theme_font_size_override("font_size", size)
	l.add_theme_color_override("font_color", colour)
	l.add_theme_constant_override("line_spacing", -2 if display else 4)
	l.mouse_filter = Control.MOUSE_FILTER_IGNORE
	if wrap:
		l.autowrap_mode = TextServer.AUTOWRAP_WORD_SMART
		l.size_flags_horizontal = Control.SIZE_EXPAND_FILL
	return l

## A chunky button with a solid edge underneath that squashes down when pressed.
static func button(text: String, face: Color, edge: Color, ink := Color.WHITE, height := 132, size := 44, radius := 44) -> Button:
	var b := Button.new()
	b.text = text
	b.custom_minimum_size = Vector2(0, height)
	b.focus_mode = Control.FOCUS_NONE
	b.add_theme_font_override("font", font(true, 750))
	b.add_theme_font_size_override("font_size", size)
	for key in ["font_color", "font_hover_color", "font_pressed_color", "font_hover_pressed_color", "font_focus_color"]:
		b.add_theme_color_override(key, ink)
	b.add_theme_color_override("font_disabled_color", Color(ink, 0.75))
	var up := box(face, radius)
	up.border_color = edge
	up.border_width_bottom = 14
	up.content_margin_bottom = 14
	up.content_margin_left = 40
	up.content_margin_right = 40
	var down: StyleBoxFlat = up.duplicate()
	down.border_width_bottom = 4
	down.content_margin_bottom = 0
	down.content_margin_top = 6
	down.expand_margin_top = -10
	var off: StyleBoxFlat = up.duplicate()
	off.bg_color = face.lerp(Color("b8c4bf"), 0.6)
	off.border_color = edge.lerp(Color("8fa099"), 0.6)
	b.add_theme_stylebox_override("normal", up)
	b.add_theme_stylebox_override("hover", up)
	b.add_theme_stylebox_override("pressed", down)
	b.add_theme_stylebox_override("hover_pressed", down)
	b.add_theme_stylebox_override("disabled", off)
	b.add_theme_stylebox_override("focus", StyleBoxEmpty.new())
	return b
