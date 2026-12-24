## The thumb-stick that appears under your finger while you walk.
extends Control

const Style := preload("res://ui/style.gd")
const RADIUS := 150.0

var _origin := Vector2.ZERO
var _knob := Vector2.ZERO

func _ready() -> void:
	mouse_filter = Control.MOUSE_FILTER_IGNORE
	set_anchors_preset(Control.PRESET_FULL_RECT)
	visible = false

## Shows the stick from [origin] to [finger] and returns how far it is pushed, up to length 1.
func push(origin: Vector2, finger: Vector2) -> Vector2:
	var v := (finger - origin) / RADIUS
	if v.length() > 1.0:
		v = v.normalized()
	_origin = origin
	_knob = origin + v * RADIUS
	visible = true
	queue_redraw()
	return v

func rest() -> void:
	visible = false

func _draw() -> void:
	draw_circle(_origin, RADIUS, Color(1, 1, 1, 0.18))
	draw_arc(_origin, RADIUS, 0, TAU, 48, Color(1, 1, 1, 0.75), 6.0, true)
	draw_circle(_knob, 66.0, Color(Style.PAPER, 0.95))
	draw_circle(_knob, 30.0, Style.MARIGOLD)
