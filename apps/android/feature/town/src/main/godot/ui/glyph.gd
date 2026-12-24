## Small drawn pictures (no emoji or icon files): back arrow, speaker, flower, envelope, sleeping
## moon, tick, and Pip's face.
extends Control

const Style := preload("res://ui/style.gd")

var kind := "flower"
var colour := Style.INK
var filled := true

static func make(what: String, size: float, tint := Style.INK) -> Control:
	var g: Control = load("res://ui/glyph.gd").new()
	g.kind = what
	g.colour = tint
	g.custom_minimum_size = Vector2(size, size)
	g.size = Vector2(size, size)
	g.mouse_filter = Control.MOUSE_FILTER_IGNORE
	return g

func _draw() -> void:
	var c := size * 0.5
	var r := minf(size.x, size.y) * 0.5
	match kind:
		"back":
			draw_polyline(PackedVector2Array([c + Vector2(r * 0.22, -r * 0.55), c + Vector2(-r * 0.34, 0), c + Vector2(r * 0.22, r * 0.55)]), colour, r * 0.22, true)
		"sound", "mute":
			var body := PackedVector2Array([c + Vector2(-r * 0.66, -r * 0.24), c + Vector2(-r * 0.32, -r * 0.24), c + Vector2(r * 0.06, -r * 0.6), c + Vector2(r * 0.06, r * 0.6), c + Vector2(-r * 0.32, r * 0.24), c + Vector2(-r * 0.66, r * 0.24)])
			draw_colored_polygon(body, colour)
			if kind == "sound":
				draw_arc(c + Vector2(r * 0.08, 0), r * 0.34, -0.9, 0.9, 12, colour, r * 0.13, true)
				draw_arc(c + Vector2(r * 0.08, 0), r * 0.64, -0.85, 0.85, 16, colour, r * 0.13, true)
			else:
				draw_line(c + Vector2(r * 0.28, -r * 0.3), c + Vector2(r * 0.72, r * 0.3), colour, r * 0.14, true)
				draw_line(c + Vector2(r * 0.72, -r * 0.3), c + Vector2(r * 0.28, r * 0.3), colour, r * 0.14, true)
		"flower":
			var petal := colour if filled else Color(Style.MUTED, 0.28)
			for i in 6:
				var a := i * TAU / 6.0 - PI / 2.0
				draw_circle(c + Vector2(cos(a), sin(a)) * r * 0.55, r * 0.36, petal)
			draw_circle(c, r * 0.34, Color("fff3c4") if filled else Color(1, 1, 1, 0.9))
		"map":
			var fold := PackedVector2Array([c + Vector2(-r * 0.7, -r * 0.4), c + Vector2(-r * 0.24, -r * 0.62), c + Vector2(r * 0.24, -r * 0.4), c + Vector2(r * 0.7, -r * 0.62), c + Vector2(r * 0.7, r * 0.42), c + Vector2(r * 0.24, r * 0.64), c + Vector2(-r * 0.24, r * 0.42), c + Vector2(-r * 0.7, r * 0.64), c + Vector2(-r * 0.7, -r * 0.4)])
			draw_polyline(fold, colour, r * 0.14, true)
			draw_line(c + Vector2(-r * 0.24, -r * 0.62), c + Vector2(-r * 0.24, r * 0.42), colour, r * 0.11, true)
			draw_line(c + Vector2(r * 0.24, -r * 0.4), c + Vector2(r * 0.24, r * 0.64), colour, r * 0.11, true)
		"walk":
			draw_circle(c + Vector2(0, -r * 0.3), r * 0.3, colour)
			draw_arc(c + Vector2(0, r * 0.55), r * 0.46, PI, TAU, 16, colour, r * 0.24, true)
		"hop":
			draw_polyline(PackedVector2Array([c + Vector2(-r * 0.5, -r * 0.02), c + Vector2(0, -r * 0.55), c + Vector2(r * 0.5, -r * 0.02)]), colour, r * 0.22, true)
			draw_polyline(PackedVector2Array([c + Vector2(-r * 0.5, r * 0.5), c + Vector2(0, -r * 0.02), c + Vector2(r * 0.5, r * 0.5)]), colour, r * 0.22, true)
		"star":
			var points := PackedVector2Array()
			for i in 10:
				var a := i * TAU / 10.0 - PI / 2.0
				points.append(c + Vector2(cos(a), sin(a)) * r * (0.92 if i % 2 == 0 else 0.42))
			draw_colored_polygon(points, colour)
		"letter":
			var w := r * 1.5
			var h := r * 1.05
			var rect := Rect2(c - Vector2(w, h) * 0.5, Vector2(w, h))
			draw_rect(rect, colour)
			draw_polyline(PackedVector2Array([rect.position, c + Vector2(0, h * 0.08), rect.position + Vector2(w, 0)]), Color(1, 1, 1, 0.95), r * 0.14, true)
		"moon":
			var points := PackedVector2Array()
			for i in 25:
				var a := PI * 0.5 + i / 24.0 * PI
				points.append(c + Vector2(cos(a), sin(a)) * r * 0.78)
			for i in 25:
				var a := PI * 1.5 - i / 24.0 * PI
				points.append(c + Vector2(cos(a) * r * 0.3, sin(a) * r * 0.78))
			draw_colored_polygon(points, colour)
		"check":
			draw_polyline(PackedVector2Array([c + Vector2(-r * 0.55, r * 0.02), c + Vector2(-r * 0.14, r * 0.42), c + Vector2(r * 0.58, -r * 0.4)]), colour, r * 0.26, true)
		"pip":
			draw_circle(c, r, Color("dff5ec"))
			draw_circle(c + Vector2(-r * 0.05, r * 0.08), r * 0.66, Color("12a37f"))
			draw_circle(c + Vector2(r * 0.02, r * 0.34), r * 0.42, Style.MARIGOLD)
			draw_colored_polygon(PackedVector2Array([c + Vector2(r * 0.34, -r * 0.02), c + Vector2(r * 0.94, r * 0.18), c + Vector2(r * 0.36, r * 0.18)]), Style.INK)
			draw_circle(c + Vector2(r * 0.2, -r * 0.14), r * 0.15, Color.WHITE)
			draw_circle(c + Vector2(r * 0.24, -r * 0.14), r * 0.085, Style.INK)
			draw_circle(c + Vector2(-r * 0.34, r * 0.16), r * 0.24, Color("0b6b55"))
